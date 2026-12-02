package no.nav.aap.oppgave.liste

enum class OppgaveSorteringFelt {
    PERSONIDENT,
    SAKSNUMMER,
    BEHANDLINGSTYPE,
    BEHANDLING_OPPRETTET,
    ÅRSAK_TIL_OPPRETTELSE,
    AVKLARINGSBEHOV_KODE,
    OPPRETTET_TIDSPUNKT,
    RESERVERT_AV,
    TILBAKEKREVINGS_BELOP,
    MAKSDATO_SP,
    MAKSDATO_ARENA,
    KRAVDATO_ARENA,
    HASTEMARKERT_DATO,
}

enum class OppgaveSorteringRekkefølge {
    ASC,
    DESC,
}
data class OppgaveSortering (
    val sortBy: OppgaveSorteringFelt?,
    val sortOrder: OppgaveSorteringRekkefølge?
)
