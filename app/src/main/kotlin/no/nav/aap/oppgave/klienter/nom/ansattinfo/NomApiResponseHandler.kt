package no.nav.aap.oppgave.klienter.nom.ansattinfo

import no.nav.aap.komponenter.httpklient.httpclient.error.DefaultResponseHandler
import no.nav.aap.komponenter.httpklient.httpclient.error.RestResponseHandler
import no.nav.aap.oppgave.klienter.graphql.GraphQLError
import java.io.InputStream
import java.net.http.HttpHeaders
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.collections.isNotEmpty

class NomApiResponseHandler : RestResponseHandler<InputStream> {

    private val defaultResponseHandler = DefaultResponseHandler()

    override fun <R> håndter(
        request: HttpRequest,
        response: HttpResponse<InputStream>,
        mapper: (InputStream, HttpHeaders) -> R
    ): R? {
        val respons = defaultResponseHandler.håndter(request, response, mapper)
        val errors = when(respons) {
            is AnsattInfoRespons -> respons.errors
            is AnsattInfoBatchRespons -> respons.errors
            else -> null
        }

        if (!errors.isNullOrEmpty()){
            throw NomQueryException(
                String.format(
                    "Feil %s ved GraphQL oppslag mot %s",
                    errors.joinToString(transform = GraphQLError::message), request.uri()
                )
            )
        }

        return respons
    }

    override fun bodyHandler(): HttpResponse.BodyHandler<InputStream> {
        return defaultResponseHandler.bodyHandler()
    }
}

class NomQueryException(msg: String) : RuntimeException(msg)