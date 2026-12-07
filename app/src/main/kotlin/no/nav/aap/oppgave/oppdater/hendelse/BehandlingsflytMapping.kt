package no.nav.aap.oppgave.oppdater.hendelse

import no.nav.aap.behandlingsflyt.kontrakt.avklaringsbehov.Definisjon
import no.nav.aap.behandlingsflyt.kontrakt.avklaringsbehov.Status
import no.nav.aap.behandlingsflyt.kontrakt.behandling.TypeBehandling
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.AvklaringsbehovHendelseDto
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.BehandlingFlytStoppetHendelse
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.EndringDTO
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.GjenståendeSykedagerDto
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.GjenståendeSykedagerGrunnlagDto
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.InnsendingType
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.MottattDokumentDto
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.NySakEtterOpphørArenaDto
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.UførevedtakDto
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.UførevedtakResultatDto
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.ÅrsakTilReturKode
import no.nav.aap.behandlingsflyt.kontrakt.sak.Saksnummer
import no.nav.aap.komponenter.miljo.Miljø
import no.nav.aap.oppgave.AvklaringsbehovKode
import no.nav.aap.oppgave.GjenståendeSykedagerGrunnlag
import no.nav.aap.oppgave.gjenståendesykedager.GjenståendeSykedager
import no.nav.aap.oppgave.mottattdokument.MottattDokument
import no.nav.aap.oppgave.nysaketteropphor.NySakEtterOpphørArena
import no.nav.aap.oppgave.uføreVedtak.UføreVedtak
import no.nav.aap.oppgave.verdityper.BehandlingMetadata
import no.nav.aap.oppgave.verdityper.Behandlingstype
import no.nav.aap.oppgave.verdityper.UføreVedtakStatus
import org.slf4j.LoggerFactory
import java.time.LocalDate
import java.util.UUID
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.BehandlingMetadata as BehandlingsflytMetadata

private val logger = LoggerFactory.getLogger(OppgaveOppdatering::class.java)

val DAGER_TIL_PÅMINNELSE = if (Miljø.erProd()) 22L else 1L

fun BehandlingFlytStoppetHendelse.tilOppgaveOppdatering(): OppgaveOppdatering {
    return OppgaveOppdatering(
        personIdent = this.personIdent,
        saksnummer = this.saksnummer.toString(),
        referanse = this.referanse.referanse,
        vurderingsbehov = this.vurderingsbehov,
        behandlingStatus = this.status.tilBehandlingsstatus(),
        årsakTilOpprettelse = this.årsakTilOpprettelse.name,
        behandlingstype = this.behandlingType.tilBehandlingstype(),
        behandlingMetadata = this.behandlingMetadata.tilBehandlingMetadata(),
        opprettetTidspunkt = this.opprettetTidspunkt,
        avklaringsbehov = this.avklaringsbehov.tilAvklaringsbehovHendelseForBehandlingsflytUtenVentebehov(
            this.saksnummer,
            this.behandlingType.tilBehandlingstype()
        ),
        reserverTilPerAvklaringsbehov = this.reserverTilPerAvklaringsbehov.filterValues { it != KELVIN },
        relevanteIdenter = this.relevanteIdenterPåBehandling ?: emptyList(),
        venteInformasjon = if (this.erPåVent) {
            this.utledVenteInformasjon()
        } else null,
        tattAvVentAutomatisk = !this.erPåVent && this.avklaringsbehov.filter { it.avklaringsbehovDefinisjon.erVentebehov() }
            .tilAvklaringsbehovHendelseForBehandlingsflyt().kelvinTokBehandlingAvVent(),
        mottattDokumenter = mottattDokumenter.tilMottattDokumenter(this.referanse.referanse),
        uføreVedtak = this.uføreVedtak?.tilUførevedtak(this.referanse.referanse),
        skalViseForespørselSendt = this.avklaringsbehov.skalViseForespørselSendt(this.mottattDokumenter),
        utledetPåminnelseDato = this.avklaringsbehov.utledPåminnelseDato(this.mottattDokumenter),
        aktivtAvklaringsbehov = this.aktivtAvklaringsbehov?.let { AvklaringsbehovKode(it.kode.name) },
        gjenståendeSykedager = this.gjenståendeSykedager?.tilGjenståendeSykedager(),
        saksbehandlereSomIkkeKanBeslutte = this.saksbehandlereSomIkkeKanBeslutte,
        nySakEtterOpphørArena = this.nySakEtterOpphørArena?.tilNySakEtterOpphørArena()
    )
}

private fun NySakEtterOpphørArenaDto.tilNySakEtterOpphørArena() = NySakEtterOpphørArena(
    erKantIKant = this.erKantIKant,
    maksdato = this.maksdato,
    kravFradato = this.kravFradato,
)

private fun List<AvklaringsbehovHendelseDto>.skalViseForespørselSendt(mottattDokumenter: List<MottattDokumentDto>): Boolean {
    val bestillLegeerklæring = this.firstOrNull {
        it.avklaringsbehovDefinisjon == Definisjon.BESTILL_LEGEERKLÆRING
    } ?: return false

    val sisteOpprettetTidspunkt = requireNotNull(bestillLegeerklæring.endringer
        .filter { it.status == Status.OPPRETTET }
        .maxByOrNull { it.tidsstempel }
        ?.tidsstempel) {
        "Fikk hendelse fra behandlingsflyt der det ikke finnes OPPRETTET-endring på ventebehovet"
    }

    val mottattHelseopplysning = mottattDokumenter
        .filter { it.type == InnsendingType.LEGEERKLÆRING || it.type == InnsendingType.DIALOGMELDING }

    // Forespørselen regnes som besvart hvis en legeerklæring eller dialogmelding er mottatt etter at forespørselen er sendt
    val erBesvart = mottattHelseopplysning.any { it.mottattTidspunkt.isAfter(sisteOpprettetTidspunkt) }
    return !erBesvart
}


// TODO: slett når dokumentinnhenting har all data
private fun List<AvklaringsbehovHendelseDto>.utledPåminnelseDato(
    mottattDokumenter: List<MottattDokumentDto>
): LocalDate? {
    val bestillLegeerklæring = this.firstOrNull {
        it.avklaringsbehovDefinisjon == Definisjon.BESTILL_LEGEERKLÆRING
    } ?: return null

    val sisteOpprettetTidspunkt = bestillLegeerklæring.endringer
        .filter { it.status == Status.OPPRETTET }
        .maxByOrNull { it.tidsstempel }
        ?.tidsstempel
        ?: return null

    val mottattHelseopplysning = mottattDokumenter
        .filter { it.type == InnsendingType.LEGEERKLÆRING || it.type == InnsendingType.DIALOGMELDING }

    // Forespørselen regnes som besvart hvis en legeerklæring eller dialogmelding er mottatt etter at forespørselen er sendt
    val erBesvart = mottattHelseopplysning.any { it.mottattTidspunkt.isAfter(sisteOpprettetTidspunkt) }
    if (erBesvart) {
        return null
    }

    return sisteOpprettetTidspunkt.toLocalDate().plusDays(DAGER_TIL_PÅMINNELSE)
}

private fun BehandlingFlytStoppetHendelse.utledVenteInformasjon(): VenteInformasjon? {
    val ventebehov =
        this.avklaringsbehov.filter { it.avklaringsbehovDefinisjon.erVentebehov() && it.status.erÅpent() }
    if (ventebehov.size != 1) {
        logger.warn("Mer enn ett åpent ventebehov. Referanse: ${this.referanse.referanse}. Velger første.")
    }
    val førsteVentebehov = ventebehov.first()
    val siste = førsteVentebehov.endringer.tilEndringerForBehandlingsflyt().maxByOrNull { it.tidsstempel }!!
    if (siste.påVentTil == null) {
        logger.warn("Behandlingen er markert som påVent, men ventebehovet mangler frist. Behov $førsteVentebehov.")
        return null
    } else {
        // Her gjør vi noen antakelser om at åpne ventebehov alltid har årsak og frist.
        return VenteInformasjon(
            årsakTilSattPåVent = siste.påVentÅrsak,
            frist = siste.påVentTil,
            sattPåVentAv = siste.endretAv,
            begrunnelse = siste.begrunnelse
        )
    }
}

private fun List<MottattDokumentDto>.tilMottattDokumenter(behandlingRef: UUID): List<MottattDokument> {
    return map {
        MottattDokument(
            type = it.type.name,
            behandlingRef = behandlingRef,
            referanse = it.referanse.verdi,
            mottattTidspunkt = it.mottattTidspunkt,
        )
    }
}

private fun UførevedtakDto.tilUførevedtak(behandlingRef: UUID): UføreVedtak {
    return UføreVedtak(
        referanse = behandlingRef,
        virkningsdato = this.virkningsdato,
        status = when (this.resultat) {
            UførevedtakResultatDto.OPPHØR -> UføreVedtakStatus.OPPHØR
            UførevedtakResultatDto.AVSLAG -> UføreVedtakStatus.AVSLAG
            UførevedtakResultatDto.ENDRET -> UføreVedtakStatus.ENDRET
            UførevedtakResultatDto.INNVILGELSE -> UføreVedtakStatus.INNVILGELSE
        },
    )
}

private fun GjenståendeSykedagerDto.tilGjenståendeSykedager() = GjenståendeSykedager(
    grunnlag = when (this.grunnlag) {
        GjenståendeSykedagerGrunnlagDto.VEDTAK_I_NY_LØSNING -> GjenståendeSykedagerGrunnlag.VEDTAK_I_NY_LØSNING
        GjenståendeSykedagerGrunnlagDto.SISTE_UTBETALING_I_INFOTRYGD -> GjenståendeSykedagerGrunnlag.SISTE_UTBETALING_I_INFOTRYGD
        GjenståendeSykedagerGrunnlagDto.MAKSDATO_I_INFOTRYGD -> GjenståendeSykedagerGrunnlag.MAKSDATO_I_INFOTRYGD
        GjenståendeSykedagerGrunnlagDto.MANGLER_MAKSDATO_I_INFOTRYGD -> GjenståendeSykedagerGrunnlag.MANGLER_MAKSDATO_I_INFOTRYGD
        GjenståendeSykedagerGrunnlagDto.INGEN_SYKEPENGER_SISTE_26_UKER -> GjenståendeSykedagerGrunnlag.INGEN_SYKEPENGER_SISTE_26_UKER
    },
    gjenståendeDager = this.gjenståendeDager,
    vurdertTilOgMed = this.vurdertTilOgMed,
    maksdato = this.maksdato,
)

private fun TypeBehandling.tilBehandlingstype() =
    when (this) {
        TypeBehandling.Førstegangsbehandling -> Behandlingstype.FØRSTEGANGSBEHANDLING
        TypeBehandling.Revurdering -> Behandlingstype.REVURDERING
        TypeBehandling.Tilbakekreving -> Behandlingstype.TILBAKEKREVING
        TypeBehandling.Klage -> Behandlingstype.KLAGE
        TypeBehandling.SvarFraAndreinstans -> Behandlingstype.SVAR_FRA_ANDREINSTANS
        TypeBehandling.OppfølgingsBehandling -> Behandlingstype.OPPFØLGINGSBEHANDLING
        TypeBehandling.Aktivitetsplikt -> Behandlingstype.AKTIVITETSPLIKT
        TypeBehandling.Aktivitetsplikt11_9 -> Behandlingstype.AKTIVITETSPLIKT_11_9
        TypeBehandling.Utenlandsopphold -> Behandlingstype.UTENLANDSOPPHOLD
    }

private fun BehandlingsflytMetadata?.tilBehandlingMetadata(): BehandlingMetadata? =
    when (this) {
        BehandlingsflytMetadata.AVSLAG_11_5_FØRSTEGANGSBEHANDLING -> BehandlingMetadata.AVSLAG_11_5_FØRSTEGANGSBEHANDLING
        null -> null
    }

private fun List<AvklaringsbehovHendelseDto>.tilAvklaringsbehovHendelseForBehandlingsflytUtenVentebehov(
    saksnummer: Saksnummer,
    behandlingType: Behandlingstype
): List<AvklaringsbehovHendelse> {
    val avklaringsbehovUtenVentebehov = this
        .filter { !it.avklaringsbehovDefinisjon.erVentebehov() }
        .tilAvklaringsbehovHendelseForBehandlingsflyt()
    if (avklaringsbehovUtenVentebehov.isEmpty() && this.isNotEmpty() && !this.erOppfølgingsbehandlingPåVent(
            behandlingType
        )
    ) {
        // når det bare er ventebehov opprettes ikke oppgave, og behandlingen blir borte fra oppgavelista
        // unntaket er å vente på frist på oppfølgingsbehandling, den skal ikke opprette oppgave.
        logger.error("Mottok hendelse fra behandlingsflyt med bare ventebehov: ${this.map { it.avklaringsbehovDefinisjon.name }} på sak $saksnummer")
    }
    return avklaringsbehovUtenVentebehov
}

private fun List<AvklaringsbehovHendelseDto>.erOppfølgingsbehandlingPåVent(behandlingType: Behandlingstype): Boolean {
    return behandlingType == Behandlingstype.OPPFØLGINGSBEHANDLING && this.map { it.avklaringsbehovDefinisjon }
        .contains(Definisjon.VENT_PÅ_OPPFØLGING)
}

private fun List<AvklaringsbehovHendelseDto>.tilAvklaringsbehovHendelseForBehandlingsflyt(): List<AvklaringsbehovHendelse> {
    return this.map {
        AvklaringsbehovHendelse(
            avklaringsbehovKode = AvklaringsbehovKode(it.avklaringsbehovDefinisjon.kode.name),
            status = it.status.tilAvklaringsbehovStatus(),
            endringer = it.endringer.tilEndringerForBehandlingsflyt(),
        )
    }
}

private fun List<EndringDTO>.tilEndringerForBehandlingsflyt() =
    this.map {
        Endring(
            status = it.status.tilAvklaringsbehovStatus(),
            tidsstempel = it.tidsstempel,
            endretAv = it.endretAv,
            påVentTil = it.frist,
            påVentÅrsak = it.årsakTilSattPåVent?.name,
            begrunnelse = it.begrunnelse,
            årsakTilRetur = it.årsakTilRetur.map { årsak -> ÅrsakTilReturKode.valueOf(årsak.årsak.name) }
        )
    }

fun String?.nullIfBlank() = if (this.isNullOrBlank()) null else this

private fun no.nav.aap.behandlingsflyt.kontrakt.behandling.Status.tilBehandlingsstatus(): BehandlingStatus {
    val erAvsluttet = this == no.nav.aap.behandlingsflyt.kontrakt.behandling.Status.AVSLUTTET

    if (erAvsluttet) {
        return BehandlingStatus.LUKKET
    }
    return BehandlingStatus.ÅPEN
}

fun Status.tilAvklaringsbehovStatus(): AvklaringsbehovStatus {
    return when (this) {
        Status.OPPRETTET -> AvklaringsbehovStatus.OPPRETTET
        Status.AVSLUTTET -> AvklaringsbehovStatus.AVSLUTTET
        Status.TOTRINNS_VURDERT -> AvklaringsbehovStatus.TOTRINNS_VURDERT
        Status.SENDT_TILBAKE_FRA_BESLUTTER -> AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER
        Status.KVALITETSSIKRET -> AvklaringsbehovStatus.KVALITETSSIKRET
        Status.SENDT_TILBAKE_FRA_KVALITETSSIKRER -> AvklaringsbehovStatus.SENDT_TILBAKE_FRA_KVALITETSSIKRER
        Status.AVBRUTT -> AvklaringsbehovStatus.AVBRUTT
    }
}
