package no.nav.aap.oppgave.klienter.oppfolging

import com.github.benmanes.caffeine.cache.Caffeine
import io.micrometer.core.instrument.binder.cache.CaffeineCacheMetrics
import no.nav.aap.komponenter.config.requiredConfigForKey
import no.nav.aap.komponenter.httpklient.httpclient.ClientConfig
import no.nav.aap.komponenter.httpklient.httpclient.Header
import no.nav.aap.komponenter.httpklient.httpclient.RestClient
import no.nav.aap.komponenter.httpklient.httpclient.get
import no.nav.aap.komponenter.httpklient.httpclient.request.GetRequest
import no.nav.aap.oppgave.metrikker.prometheus
import java.net.URI
import java.time.Duration
import no.nav.aap.komponenter.httpklient.httpclient.tokenprovider.azurecc.AzureM2MTokenProvider
import org.slf4j.LoggerFactory

private data class HentVeilederSykefravarsoppfolgingResponse(
    val tildeltVeilederident: String?,
)

interface ISykefravarsoppfolgingGateway {
    fun hentVeileder(personIdent: String): String?
}

object SykefravarsoppfolgingGateway : ISykefravarsoppfolgingGateway {
    private val log = LoggerFactory.getLogger(javaClass)

    private val syfoVeilederCache = Caffeine.newBuilder()
        .maximumSize(1000)
        .expireAfterWrite(Duration.ofHours(4))
        .recordStats()
        .build<String, HentVeilederSykefravarsoppfolgingResponse>()

    private val url = URI.create(requiredConfigForKey("INTEGRASJON_SYFO_URL"))

    private val config = ClientConfig(
        scope = requiredConfigForKey("INTEGRASJON_SYFO_SCOPE"),
    )

    private val client = RestClient.withDefaultResponseHandler(
        config = config,
        tokenProvider = AzureM2MTokenProvider,
        prometheus = prometheus
    )

    init {
        CaffeineCacheMetrics.monitor(prometheus, syfoVeilederCache, "syfo_veileder")
    }

    /**
     * Kildekode for endepunktet: https://github.com/navikt/syfooversiktsrv/blob/master/src/main/kotlin/no/nav/syfo/personstatus/api/v2/endpoints/PersonTildelingSystemApi.kt
     * Per 28-05-25
     */
    override fun hentVeileder(personIdent: String): String? =
        syfoVeilederCache.get(personIdent) {
            val hentVeilederUrl = url.resolve("/api/v1/system/persontildeling/personer/single")
            val request = GetRequest(
                additionalHeaders = listOf(
                    Header("nav-personident", personIdent),
                    Header("Nav-Consumer-Id", "aap-oppgave"),
                )
            )
            val resp = loggVeilederoppslag(log, hentVeilederUrl) {
                client.get<HentVeilederSykefravarsoppfolgingResponse?>(hentVeilederUrl, request)
            }

            resp ?: HentVeilederSykefravarsoppfolgingResponse(null)
        }.let {
            it.tildeltVeilederident?.takeUnless(String::isBlank)
        }
}