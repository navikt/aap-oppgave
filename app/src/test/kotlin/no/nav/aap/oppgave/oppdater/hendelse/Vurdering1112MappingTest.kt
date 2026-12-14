package no.nav.aap.oppgave.oppdater.hendelse

import no.nav.aap.oppgave.unntaksvurdering.Vurdering1112AvklaringsbehovKoder
import no.nav.aap.oppgave.unntaksvurdering.Vurdering1112OppdatertHendelse
import no.nav.aap.oppgave.unntaksvurdering.Vurdering1112Retur
import no.nav.aap.oppgave.unntaksvurdering.Vurdering1112Status
import no.nav.aap.oppgave.verdityper.Behandlingstype
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDateTime
import java.util.UUID

class Vurdering1112MappingTest {

    private val nå = LocalDateTime.now()
    private val vurder = Vurdering1112AvklaringsbehovKoder.VURDER_11_12.tilAvklaringsbehovKode()
    private val beslutt = Vurdering1112AvklaringsbehovKoder.BESLUTT_11_12.tilAvklaringsbehovKode()

    @Test
    fun `åpen vurdering gir aktivt vurderingsbehov`() {
        val oppdatering = hendelse(Vurdering1112Status.ÅPEN).tilOppgaveOppdatering()

        assertThat(oppdatering.behandlingstype).isEqualTo(Behandlingstype.ARENA_UNNTAK_11_12)
        assertThat(oppdatering.behandlingStatus).isEqualTo(BehandlingStatus.ÅPEN)
        assertThat(oppdatering.saksnummer).isEqualTo("2024-123")
        assertThat(oppdatering.journalpostId).isNull()
        assertThat(oppdatering.aktivtAvklaringsbehov).isEqualTo(vurder)
        assertThat(oppdatering.avklaringsbehov.single().status).isEqualTo(AvklaringsbehovStatus.OPPRETTET)
    }

    @Test
    fun `til beslutning avslutter vurdering og gir aktivt beslutterbehov`() {
        val oppdatering = hendelse(
            Vurdering1112Status.TIL_BESLUTNING,
            sendtTilBeslutningAv = "V123456",
            vurdertAv = listOf("V123456"),
        ).tilOppgaveOppdatering()

        assertThat(oppdatering.aktivtAvklaringsbehov).isEqualTo(beslutt)
        assertThat(oppdatering.saksbehandlereSomIkkeKanBeslutte).containsExactly("V123456")

        val vurderBehov = oppdatering.avklaringsbehov.single { it.avklaringsbehovKode == vurder }
        assertThat(vurderBehov.status).isEqualTo(AvklaringsbehovStatus.AVSLUTTET)
        assertThat(vurderBehov.endringer.single { it.status == AvklaringsbehovStatus.AVSLUTTET }.endretAv)
            .isEqualTo("V123456")

        val beslutterBehov = oppdatering.avklaringsbehov.single { it.avklaringsbehovKode == beslutt }
        assertThat(beslutterBehov.status).isEqualTo(AvklaringsbehovStatus.OPPRETTET)
    }

    @Test
    fun `sendt tilbake gir retur på vurderingsbehovet med beslutters begrunnelse`() {
        val oppdatering = hendelse(
            Vurdering1112Status.SENDT_TILBAKE,
            sendtTilBeslutningAv = "V123456",
            retur = Vurdering1112Retur("B123456", "Mangler dokumentasjon", nå),
        ).tilOppgaveOppdatering()

        assertThat(oppdatering.aktivtAvklaringsbehov).isEqualTo(vurder)

        val vurderBehov = oppdatering.avklaringsbehov.single { it.avklaringsbehovKode == vurder }
        assertThat(vurderBehov.status).isEqualTo(AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER)
        val retur = vurderBehov.endringer.single { it.status == AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER }
        assertThat(retur.endretAv).isEqualTo("B123456")
        assertThat(retur.begrunnelse).isEqualTo("Mangler dokumentasjon")
        assertThat(vurderBehov.endringer.single { it.status == AvklaringsbehovStatus.AVSLUTTET }.endretAv)
            .isEqualTo("V123456")

        val beslutterBehov = oppdatering.avklaringsbehov.single { it.avklaringsbehovKode == beslutt }
        assertThat(beslutterBehov.status).isEqualTo(AvklaringsbehovStatus.AVSLUTTET)
    }

    @Test
    fun `retur uten begrunnelse gir tom begrunnelse`() {
        val oppdatering = hendelse(
            Vurdering1112Status.SENDT_TILBAKE,
            sendtTilBeslutningAv = "V123456",
            retur = Vurdering1112Retur("B123456", null, nå),
        ).tilOppgaveOppdatering()

        val retur = oppdatering.avklaringsbehov.single { it.avklaringsbehovKode == vurder }
            .endringer.single { it.status == AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER }
        assertThat(retur.begrunnelse).isEmpty()
    }

    @Test
    fun `besluttet lukker behandlingen`() {
        val oppdatering = hendelse(Vurdering1112Status.BESLUTTET).tilOppgaveOppdatering()

        assertThat(oppdatering.behandlingStatus).isEqualTo(BehandlingStatus.LUKKET)
        assertThat(oppdatering.aktivtAvklaringsbehov).isNull()
    }

    @Test
    fun `avsluttet uten beslutning lukker behandlingen`() {
        val oppdatering = hendelse(Vurdering1112Status.AVSLUTTET).tilOppgaveOppdatering()

        assertThat(oppdatering.behandlingStatus).isEqualTo(BehandlingStatus.LUKKET)
        assertThat(oppdatering.aktivtAvklaringsbehov).isNull()
        assertThat(oppdatering.avklaringsbehov).isEmpty()
    }

    @Test
    fun `avsluttet krever verken innsending eller retur`() {
        val oppdatering = hendelse(
            Vurdering1112Status.AVSLUTTET,
            sendtTilBeslutningAv = null,
            sendtTilBeslutningTidspunkt = null,
            retur = null,
        ).tilOppgaveOppdatering()

        assertThat(oppdatering.behandlingStatus).isEqualTo(BehandlingStatus.LUKKET)
    }

    @Test
    fun `innsending til beslutning får tidspunktet fra hendelsen`() {
        val sendtTidspunkt = nå.minusHours(3)
        val oppdatering = hendelse(
            Vurdering1112Status.TIL_BESLUTNING,
            sendtTilBeslutningAv = "V123456",
            sendtTilBeslutningTidspunkt = sendtTidspunkt,
        ).tilOppgaveOppdatering()

        val innsending = oppdatering.avklaringsbehov.single { it.avklaringsbehovKode == vurder }
            .endringer.single { it.status == AvklaringsbehovStatus.AVSLUTTET }
        assertThat(innsending.tidsstempel).isEqualTo(sendtTidspunkt)
    }

    @Test
    fun `manglende vurdertAv gir ukjent ikke-beslutter`() {
        val oppdatering = hendelse(
            Vurdering1112Status.TIL_BESLUTNING,
            sendtTilBeslutningAv = "V123456",
            vurdertAv = null,
        ).tilOppgaveOppdatering()

        assertThat(oppdatering.saksbehandlereSomIkkeKanBeslutte).isNull()
    }

    @Test
    fun `avviser til beslutning uten sendtTilBeslutningAv`() {
        assertThrows<IllegalArgumentException> {
            hendelse(Vurdering1112Status.TIL_BESLUTNING).tilOppgaveOppdatering()
        }
    }

    @Test
    fun `avviser til beslutning uten sendtTilBeslutningTidspunkt`() {
        assertThrows<IllegalArgumentException> {
            hendelse(
                Vurdering1112Status.TIL_BESLUTNING,
                sendtTilBeslutningAv = "V123456",
                sendtTilBeslutningTidspunkt = null,
            ).tilOppgaveOppdatering()
        }
    }

    @Test
    fun `avviser sendt tilbake uten retur`() {
        assertThrows<IllegalArgumentException> {
            hendelse(Vurdering1112Status.SENDT_TILBAKE, sendtTilBeslutningAv = "V123456").tilOppgaveOppdatering()
        }
    }

    private fun hendelse(
        status: Vurdering1112Status,
        sendtTilBeslutningAv: String? = null,
        sendtTilBeslutningTidspunkt: LocalDateTime? = sendtTilBeslutningAv?.let { nå.minusHours(2) },
        retur: Vurdering1112Retur? = null,
        vurdertAv: List<String>? = null,
    ) = Vurdering1112OppdatertHendelse(
        referanse = UUID.randomUUID(),
        arenasaksnummer = "2024-123",
        personIdent = "12345678901",
        opprettetTidspunkt = nå.minusDays(1),
        status = status,
        sendtTilBeslutningAv = sendtTilBeslutningAv,
        sendtTilBeslutningTidspunkt = sendtTilBeslutningTidspunkt,
        retur = retur,
        vurdertAv = vurdertAv,
    )
}
