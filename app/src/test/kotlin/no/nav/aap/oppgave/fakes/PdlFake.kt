package no.nav.aap.oppgave.fakes

import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import io.ktor.serialization.jackson.jackson
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.receive
import io.ktor.server.response.respondText
import io.ktor.server.routing.post
import io.ktor.server.routing.routing

var pdlRequestCounter = 0
var pdlBatchSizes = mutableListOf<Int>()

fun Application.pdlFake() {
    install(ContentNegotiation) {
        jackson {
            registerModule(JavaTimeModule())
            disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
        }
    }

    routing {
        post("/graphql") {
            val body = call.receive<String>()
            if (body.contains("hentGeografiskTilknytning")) {
                call.respondText(genererHentAdressebeskytelseOgGeotilknytning())
            } else if (body.contains("hentPersonBolk")) {
                pdlRequestCounter += 1
                val identer = finnIdenterIBody(body)
                synchronized(pdlBatchSizes) {
                    pdlBatchSizes.add(identer.size)
                }

                call.respondText(genererHentPersonBolkRespons(body))
            } else {
                call.respondText(genererHentPersonRespons())
            }
        }
    }
}

private fun genererHentAdressebeskytelseOgGeotilknytning(): String {
    return """
            {
              "data": {
                "hentPerson": {
                  "adressebeskyttelse": [ {"gradering": "UGRADERT"}]
                },
                "hentGeografiskTilknytning": {
                  "gtType": "KOMMUNE",
                  "gtKommune": "3207",
                  "gtBydel": null,
                  "gtLand": null
                }
              }
            }
        """.trimIndent()
}

private fun genererHentPersonBolkRespons(body: String): String {
    val identer = finnIdenterIBody(body)
    val resultat = identer.joinToString(", ") { ident ->
        if (ident == IKKE_FUNNET_IDENT) {
            return@joinToString """{ "ident": "$ident", "person": null, "code": "not_found" }"""
        }
        """
        {
          "ident": "$ident",
          "person": {
            "adressebeskyttelse": ${finnGradering(ident)}
          },
          "code": "ok"
        }
    """.trimIndent()
    }
    return """
                    { "data":
                    {"hentPersonBolk": [$resultat]
                    }}
                """.trimIndent()
}

private fun genererHentPersonRespons(): String {
    return """
            { "data":
            {"hentPerson": {
                    "foedselsdato": [
                        {"foedselsdato": "1990-01-01"}
                    ]
                }
            }}
        """.trimIndent()
}

private fun finnIdenterIBody(body: String): List<String> {
    // Regexen under matcher teksten mot teksten identer etterfult av whitespace og et kolon
    // Den har en en matchgroup som matcher som inneholder hele "arrayet".
    val identerPattern = "\"identer\"\\s*:\\s*(\\[[^]]*])".toRegex()
    val identerMatch = identerPattern.find(body) ?: return emptyList()
    val identerArray = identerMatch.groupValues[1]

    val identPattern = "\"([^\"]+)\"".toRegex()
    return identPattern.findAll(identerArray)
        .map { it.groupValues[1] }
        .filter { it != "null" }
        .toList()
}

private fun finnGradering(ident: String): String {
    return when (ident) {
        STRENGT_FORTROLIG_IDENT -> "[{\"gradering\": \"STRENGT_FORTROLIG\"}]"
        STRENGT_FORTROLIG_UTLAND_IDENT -> "[{\"gradering\": \"STRENGT_FORTROLIG_UTLAND\"}]"
        FORTROLIG_IDENT -> "[{\"gradering\": \"FORTROLIG\"}]"
        UGRADERT_IDENT -> "[{\"gradering\": \"UGRADERT\"}]"
        TOM_ADRESSEBESKYTTELSE_IDENT -> "[]"
        else -> "[{\"gradering\": \"UGRADERT\"}]"
    }
}

const val STRENGT_FORTROLIG_IDENT = "11111100000"
const val STRENGT_FORTROLIG_UTLAND_IDENT = "22222200000"
const val FORTROLIG_IDENT = "33333300000"
const val UGRADERT_IDENT = "55555500000"
const val TOM_ADRESSEBESKYTTELSE_IDENT = "44444400000"
const val IKKE_FUNNET_IDENT = "66666600000"
