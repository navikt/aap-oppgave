package no.nav.aap.oppgave.oppdater.hendelse

import no.nav.aap.oppgave.unntaksvurdering.Vurdering1112AvklaringsbehovKoder
import no.nav.aap.oppgave.unntaksvurdering.Vurdering1112OppdatertHendelse
import no.nav.aap.oppgave.unntaksvurdering.Vurdering1112Retur
import no.nav.aap.oppgave.unntaksvurdering.Vurdering1112Status
import no.nav.aap.oppgave.verdityper.Behandlingstype
import java.time.LocalDateTime

/**
 * Vurderingen har to roller: veileder vurderer (VURDER_11_12) og beslutter beslutter (BESLUTT_11_12).
 * Unntaksvurdering sender bare status og hvem som gjorde hva. Her lages avklaringsbehov med endringer ut fra dette,
 * slik at retur fra beslutter og reservasjon til veileder fungerer som for behandlinger i Kelvin.
 */
fun Vurdering1112OppdatertHendelse.tilOppgaveOppdatering(): OppgaveOppdatering {
    validerPåkrevdeFelt()

    return OppgaveOppdatering(
        personIdent = personIdent,
        saksnummer = arenasaksnummer,
        referanse = referanse,
        journalpostId = null,
        behandlingStatus = if (status in setOf(Vurdering1112Status.BESLUTTET, Vurdering1112Status.AVSLUTTET))
            BehandlingStatus.LUKKET else BehandlingStatus.ÅPEN,
        behandlingstype = Behandlingstype.ARENA_UNNTAK_11_12,
        opprettetTidspunkt = opprettetTidspunkt,
        avklaringsbehov = tilAvklaringsbehov(),
        aktivtAvklaringsbehov = when (status) {
            Vurdering1112Status.ÅPEN,
            Vurdering1112Status.SENDT_TILBAKE -> VURDER
            Vurdering1112Status.TIL_BESLUTNING -> BESLUTT
            Vurdering1112Status.BESLUTTET,
            Vurdering1112Status.AVSLUTTET -> null
        },
        vurderingsbehov = emptyList(),
        årsakTilOpprettelse = null,
        mottattDokumenter = emptyList(),
        saksbehandlereSomIkkeKanBeslutte = vurdertAv,
    )
}

private val VURDER = Vurdering1112AvklaringsbehovKoder.VURDER_11_12.tilAvklaringsbehovKode()
private val BESLUTT = Vurdering1112AvklaringsbehovKoder.BESLUTT_11_12.tilAvklaringsbehovKode()

private fun Vurdering1112OppdatertHendelse.validerPåkrevdeFelt() {
    if (status in setOf(Vurdering1112Status.TIL_BESLUTNING, Vurdering1112Status.SENDT_TILBAKE)) {
        requireNotNull(sendtTilBeslutningAv) { "sendtTilBeslutningAv må være satt når status er $status. Referanse: $referanse" }
        requireNotNull(sendtTilBeslutningTidspunkt) { "sendtTilBeslutningTidspunkt må være satt når status er $status. Referanse: $referanse" }
    }
    if (status == Vurdering1112Status.SENDT_TILBAKE) {
        requireNotNull(retur) { "retur må være satt når status er $status. Referanse: $referanse" }
    }
}

private fun Vurdering1112OppdatertHendelse.tilAvklaringsbehov(): List<AvklaringsbehovHendelse> {
    val opprettet = endring(AvklaringsbehovStatus.OPPRETTET, opprettetTidspunkt, UNNTAKSVURDERING)

    return when (status) {
        Vurdering1112Status.ÅPEN -> listOf(
            AvklaringsbehovHendelse(VURDER, AvklaringsbehovStatus.OPPRETTET, listOf(opprettet)),
        )

        Vurdering1112Status.TIL_BESLUTNING -> listOf(
            AvklaringsbehovHendelse(
                VURDER, AvklaringsbehovStatus.AVSLUTTET, listOf(opprettet, sendtTilBeslutning())
            ),
            AvklaringsbehovHendelse(BESLUTT, AvklaringsbehovStatus.OPPRETTET, listOf(opprettet)),
        )

        Vurdering1112Status.SENDT_TILBAKE -> {
            val retur = requireNotNull(retur)
            listOf(
                AvklaringsbehovHendelse(
                    VURDER,
                    AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER,
                    listOf(opprettet, sendtTilBeslutning(), retur.tilReturEndring()),
                ),
                AvklaringsbehovHendelse(
                    BESLUTT,
                    AvklaringsbehovStatus.AVSLUTTET,
                    listOf(opprettet, endring(AvklaringsbehovStatus.AVSLUTTET, retur.tidspunkt, retur.beslutter)),
                ),
            )
        }

        Vurdering1112Status.BESLUTTET,
        Vurdering1112Status.AVSLUTTET -> emptyList()
    }
}

private fun Vurdering1112OppdatertHendelse.sendtTilBeslutning() = endring(
    AvklaringsbehovStatus.AVSLUTTET,
    requireNotNull(sendtTilBeslutningTidspunkt),
    requireNotNull(sendtTilBeslutningAv),
)

private fun Vurdering1112Retur.tilReturEndring() = endring(
    AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER,
    tidspunkt,
    beslutter,
    begrunnelse = begrunnelse.orEmpty(),
)

private fun endring(
    status: AvklaringsbehovStatus,
    tidsstempel: LocalDateTime,
    endretAv: String,
    begrunnelse: String? = null,
) = Endring(
    status = status,
    tidsstempel = tidsstempel,
    endretAv = endretAv,
    påVentTil = null,
    påVentÅrsak = null,
    begrunnelse = begrunnelse,
)
