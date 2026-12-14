package no.nav.aap.oppgave.verdityper

enum class Behandlingstype(val fraBehandlingsflyt: Boolean) {
    // Fra behandlingsflyt
    FØRSTEGANGSBEHANDLING(true),
    REVURDERING(true),
    TILBAKEKREVING(true),
    KLAGE(true),
    SVAR_FRA_ANDREINSTANS(true),
    OPPFØLGINGSBEHANDLING(true),
    AKTIVITETSPLIKT(true),
    AKTIVITETSPLIKT_11_9(true),
    UTENLANDSOPPHOLD(true),

    // Fra postmottak
    FORDELING(false),
    DOKUMENT_HÅNDTERING(false),
    JOURNALFØRING(false),
    UNDER_18(false),

    // Fra arena-unntaksvurdering
    ARENA_UNNTAK_11_12(false),
}
