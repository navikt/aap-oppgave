package no.nav.aap.oppgave.unntaksvurdering

import java.time.LocalDateTime
import java.util.UUID

/**
 * Sendes fra aap-arena-unntaksvurdering-backend hver gang en § 11-12-vurdering for en Arena-sak endrer status.
 *
 * @param referanse Stabil referanse til vurderingen. Brukes som behandlingsreferanse i oppgave.
 * @param sendtTilBeslutningAv Ident på veileder som sist sendte vurderingen til beslutning.
 *  Påkrevd for [Vurdering1112Status.TIL_BESLUTNING] og [Vurdering1112Status.SENDT_TILBAKE].
 * @param sendtTilBeslutningTidspunkt Når vurderingen sist ble sendt til beslutning. Påkrevd sammen med [sendtTilBeslutningAv].
 * @param retur Siste retur fra beslutter. Påkrevd for [Vurdering1112Status.SENDT_TILBAKE].
 * @param vurdertAv Identer som har gjort vurderinger i saken, og som derfor ikke kan beslutte den.
 *  `null` betyr at listen ikke er sendt med, og da beholder oppgave den som er lagret fra før.
 *  Tom liste betyr at ingen er utelukket.
 */
data class Vurdering1112OppdatertHendelse(
    val referanse: UUID,
    val arenasaksnummer: String,
    val personIdent: String,
    val opprettetTidspunkt: LocalDateTime,
    val status: Vurdering1112Status,
    val sendtTilBeslutningAv: String? = null,
    val sendtTilBeslutningTidspunkt: LocalDateTime? = null,
    val retur: Vurdering1112Retur? = null,
    val vurdertAv: List<String>? = null,
)

enum class Vurdering1112Status {
    ÅPEN,
    TIL_BESLUTNING,
    SENDT_TILBAKE,
    BESLUTTET,
    /** Relevans NEI: vilkårene vurderes ikke, og behandlingen går ikke til beslutter. */
    AVSLUTTET,
}

data class Vurdering1112Retur(
    val beslutter: String,
    val begrunnelse: String?,
    val tidspunkt: LocalDateTime,
)
