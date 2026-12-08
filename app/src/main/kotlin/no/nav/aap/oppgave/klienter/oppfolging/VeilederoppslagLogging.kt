package no.nav.aap.oppgave.klienter.oppfolging

import org.slf4j.Logger
import java.io.IOException
import java.net.URI

internal fun <T> loggVeilederoppslag(logger: Logger, uri: URI, oppslag: () -> T): T =
    try {
        oppslag()
    } catch (feil: IOException) {
        val rotårsak = generateSequence<Throwable>(feil) { it.cause }.last()
        logger.warn(
            "Feil ved henting av veileder fra vert={}. Feiltype={}, rotårsak={}. Kaster feilen videre.",
            uri.host,
            feil.javaClass.name,
            rotårsak.javaClass.name,
        )
        throw feil
    }
