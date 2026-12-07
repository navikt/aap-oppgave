package no.nav.aap.oppgave.klienter.oppfolging

import com.github.benmanes.caffeine.cache.Caffeine
import io.micrometer.core.instrument.binder.cache.CaffeineCacheMetrics
import no.nav.aap.komponenter.config.requiredConfigForKey
import no.nav.aap.komponenter.httpklient.httpclient.ClientConfig
import no.nav.aap.komponenter.httpklient.httpclient.Header
import no.nav.aap.komponenter.httpklient.httpclient.RestClient
import no.nav.aap.komponenter.httpklient.httpclient.post
import no.nav.aap.komponenter.httpklient.httpclient.request.PostRequest
import no.nav.aap.komponenter.httpklient.httpclient.tokenprovider.azurecc.AzureM2MTokenProvider
import no.nav.aap.oppgave.metrikker.prometheus
import java.net.URI
import java.time.Duration
import kotlin.text.isBlank
import org.slf4j.LoggerFactory

private data class HentVeilederRequest(
    val fnr: String
)

private data class HentVeilederResponse(
    val veilederIdent: String?
)

interface IVeilarbarboppfolgingGateway {
    fun hentVeileder(personIdent: String): String?
}

object VeilarbarboppfolgingGateway : IVeilarbarboppfolgingGateway {
    private val log = LoggerFactory.getLogger(javaClass)

    private val veilarboppVeiledercache = Caffeine.newBuilder()
        .maximumSize(1000)
        .expireAfterWrite(Duration.ofHours(4))
        .recordStats()
        .build<String, HentVeilederResponse>()

    private val url = URI.create(requiredConfigForKey("INTEGRASJON_VEILARBOPPFOLGING_URL"))

    private val config = ClientConfig(
        scope = requiredConfigForKey("INTEGRASJON_VEILARBOPPFOLGING_SCOPE"),
    )

    private val client = RestClient.withDefaultResponseHandler(
        config = config,
        tokenProvider = AzureM2MTokenProvider,
        prometheus = prometheus
    )

    init {
        CaffeineCacheMetrics.monitor(prometheus, veilarboppVeiledercache, "veilarboppfolging_veileder")
    }

    /**
     * Kildekode for endepunktet: https://github.com/navikt/veilarboppfolging/blob/main/src/main/java/no/nav/veilarboppfolging/controller/v3/VeilederV3Controller.java
     * Per 28-03-25
     */
    override fun hentVeileder(personIdent: String): String? =
        veilarboppVeiledercache.get(personIdent) {
            val hentVeilederUrl = url.resolve("/veilarboppfolging/api/v3/hent-veileder")
            val request = PostRequest(
                body = HentVeilederRequest(personIdent),
                additionalHeaders = listOf(
                    Header("Nav-Consumer-Id", "aap-oppgave"),
                )
            )
            val resp = loggVeilederoppslag(log, hentVeilederUrl) {
                client.post<HentVeilederRequest, HentVeilederResponse?>(hentVeilederUrl, request)
            }

            resp ?: HentVeilederResponse(null)
        }.let {
            it.veilederIdent?.takeUnless(String::isBlank)
        }
}
