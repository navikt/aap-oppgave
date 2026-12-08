package no.nav.aap.oppgave.mdc

import org.slf4j.MDC
import java.io.Closeable

data class LoggingKontekst(
    val saksnummer: String? = null,
    val journalpostId: String? = null,
    val referanse: String? = null,
) : Closeable {
    init {
        if (saksnummer != null) {
            MDC.put("saksnummer", saksnummer)
        }
        if (journalpostId != null) {
            MDC.put("journalpostId", journalpostId)
        }
        if (referanse != null) {
            MDC.put("referanse", referanse)
        }
    }

    override fun close() {
        if (saksnummer != null) {
            MDC.remove("saksnummer")
        }
        if (journalpostId != null) {
            MDC.remove("journalpostId")
        }
        if (referanse != null) {
            MDC.remove("referanse")
        }
    }
}