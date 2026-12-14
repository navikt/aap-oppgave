package no.nav.aap.oppgave.plukk

import no.nav.aap.behandlingsflyt.kontrakt.avklaringsbehov.Definisjon
import no.nav.aap.komponenter.httpklient.httpclient.tokenprovider.OidcToken
import no.nav.aap.oppgave.AvklaringsbehovReferanseDto
import no.nav.aap.oppgave.Oppgave
import no.nav.aap.oppgave.tilbakekreving.TilbakeKrevingAvklaringsbehovKoder
import no.nav.aap.oppgave.unntaksvurdering.Vurdering1112AvklaringsbehovKoder
import no.nav.aap.oppgave.verdityper.Behandlingstype
import no.nav.aap.tilgang.BehandlingTilgangRequest
import no.nav.aap.tilgang.JournalpostTilgangRequest
import no.nav.aap.tilgang.Operasjon
import no.nav.aap.tilgang.PersonTilgangRequest
import no.nav.aap.tilgang.Rolle
import no.nav.aap.tilgang.TilbakekrevingTilgangRequest
import no.nav.aap.tilgang.TilgangGateway
import no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon as PostmottakDefinisjon

object TilgangService {

    suspend fun sjekkTilgang(
        oppgave: Oppgave,
        token: OidcToken,
        operasjon: Operasjon = Operasjon.SAKSBEHANDLE
    ): Boolean {
        return if (oppgave.behandlingstype == Behandlingstype.ARENA_UNNTAK_11_12) {
            // Arena-saker finnes ikke i behandlingsflyt. Samme sjekk som aap-arena-unntaksvurdering-backend gjør selv.
            TilgangGateway.harTilgangTilPerson(
                PersonTilgangRequest(
                    personIdent = oppgave.personIdent,
                    påkrevdRolle = utledPåkrevdRolleForVurdering1112(oppgave.avklaringsbehovKode),
                    operasjon = operasjon
                ), token
            ).tilgang
        } else {
            sjekkTilgang(oppgave.tilAvklaringsbehovReferanseDto(), token, operasjon)
        }
    }

    private suspend fun sjekkTilgang(
        avklaringsbehovReferanse: AvklaringsbehovReferanseDto,
        token: OidcToken,
        operasjon: Operasjon
    ): Boolean {
        return if (avklaringsbehovReferanse.journalpostId != null) {
            TilgangGateway.harTilgangTilJournalpost(
                JournalpostTilgangRequest(
                    journalpostId = avklaringsbehovReferanse.journalpostId!!,
                    påkrevdRolle = avklaringsbehovReferanse.utledPåkrevdRolle(),
                    operasjon = operasjon
                ), token
            ).tilgang
        } else if (avklaringsbehovReferanse.behandlingstype == Behandlingstype.TILBAKEKREVING) {
            TilgangGateway.harTilgangTilTilbakekreving(
                TilbakekrevingTilgangRequest(
                    behandlingsreferanse = avklaringsbehovReferanse.referanse!!,
                    saksnummer = avklaringsbehovReferanse.saksnummer!!,
                    påkrevdRoller = utledPåkrevdRolleForTilbakekreving(avklaringsbehovReferanse.avklaringsbehovKode),
                    operasjon = operasjon
                ), token
            ).tilgang
        } else {
            TilgangGateway.harTilgangTilBehandling(
                BehandlingTilgangRequest(
                    behandlingsreferanse = avklaringsbehovReferanse.referanse!!,
                    påkrevdRolle = avklaringsbehovReferanse.utledPåkrevdRolle(),
                    operasjon = operasjon
                ), token
            ).tilgang
        }
    }

    private fun utledPåkrevdRolleForTilbakekreving(avklaringsbehovKode: String): List<Rolle> {
        val kode = TilbakeKrevingAvklaringsbehovKoder.fraKode(avklaringsbehovKode)
        return when (kode) {
            TilbakeKrevingAvklaringsbehovKoder.BESLUTTER_VEDTAK_TILBAKEKREVING -> listOf(Rolle.BESLUTTER)
            TilbakeKrevingAvklaringsbehovKoder.SAKSBEHANDLE_TILBAKEKREVING -> listOf(Rolle.SAKSBEHANDLER_NASJONAL)
        }
    }

    internal fun utledPåkrevdRolleForVurdering1112(avklaringsbehovKode: String): List<Rolle> {
        return when (Vurdering1112AvklaringsbehovKoder.fraKode(avklaringsbehovKode)) {
            Vurdering1112AvklaringsbehovKoder.VURDER_11_12 -> listOf(Rolle.SAKSBEHANDLER_OPPFOLGING)
            Vurdering1112AvklaringsbehovKoder.BESLUTT_11_12 -> listOf(Rolle.BESLUTTER)
        }
    }
}

private fun AvklaringsbehovReferanseDto.utledPåkrevdRolle(): List<Rolle> {
    return if (behandlingstype.fraBehandlingsflyt) {
        Definisjon.forKode(avklaringsbehovKode).løsesAv
    } else {
        PostmottakDefinisjon.forKode(avklaringsbehovKode).løsesAv
    }
}
