package no.nav.aap.oppgave.klienter.msgraph

import com.fasterxml.jackson.annotation.JsonProperty
import com.github.benmanes.caffeine.cache.Caffeine
import io.micrometer.core.instrument.binder.cache.CaffeineCacheMetrics
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import java.net.URI
import java.time.Duration
import java.util.UUID
import no.nav.aap.komponenter.config.requiredConfigForKey
import no.nav.aap.komponenter.httpklient.httpclient.ClientConfig
import no.nav.aap.komponenter.httpklient.httpclient.Header
import no.nav.aap.komponenter.httpklient.httpclient.RestClient
import no.nav.aap.komponenter.httpklient.httpclient.get
import no.nav.aap.komponenter.httpklient.httpclient.request.GetRequest
import no.nav.aap.komponenter.httpklient.httpclient.tokenprovider.OidcToken
import no.nav.aap.komponenter.httpklient.httpclient.tokenprovider.azurecc.AzureM2MTokenProvider
import no.nav.aap.komponenter.httpklient.httpclient.tokenprovider.azurecc.AzureOBOTokenProvider
import no.nav.aap.oppgave.metrikker.prometheus
import org.slf4j.LoggerFactory

interface IMsGraphGateway {
    fun hentEnhetsgrupper(ident: String, currentToken: OidcToken): MemberOf
    fun hentFortroligAdresseGruppe(ident: String, currentToken: OidcToken): MemberOf
    fun hentMedlemmerIGruppe(enhetsnummer: String): GroupMembers
    fun hentMedlemmerMedRolle(rolle: String): GroupMembers
}

class MsGraphGateway(
    prometheus: PrometheusMeterRegistry
) : IMsGraphGateway {
    private val baseUrl = URI.create(requiredConfigForKey("MS_GRAPH_BASE_URL"))
    private val clientConfig = ClientConfig(
        scope = requiredConfigForKey("MS_GRAPH_SCOPE")
    )
    private val httpClient = RestClient.withDefaultResponseHandler(
        config = clientConfig,
        tokenProvider = AzureOBOTokenProvider,
        prometheus = prometheus,
    )

    private val httpClientM2m = RestClient.withDefaultResponseHandler(
        config = clientConfig,
        tokenProvider = AzureM2MTokenProvider,
        prometheus = prometheus,
    )

    private val log = LoggerFactory.getLogger(MsGraphGateway::class.java)

    override fun hentEnhetsgrupper(ident: String, currentToken: OidcToken): MemberOf =
        enhetsgrupperCache.get(ident) {
            val url =
                baseUrl.resolve("me/memberOf?\$count=true&\$top=999&\$filter=${starterMedFilter(ENHET_GROUP_PREFIX)}")
            val respons = httpClient.get<MemberOf>(
                url,
                GetRequest(
                    currentToken = currentToken,
                    additionalHeaders = listOf(Header("ConsistencyLevel", "eventual"))
                )
            ) ?: MemberOf()

            if (respons.groups.isEmpty()) {
                log.warn("MsGraph fant ingen enhetsgrupper for bruker $ident")
            }
            respons
        }


    override fun hentMedlemmerIGruppe(enhetsnummer: String): GroupMembers =
        medlemmerCache.get(enhetsnummer) {
            val gruppeNavn = ENHET_GROUP_PREFIX + enhetsnummer
            val groupId = hentGruppeIdGittNavn(gruppeNavn)

            // TODO: paginering når det er mer enn 500 saksbehandlere på enhet
            log.info("Henter gruppemedlemmer for gruppenavn $gruppeNavn")
            val url =
                baseUrl.resolve("groups/${groupId}/members?\$top=500&\$select=onPremisesSamAccountName,givenName,surname")

            val respons = httpClientM2m.get<GroupMembers>(
                url, GetRequest(additionalHeaders = listOf(Header("ConsistencyLevel", "eventual")))
            ) ?: GroupMembers()

            if (respons.members.isEmpty()) {
                log.warn("MsGraph fant ingen medlemmer i gruppe $gruppeNavn")
            } else if (respons.members.size == 500) {
                log.warn("Hentet 500 medlemmer i gruppe $gruppeNavn.")
            }

            respons
        }

    override fun hentMedlemmerMedRolle(rolle: String): GroupMembers =
        medlemmerCache.get(ROLLE_PREFIX+rolle) { rolleNavn ->
            val rolleId = hentGruppeIdGittNavn(rolleNavn)
            val medlemmer = mutableListOf<User>()

            var nesteSide: URI? = baseUrl.resolve(
                "groups/${rolleId}/members?\$top=999&\$select=onPremisesSamAccountName,givenName,surname"
            )

            while (true) {
                val url = nesteSide ?: break
                val respons = checkNotNull(
                    httpClientM2m.get<GroupMembers>(
                        url,
                        GetRequest(additionalHeaders = listOf(Header("ConsistencyLevel", "eventual")))
                    )
                ) { "Mangler respons fra msGraph for rolle $rolleNavn" }

                medlemmer.addAll(respons.members)
                nesteSide = respons.nextLink?.let { URI.create(it) }
            }
            GroupMembers(members = medlemmer)
    }


    private fun hentGruppeIdGittNavn(gruppeNavn: String): UUID {
        val url = baseUrl.resolve("groups?\$filter=${equalsFilter(displayName = gruppeNavn)}&\$select=id,mailNickname")
        val respons = httpClientM2m.get<MemberOf>(
            url, GetRequest(additionalHeaders = listOf(Header("ConsistencyLevel", "eventual")))
        )
        return requireNotNull(respons?.groups?.first()?.id) { "Kunne ikke hente gruppe-ID fra msGraph gitt gruppenavn $gruppeNavn" }
    }

    override fun hentFortroligAdresseGruppe(ident: String, currentToken: OidcToken): MemberOf =
        fortroligAdresseCache.get(ident) {
            val url =
                baseUrl.resolve("me/memberOf?\$count=true&\$top=1&\$filter=${starterMedFilter(FORTROLIG_ADRESSE_GROUP)}")

            httpClient.get<MemberOf>(
                url,
                GetRequest(
                    currentToken = currentToken,
                    additionalHeaders = listOf(Header("ConsistencyLevel", "eventual"))
                )
            ) ?: MemberOf()
        }

    private fun starterMedFilter(prefix: String): String {
        return "startswith(displayName,\'$prefix\')"
    }

    private fun equalsFilter(displayName: String): String {
        return "displayName%20eq%20\'$displayName\'"
    }

    companion object {
        const val ENHET_GROUP_PREFIX = "0000-GA-ENHET_"
        const val FORTROLIG_ADRESSE_GROUP = "0000-GA-Fortrolig_Adresse"
        private const val ROLLE_PREFIX = "0000-GA-"

        private val enhetsgrupperCache = Caffeine.newBuilder()
            .maximumSize(1000)
            .expireAfterWrite(Duration.ofMinutes(30))
            .recordStats()
            .build<String, MemberOf>()

        private val medlemmerCache = Caffeine.newBuilder()
            .maximumSize(1000)
            .expireAfterWrite(Duration.ofMinutes(30))
            .recordStats()
            .build<String, GroupMembers>()

        private val fortroligAdresseCache = Caffeine.newBuilder()
            .maximumSize(1000)
            .expireAfterWrite(Duration.ofMinutes(10))
            .recordStats()
            .build<String, MemberOf>()

        init {
            CaffeineCacheMetrics.monitor(prometheus, enhetsgrupperCache, "msgraph_enhetsgrupper")
            CaffeineCacheMetrics.monitor(prometheus, medlemmerCache, "msgraph_medlemmer")
            CaffeineCacheMetrics.monitor(prometheus, fortroligAdresseCache, "msgraph_fortrolig_adresse")
        }
    }
}

data class MemberOf(
    @param:JsonProperty("value")
    val groups: List<Group> = emptyList()
)

data class Group(
    @param:JsonProperty("id")
    val id: UUID,
    @param:JsonProperty("mailNickname")
    val name: String
)

data class User(
    @param:JsonProperty("onPremisesSamAccountName")
    val navIdent: String,
    @param:JsonProperty("givenName")
    val fornavn: String,
    @param:JsonProperty("surname")
    val etternavn: String,
)

data class GroupMembers(
    @param:JsonProperty("value")
    val members: List<User> = emptyList(),
    @param:JsonProperty("@odata.nextLink")
    val nextLink: String? = null
)

