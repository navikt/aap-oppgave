package no.nav.aap.oppgave.oppdater

import no.nav.aap.behandlingsflyt.kontrakt.avklaringsbehov.Definisjon
import no.nav.aap.motor.FlytJobbRepository
import no.nav.aap.oppgave.AVKLARINGSBEHOV_FOR_BESLUTTER
import no.nav.aap.oppgave.AVKLARINGSBEHOV_FOR_SAKSBEHANDLER
import no.nav.aap.oppgave.AVKLARINGSBEHOV_FOR_SAKSBEHANDLER_POSTMOTTAK
import no.nav.aap.oppgave.AVKLARINGSBEHOV_FOR_VEILEDER
import no.nav.aap.oppgave.AVKLARINGSBEHOV_FOR_VEILEDER_OG_SAKSBEHANDLER
import no.nav.aap.oppgave.AVKLARINGSBEHOV_FOR_VEILEDER_POSTMOTTAK
import no.nav.aap.oppgave.AvklaringsbehovKode
import no.nav.aap.oppgave.ForespørselSendtTilBehandler
import no.nav.aap.oppgave.Oppgave
import no.nav.aap.oppgave.OppgaveId
import no.nav.aap.oppgave.OppgaveRepository
import no.nav.aap.oppgave.ReturInfo
import no.nav.aap.oppgave.beslutter.IkkeBeslutterRepository
import no.nav.aap.oppgave.enhet.IEnhetService
import no.nav.aap.oppgave.gjenståendesykedager.GjenståendeSykedagerRepository
import no.nav.aap.oppgave.klienter.dokumentinnhenting.DokumentinnhentingGateway
import no.nav.aap.oppgave.klienter.dokumentinnhenting.DokumentinnhentingGatewayImpl
import no.nav.aap.oppgave.klienter.nom.ansattinfo.AnsattInfoGateway
import no.nav.aap.oppgave.klienter.oppfolging.ISykefravarsoppfolgingGateway
import no.nav.aap.oppgave.klienter.oppfolging.IVeilarbarboppfolgingGateway
import no.nav.aap.oppgave.klienter.oppfolging.SykefravarsoppfolgingGateway
import no.nav.aap.oppgave.klienter.oppfolging.VeilarbarboppfolgingGateway
import no.nav.aap.oppgave.mottattdokument.MottattDokumentRepository
import no.nav.aap.oppgave.nysaketteropphor.NySakEtterOpphørArenaRepository
import no.nav.aap.oppgave.oppdater.hendelse.AvklaringsbehovHendelse
import no.nav.aap.oppgave.oppdater.hendelse.AvklaringsbehovStatus
import no.nav.aap.oppgave.oppdater.hendelse.BehandlingStatus
import no.nav.aap.oppgave.oppdater.hendelse.Endring
import no.nav.aap.oppgave.oppdater.hendelse.KELVIN
import no.nav.aap.oppgave.oppdater.hendelse.OppgaveOppdatering
import no.nav.aap.oppgave.oppdater.hendelse.TILBAKEKREVING
import no.nav.aap.oppgave.oppdater.hendelse.ÅPNE_STATUSER
import no.nav.aap.oppgave.plukk.ReserverOppgaveService
import no.nav.aap.oppgave.prosessering.sendOppgaveStatusOppdatering
import no.nav.aap.oppgave.påminnelse.PåminnelseInfo
import no.nav.aap.oppgave.påminnelse.PåminnelseStatus
import no.nav.aap.oppgave.statistikk.HendelseType
import no.nav.aap.oppgave.tilbakekreving.TilbakekrevingRepository
import no.nav.aap.oppgave.tilbakekreving.TilbakekrevingVars
import no.nav.aap.oppgave.uføreVedtak.UføreVedtakRepository
import no.nav.aap.oppgave.unleash.FeatureToggles
import no.nav.aap.oppgave.unleash.IUnleashService
import no.nav.aap.oppgave.unleash.UnleashServiceProvider
import no.nav.aap.oppgave.verdityper.Behandlingstype
import no.nav.aap.oppgave.verdityper.ReturStatus
import no.nav.aap.oppgave.verdityper.Status
import no.nav.aap.oppgave.verdityper.ÅrsakTilReturKode
import org.slf4j.LoggerFactory
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

class OppdaterOppgaveService(
    private val unleashService: IUnleashService = UnleashServiceProvider.provideUnleashService(),
    private val veilarbarboppfolgingKlient: IVeilarbarboppfolgingGateway = VeilarbarboppfolgingGateway,
    private val sykefravarsoppfolgingKlient: ISykefravarsoppfolgingGateway = SykefravarsoppfolgingGateway,
    private val dokumentinnhentingGateway: DokumentinnhentingGateway = DokumentinnhentingGatewayImpl.withClientCredentialsRestClient(),
    private val enhetService: IEnhetService,
    private val oppgaveRepository: OppgaveRepository,
    private val flytJobbRepository: FlytJobbRepository,
    private val tilbakekrevingRepository: TilbakekrevingRepository,
    private val mottattDokumentRepository: MottattDokumentRepository,
    private val markeringService: MarkeringService,
    private val uføreVedtakRepository: UføreVedtakRepository,
    private val gjenståendeSykedagerRepository: GjenståendeSykedagerRepository,
    private val ikkeBeslutterRepository: IkkeBeslutterRepository,
    private val ansattInfoGateway: AnsattInfoGateway,
    private val nySakEtterOpphørArenaRepository: NySakEtterOpphørArenaRepository,
) {

    private val log = LoggerFactory.getLogger(OppdaterOppgaveService::class.java)

    private val reserverOppgaveService = ReserverOppgaveService(
        oppgaveRepository,
        flytJobbRepository,
        ansattInfoGateway,
    )

    fun håndterNyOppgaveOppdatering(oppgaveOppdatering: OppgaveOppdatering) {
        val eksisterendeOppgaver = oppgaveRepository.hentOppgaver(referanse = oppgaveOppdatering.referanse)
        val oppgaveMap = eksisterendeOppgaver.associateBy({ AvklaringsbehovKode(it.avklaringsbehovKode) }, { it })

        when (oppgaveOppdatering.behandlingStatus) {
            BehandlingStatus.LUKKET -> avslutteOppgaver(eksisterendeOppgaver)
            else -> oppdaterOppgaver(oppgaveOppdatering, oppgaveMap)
        }

        markeringService.opprettMarkeringHendelser(oppgaveOppdatering).let { endringer ->
            if (endringer.any { it.erEndret() }) sendOppgaveStatusOppdatert(oppgaveOppdatering.referanse)
        }

        if (oppgaveOppdatering.uføreVedtak != null) uføreVedtakRepository.lagreUføreVedtak(
            oppgaveOppdatering.referanse,
            oppgaveOppdatering.uføreVedtak
        )

        if (oppgaveOppdatering.gjenståendeSykedager != null) gjenståendeSykedagerRepository.lagre(
            oppgaveOppdatering.referanse,
            oppgaveOppdatering.gjenståendeSykedager
        )

        if (oppgaveOppdatering.saksbehandlereSomIkkeKanBeslutte != null) ikkeBeslutterRepository.lagre(
            oppgaveOppdatering.referanse,
            oppgaveOppdatering.saksbehandlereSomIkkeKanBeslutte
        )

        if (oppgaveOppdatering.nySakEtterOpphørArena != null) nySakEtterOpphørArenaRepository.lagre(
            oppgaveOppdatering.referanse,
            oppgaveOppdatering.nySakEtterOpphørArena
        )

        validerOppgaveTilstandEtterOppdatering(oppgaveOppdatering.referanse)
    }

    private fun oppdaterOppgaver(
        oppgaveOppdatering: OppgaveOppdatering,
        oppgaveMap: Map<AvklaringsbehovKode, Oppgave>,
    ) {
        val åpentAvklaringsbehov = oppgaveOppdatering.aktivtAvklaringsbehov?.let {
            oppgaveOppdatering.avklaringsbehov.find { it.avklaringsbehovKode == oppgaveOppdatering.aktivtAvklaringsbehov }
        }

        require(åpentAvklaringsbehov == null || åpentAvklaringsbehov.status in ÅPNE_STATUSER) {
            "Aktivt avklaringsbehov ${åpentAvklaringsbehov?.avklaringsbehovKode} må være åpent, men er ${åpentAvklaringsbehov?.status}"
        }

        // avslutt oppgaver som ikke lenger er åpne
        avslutteOppgaver(oppgaveMap.filterKeys { it != åpentAvklaringsbehov?.avklaringsbehovKode }.values.toList())

        // opprett eller oppdater oppgave for aktivt avklaringsbehov
        if (åpentAvklaringsbehov != null) {
            val eksisterendeOppgave = oppgaveMap[åpentAvklaringsbehov.avklaringsbehovKode]
            if (eksisterendeOppgave == null) {
                opprettNyOppgaveForAvklaringsbehov(oppgaveOppdatering, åpentAvklaringsbehov)
            } else {
                oppdaterEksistendeOppgave(oppgaveOppdatering, eksisterendeOppgave, åpentAvklaringsbehov)
            }
        }
    }

    private fun oppdaterEksistendeOppgave(
        oppgaveOppdatering: OppgaveOppdatering,
        eksisterendeOppgave: Oppgave,
        avklaringsbehov: AvklaringsbehovHendelse,
    ) {
        // Send oppdatering til statistikk på slutten, så man ikke får 3 forskjellige oppdateringer
        oppdaterOppgave(oppgaveOppdatering, avklaringsbehov, eksisterendeOppgave)
        sendOppgaveStatusOppdatering(
            eksisterendeOppgave.oppgaveId(),
            HendelseType.OPPDATERT,
            flytJobbRepository
        )

        // Hvis oppgaven ble satt på vent av saksbehandler, reserver til saksbehandler som satte på vent
        val sattPåVentAv = oppgaveOppdatering.venteInformasjon?.sattPåVentAv?.takeIf { it != KELVIN }
        if (sattPåVentAv != null && eksisterendeOppgave.påVentTil == null && eksisterendeOppgave.reservertAv == null) {
            log.info("Forsøker å reservere oppgave ${eksisterendeOppgave.oppgaveId()} til saksbehandler som satte den på vent")
            reserverOppgaveService.reserverOppgaveUtenTilgangskontroll(oppgaveOppdatering.referanse, sattPåVentAv)
        }
    }

    private fun oppdaterOppgave(
        oppgaveOppdatering: OppgaveOppdatering,
        avklaringsbehov: AvklaringsbehovHendelse,
        eksisterendeOppgave: Oppgave
    ) {
        val personIdent = oppgaveOppdatering.personIdent
        val skalOverstyresTilLokalkontor = skalOverstyresTilLokalKontor(oppgaveOppdatering, avklaringsbehov)
        val erFørstegangsbehandling = eksisterendeOppgave.behandlingstype == Behandlingstype.FØRSTEGANGSBEHANDLING
        val enhetForOppgave =
            enhetService.utledEnhetForOppgave(
                avklaringsbehov.avklaringsbehovKode,
                personIdent,
                oppgaveOppdatering.relevanteIdenter,
                oppgaveOppdatering.saksnummer,
                skalOverstyresTilLokalkontor,
                erFørstegangsbehandling
            )
        val årsakTilSattPåVent = oppgaveOppdatering.venteInformasjon?.årsakTilSattPåVent
        val harFortroligAdresse = enhetService.skalHaFortroligAdresse(
            oppgaveOppdatering.personIdent,
            oppgaveOppdatering.relevanteIdenter
        )
        val erSkjermet = enhetService.erSkjermet(oppgaveOppdatering.personIdent)

        // bare relevant å lagre ned forrige på kvalitetssikrer-oppgaver
        val forrigeKvalitetssikrer =
            if (avklaringsbehov.avklaringsbehovKode.kode == Definisjon.KVALITETSSIKRING.kode.name) utledForrigeKvalitetssikrer(
                avklaringsbehov
            ) else null

        loggOppdatering(eksisterendeOppgave, oppgaveOppdatering.venteInformasjon?.årsakTilSattPåVent)
        oppgaveRepository.oppdatereOppgave(
            oppgaveId = eksisterendeOppgave.oppgaveId(),
            endretAvIdent = KELVIN,
            personIdent = personIdent,
            enhet = enhetForOppgave.enhet,
            oppfølgingsenhet = enhetForOppgave.oppfølgingsenhet,
            veilederArbeid = hentVeilederArbeidsoppfølging(personIdent),
            veilederSykdom = hentVeilederSykefraværoppfølging(personIdent),
            påVentTil = oppgaveOppdatering.venteInformasjon?.frist,
            påVentÅrsak = årsakTilSattPåVent,
            påVentBegrunnelse = oppgaveOppdatering.venteInformasjon?.begrunnelse,
            vurderingsbehov = oppgaveOppdatering.vurderingsbehov,
            harFortroligAdresse = harFortroligAdresse,
            erSkjermet = erSkjermet,
            harUlesteDokumenter = harUlesteDokumenter(oppgaveOppdatering),
            returInformasjon = utledReturInformasjon(avklaringsbehov, oppgaveOppdatering),
            utløptVentefrist = utledUtløptVentefrist(oppgaveOppdatering, eksisterendeOppgave),
            forrigeKvalitetssikrerIdent = forrigeKvalitetssikrer,
            forrigeKvalitetssikrerNavn = forrigeKvalitetssikrer?.let {
                ansattInfoGateway.hentAnsattNavnHvisFinnes(
                    forrigeKvalitetssikrer
                )
            },
            forespørselSendtTilBehandler = utledForespørselSendtTilBehandler(oppgaveOppdatering)
        )

        if (oppgaveOppdatering.behandlingstype == Behandlingstype.TILBAKEKREVING && oppgaveOppdatering.totaltFeilutbetaltBeløp != null && oppgaveOppdatering.tilbakekrevingsUrl != null) {
            tilbakekrevingRepository.lagre(
                TilbakekrevingVars(
                    eksisterendeOppgave.oppgaveId().id,
                    oppgaveOppdatering.totaltFeilutbetaltBeløp,
                    oppgaveOppdatering.tilbakekrevingsUrl
                )
            )
        }

        // Automatisk reservasjon enten ved retur, override fra behandlingsflyt, eller til saksbehandler som løste forrige behov
        if (harBlittSendtTilbakeFraToTrinn(avklaringsbehov) && eksisterendeOppgave.status == Status.AVSLUTTET) {
            utledReservasjonEtterReturFraTotrinn(avklaringsbehov, eksisterendeOppgave)
        } else {
            if (eksisterendeOppgave.status == Status.AVSLUTTET) {
                utledReservasjonForGjenåpnetOppgave(oppgaveOppdatering, eksisterendeOppgave, avklaringsbehov)
            }
        }

        if (erReturTilBeslutter(avklaringsbehov, eksisterendeOppgave)) {
            val beslutterSomSendteIRetur = finnBeslutterSomSendteIRetur(oppgaveOppdatering)

            if (beslutterSomSendteIRetur != null && beslutterSomSendteIRetur != KELVIN) {
                log.info("Reserverer oppgave ${eksisterendeOppgave.oppgaveId()} til beslutter som sendte i retur: $beslutterSomSendteIRetur")
                reserverOppgaveService.reserverOppgaveUtenTilgangskontroll(
                    eksisterendeOppgave.behandlingRef,
                    beslutterSomSendteIRetur
                )
            } else {
                log.info("Fant ingen beslutter å reservere til for oppgave ${eksisterendeOppgave.oppgaveId()}")
            }
        }
    }

    private fun finnBeslutterSomSendteIRetur(oppgaveOppdatering: OppgaveOppdatering): String? {
        return oppgaveOppdatering.avklaringsbehov
            .flatMap { behov ->
                behov.endringer
                    .filter { it.status == AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER }
                    .map { endring -> Pair(endring.tidsstempel, endring.endretAv) }
            }
            .maxByOrNull { it.first }
            ?.second
    }

    private fun utledForrigeKvalitetssikrer(avklaringsbehov: AvklaringsbehovHendelse): String? {
        val hvemAvsluttetBehovetSist = avklaringsbehov.endringer.filter { it.status == AvklaringsbehovStatus.AVSLUTTET }
            .maxByOrNull { it.tidsstempel }?.endretAv
        if (hvemAvsluttetBehovetSist == KELVIN) {
            return null
        }
        return hvemAvsluttetBehovetSist

    }

    private fun håndterReservasjonFraBehandlingsflyt(
        oppgaveOppdatering: OppgaveOppdatering,
        oppgaveId: OppgaveId,
        avklaringsbehov: AvklaringsbehovHendelse
    ) {
        val reservasjonForAvklaringsbehov =
            oppgaveOppdatering.reserverTilPerAvklaringsbehov[avklaringsbehov.avklaringsbehovKode.kode]
        if (reservasjonForAvklaringsbehov != null) {
            reserverOppgaveService.reserverOppgaveUtenTilgangskontroll(
                oppgaveOppdatering.referanse,
                reservasjonForAvklaringsbehov
            )
            log.info("Oppgave $oppgaveId automatisk reservert $reservasjonForAvklaringsbehov pga reservasjon fra behandlingsflyt.")
        }
    }

    private fun loggOppdatering(eksisterendeOppgave: Oppgave, årsakTilSattPåVent: String?) {
        if (eksisterendeOppgave.erÅpen) {
            log.info("Oppdaterer eksisterende oppgave ${eksisterendeOppgave.oppgaveId()} på avklaringsbehov ${eksisterendeOppgave.avklaringsbehovKode}. Venteinformasjon: $årsakTilSattPåVent")
        } else {
            log.info("Gjenåpner oppgave ${eksisterendeOppgave.oppgaveId()} med tidligere status ${eksisterendeOppgave.status} på avklaringsbehov ${eksisterendeOppgave.avklaringsbehovKode}.")
        }
    }

    private fun utledReturInformasjon(
        avklaringsbehov: AvklaringsbehovHendelse,
        oppgaveOppdatering: OppgaveOppdatering
    ): ReturInfo? {
        return utledReturFraToTrinn(avklaringsbehov) ?: utledReturTilToTrinn(avklaringsbehov, oppgaveOppdatering)
    }

    private fun utledUtløptVentefrist(
        oppgaveOppdatering: OppgaveOppdatering,
        eksisterendeOppgave: Oppgave,
    ): LocalDate? {
        return when {
            oppgaveTattAvVentAutomatiskIDenneOppdateringen(oppgaveOppdatering, eksisterendeOppgave) ->
                // behandling er nettopp tatt av vent, lagre ned nylig utløpt ventefrist
                eksisterendeOppgave.påVentTil

            eksisterendeOppgave.utløptVentefrist != null && oppgaveOppdatering.venteInformasjon?.frist == null ->
                // oppgaven har allerede en utløptVentefrist og er ikke satt på vent på nytt i denne oppdateringen. Viderefører den forrige.
                eksisterendeOppgave.utløptVentefrist

            else -> null
        }
    }

    private fun oppgaveTattAvVentAutomatiskIDenneOppdateringen(
        oppgaveOppdatering: OppgaveOppdatering,
        eksisterendeOppgave: Oppgave
    ): Boolean {
        // Eksisterende oppgave er på vent, ventebehov med frist i dag er sist endret av Kelvin, og behandlingen er ikke lenger på vent
        return eksisterendeOppgave.påVentTil != null && oppgaveOppdatering.tattAvVentAutomatisk && oppgaveOppdatering.venteInformasjon?.frist == null
    }

    private fun utledReturTilToTrinn(
        avklaringsbehov: AvklaringsbehovHendelse,
        oppgaveOppdatering: OppgaveOppdatering,
    ): ReturInfo? {
        // Setter ReturInformasjon når behandling sendes tilbake til totrinn
        return if (erReturTilToTrinn(avklaringsbehov)) {
            log.info("Totrinnsoppgave gjenåpnet, setter retur fra veileder/saksbehandler.")
            val forrigeAvklaringsbehovLøstAvVeileder =
                oppgaveOppdatering.hvemLøsteForrigeAvklaringsbehov()?.first?.kode in AVKLARINGSBEHOV_FOR_VEILEDER.map { it.kode }
            ReturInfo(
                status = if (forrigeAvklaringsbehovLøstAvVeileder) {
                    ReturStatus.RETUR_FRA_VEILEDER
                } else {
                    ReturStatus.RETUR_FRA_SAKSBEHANDLER
                },
                årsaker = emptyList(),
                endretAv = oppgaveOppdatering.hvemLøsteForrigeAvklaringsbehov()?.second ?: "Ukjent",
                begrunnelse = if (forrigeAvklaringsbehovLøstAvVeileder) {
                    "Retur fra veileder"
                } else {
                    "Retur fra saksbehandler"
                }
            )
        } else {
            null
        }
    }

    private fun opprettNyOppgaveForAvklaringsbehov(
        oppgaveOppdatering: OppgaveOppdatering,
        åpentAvklaringsbehov: AvklaringsbehovHendelse
    ) {
        opprettOppgave(oppgaveOppdatering, åpentAvklaringsbehov)
    }

    private fun harBlittSendtTilbakeFraToTrinn(avklaringsbehov: AvklaringsbehovHendelse): Boolean =
        avklaringsbehov.status in setOf(
            AvklaringsbehovStatus.SENDT_TILBAKE_FRA_KVALITETSSIKRER,
            AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER
        )

    private fun erReturTilBeslutter(
        avklaringsbehov: AvklaringsbehovHendelse,
        eksisterendeOppgave: Oppgave,
    ): Boolean =
        eksisterendeOppgave.status == Status.AVSLUTTET && avklaringsbehov.avklaringsbehovKode.kode in setOf(
            Definisjon.FATTE_VEDTAK.kode.name,
        ) && avklaringsbehov.endringer.any { it.status == AvklaringsbehovStatus.AVSLUTTET }

    private fun erReturTilToTrinn(avklaringsbehov: AvklaringsbehovHendelse): Boolean {
        return (avklaringsbehov.avklaringsbehovKode.kode in setOf(
            Definisjon.KVALITETSSIKRING.kode.name,
            Definisjon.FATTE_VEDTAK.kode.name,
        ) && avklaringsbehov.endringer.any { it.status == AvklaringsbehovStatus.AVSLUTTET })
    }

    private fun utledReservasjonEtterReturFraTotrinn(
        avklaringsbehov: AvklaringsbehovHendelse,
        eksisterendeOppgave: Oppgave
    ) {
        val sistEndretAv = avklaringsbehov.sistEndretAv(AvklaringsbehovStatus.AVSLUTTET)
        if (sistEndretAv != KELVIN) {
            val oppdatertOppgave =
                oppgaveRepository.hentOppgave(requireNotNull(eksisterendeOppgave.id) { "Eksisterende oppgave-id kan ikke være null" })

            log.info("Reserverer oppgave ${oppdatertOppgave.oppgaveId()} med status ${avklaringsbehov.status}")
            reserverOppgaveService.reserverOppgaveUtenTilgangskontroll(eksisterendeOppgave.behandlingRef, sistEndretAv)
            // sender ikke RESERVERT-hendelse til statistikk fordi reserverOppgaveUtenTilgangskontroll allerede gjør det
        } else {
            log.info("Reserverer ikke oppgave ${eksisterendeOppgave.oppgaveId()} med status ${avklaringsbehov.status} fordi $KELVIN utførte siste endring")
        }
    }

    private fun utledReservasjonForGjenåpnetOppgave(
        oppgaveOppdatering: OppgaveOppdatering,
        eksisterendeOppgave: Oppgave,
        avklaringsbehov: AvklaringsbehovHendelse,
    ) {
        // oppgave kan gjenåpnes uten å være sendt i retur fra totrinn - følger da samme regler for tildeling som første gang gjennom flyt
        prøvÅReservereTilDenSomLøsteForrigeAvklaringsbehov(
            oppgaveOppdatering,
            eksisterendeOppgave.oppgaveId(),
            avklaringsbehov,
            gjenåpnerOppgave = true
        )

        håndterReservasjonFraBehandlingsflyt(
            oppgaveOppdatering,
            eksisterendeOppgave.oppgaveId(),
            avklaringsbehov
        )

    }

    private fun utledReturFraToTrinn(avklaringsbehov: AvklaringsbehovHendelse): ReturInfo? {
        val status = when (avklaringsbehov.status) {
            AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER -> ReturStatus.RETUR_FRA_BESLUTTER
            AvklaringsbehovStatus.SENDT_TILBAKE_FRA_KVALITETSSIKRER -> ReturStatus.RETUR_FRA_KVALITETSSIKRER
            else -> null
        }
        if (status == null) return null

        val sisteEndring = avklaringsbehov.sisteEndring()

        return ReturInfo(
            status = status,
            årsaker = sisteEndring.årsakTilRetur.map { ÅrsakTilReturKode.valueOf(it.name) },
            begrunnelse = requireNotNull(sisteEndring.begrunnelse) { "Det skal alltid finnes begrunnelse for retur." },
            endretAv = sisteEndring.endretAv,
        )
    }

    private fun skalOverstyresTilLokalKontor(
        oppgaveOppdatering: OppgaveOppdatering,
        avklaringsbehovHendelse: AvklaringsbehovHendelse
    ): Boolean {
        // Hvis avklaringsbehov kan løses av begge roller, skal oppgaven gå til lokalkontor dersom forrige oppgave på behandling var på lokalkontor
        // P.t. gjelder dette trekk søknad og trekk klage
        val avklaringsbehovForBeggeRoller = AVKLARINGSBEHOV_FOR_VEILEDER_OG_SAKSBEHANDLER.map { it.kode }
        if (avklaringsbehovHendelse.avklaringsbehovKode.kode !in avklaringsbehovForBeggeRoller) {
            return false
        }
        val varForrigeOppgaveHosNavKontor = oppgaveOppdatering.avklaringsbehov
            .filter { avklaringsbehov -> avklaringsbehov.avklaringsbehovKode.kode !in avklaringsbehovForBeggeRoller }
            .maxByOrNull { it.sistEndret() }?.avklaringsbehovKode?.kode in AVKLARINGSBEHOV_FOR_VEILEDER.map { it.kode }
        return varForrigeOppgaveHosNavKontor
    }

    private fun opprettOppgave(
        oppgaveOppdatering: OppgaveOppdatering,
        avklaringsbehovHendelse: AvklaringsbehovHendelse,
    ) {
        val personIdent = oppgaveOppdatering.personIdent
        val skalOverstyresTilLokalkontor = skalOverstyresTilLokalKontor(oppgaveOppdatering, avklaringsbehovHendelse)
        val erFørstegangsbehandling = oppgaveOppdatering.behandlingstype == Behandlingstype.FØRSTEGANGSBEHANDLING
        val enhetForOppgave = enhetService.utledEnhetForOppgave(
            avklaringsbehovHendelse.avklaringsbehovKode,
            personIdent,
            oppgaveOppdatering.relevanteIdenter,
            oppgaveOppdatering.saksnummer,
            skalOverstyresTilLokalkontor,
            erFørstegangsbehandling
        )
        val harFortroligAdresse =
            enhetService.skalHaFortroligAdresse(personIdent, oppgaveOppdatering.relevanteIdenter)
        val erSkjermet = enhetService.erSkjermet(oppgaveOppdatering.personIdent)

        val nyOppgave = oppgaveOppdatering.opprettNyOppgave(
            personIdent = personIdent,
            avklaringsbehovKode = avklaringsbehovHendelse.avklaringsbehovKode,
            behandlingstype = oppgaveOppdatering.behandlingstype,
            ident = KELVIN,
            enhet = enhetForOppgave.enhet,
            oppfølgingsenhet = enhetForOppgave.oppfølgingsenhet,
            veilederArbeid = hentVeilederArbeidsoppfølging(personIdent),
            veilederSykdom = hentVeilederSykefraværoppfølging(personIdent),
            påVentTil = oppgaveOppdatering.venteInformasjon?.frist,
            påVentÅrsak = oppgaveOppdatering.venteInformasjon?.årsakTilSattPåVent,
            venteBegrunnelse = oppgaveOppdatering.venteInformasjon?.begrunnelse,
            vurderingsbehov = oppgaveOppdatering.vurderingsbehov,
            årsakTilOpprettelse = oppgaveOppdatering.årsakTilOpprettelse,
            harFortroligAdresse = harFortroligAdresse,
            erSkjermet = erSkjermet,
            harUlesteDokumenter = harUlesteDokumenter(oppgaveOppdatering),
            returInformasjon = utledReturFraToTrinn(avklaringsbehovHendelse),
            saksnummer = oppgaveOppdatering.saksnummer ?: utledSaksnummerFraIdent(oppgaveOppdatering.personIdent),
            forespørselSendtTilBehandler = utledForespørselSendtTilBehandler(oppgaveOppdatering),
        )
        val oppgaveId = oppgaveRepository.opprettOppgave(nyOppgave)
        if (oppgaveOppdatering.behandlingstype == Behandlingstype.TILBAKEKREVING && oppgaveOppdatering.totaltFeilutbetaltBeløp != null && oppgaveOppdatering.tilbakekrevingsUrl != null) {
            tilbakekrevingRepository.lagre(
                TilbakekrevingVars(
                    oppgaveId.id, oppgaveOppdatering.totaltFeilutbetaltBeløp, oppgaveOppdatering.tilbakekrevingsUrl
                )
            )
        }
        log.info("Ny oppgave(id=${oppgaveId.id}) ble opprettet med status ${avklaringsbehovHendelse.status} for avklaringsbehov ${avklaringsbehovHendelse.avklaringsbehovKode}.")
        sendOppgaveStatusOppdatering(oppgaveId, HendelseType.OPPRETTET, flytJobbRepository)
        prøvÅReservereTilDenSomLøsteForrigeAvklaringsbehov(oppgaveOppdatering, oppgaveId, avklaringsbehovHendelse)
        håndterReservasjonFraBehandlingsflyt(oppgaveOppdatering, oppgaveId, avklaringsbehovHendelse)
    }

    private fun utledForespørselSendtTilBehandler(oppgaveOppdatering: OppgaveOppdatering): ForespørselSendtTilBehandler? {
        if (!oppgaveOppdatering.skalViseForespørselSendt) {
            return null
        }


        // klarer ikke å skille på om vi ikke får data fra dokumentinnhenting fordi det ikke er backfilled, eller fordi det er snakk om en L8. Inntil videre antar vi det er fordi det ikke er backfilled.
        if (unleashService.isEnabled(FeatureToggles.PaaminnelseInfoFraDokumentinnhenting)) {
            val påminnelseInfoFraDokumentinnhenting = hentForespørselTilBehandlerInfo(oppgaveOppdatering.referanse)
            // hvis vi har data fra dokumentinnhenting, bruk den
            if (påminnelseInfoFraDokumentinnhenting != null) {
                return ForespørselSendtTilBehandler(
                    påminnelseDato = påminnelseInfoFraDokumentinnhenting.påminnelseDato,
                    påminnelseStatus = påminnelseInfoFraDokumentinnhenting.status
                )
            }
        }

        // hvis vi ikke har data fra dokumentinnhenting, utled selv
        val forrigeForespørselSendtTilBehandler = oppgaveRepository.hentOppgaver(oppgaveOppdatering.referanse)
            .sortedBy { it.endretTidspunkt }
            .mapNotNull { it.forespørselSendtTilBehandler }.lastOrNull()


        // hvis påminnelseDatoene er forskjellige (eller den gamle er null og den nye ikke er det) så antar vi endring og lagrer den nye.
        return if (forrigeForespørselSendtTilBehandler?.påminnelseDato == oppgaveOppdatering.utledetPåminnelseDato) {
            forrigeForespørselSendtTilBehandler
        } else {
            ForespørselSendtTilBehandler(
                påminnelseDato = oppgaveOppdatering.utledetPåminnelseDato,
                påminnelseStatus = oppgaveOppdatering.utledetPåminnelseDato?.let { if (it <= LocalDate.now()) PåminnelseStatus.SENDT else PåminnelseStatus.PLANLAGT }
            )
        }
    }

    private fun hentVeilederSykefraværoppfølging(personIdent: String): String? =
        sykefravarsoppfolgingKlient.hentVeileder(personIdent)

    private fun hentVeilederArbeidsoppfølging(personIdent: String): String? =
        veilarbarboppfolgingKlient.hentVeileder(personIdent)

    private fun hentForespørselTilBehandlerInfo(behandlingsreferanse: UUID): PåminnelseInfo? {
        return dokumentinnhentingGateway.hentPåminnelserForBehandling(behandlingsreferanse)
            .maxByOrNull { it.opprettetTidspunkt }
    }

    private fun harUlesteDokumenter(oppgaveOppdatering: OppgaveOppdatering): Boolean {
        mottattDokumentRepository.lagreDokumenter(oppgaveOppdatering.mottattDokumenter)
        val ulesteDokumenter = mottattDokumentRepository.hentUlesteDokumenter(oppgaveOppdatering.referanse)
        return ulesteDokumenter.isNotEmpty()
    }

    private fun sammeSaksbehandlerType(
        avklaringsbehovKode1: AvklaringsbehovKode,
        avklaringsbehovKode2: AvklaringsbehovKode
    ): Boolean {
        return when (avklaringsbehovKode1) {
            in AVKLARINGSBEHOV_FOR_SAKSBEHANDLER if avklaringsbehovKode2 in AVKLARINGSBEHOV_FOR_SAKSBEHANDLER -> true
            in AVKLARINGSBEHOV_FOR_VEILEDER if avklaringsbehovKode2 in AVKLARINGSBEHOV_FOR_VEILEDER -> true
            in AVKLARINGSBEHOV_FOR_BESLUTTER if avklaringsbehovKode2 in AVKLARINGSBEHOV_FOR_BESLUTTER -> true
            in AVKLARINGSBEHOV_FOR_SAKSBEHANDLER_POSTMOTTAK if avklaringsbehovKode2 in AVKLARINGSBEHOV_FOR_SAKSBEHANDLER_POSTMOTTAK -> true
            in AVKLARINGSBEHOV_FOR_VEILEDER_POSTMOTTAK if avklaringsbehovKode2 in AVKLARINGSBEHOV_FOR_VEILEDER_POSTMOTTAK -> true
            else -> false
        }
    }

    private fun utledSaksnummerFraIdent(ident: String): String? {
        // gitt at postmottak ikke sender saksnummer, utled fra behandlingsflyt-oppgaver om de finnes
        val oppgaverPåBruker = oppgaveRepository.hentOppgaverForIdent(ident)
        return oppgaverPåBruker.map { it.saksnummer }.firstOrNull()
    }

    private fun avslutteOppgaver(oppgaver: List<Oppgave>) {
        oppgaver
            .filter { it.status != Status.AVSLUTTET }
            .forEach {
                val ident = if (it.behandlingstype == Behandlingstype.TILBAKEKREVING) TILBAKEKREVING else KELVIN
                oppgaveRepository.avsluttOppgave(it.oppgaveId(), ident)
                log.info("Avsluttet oppgave med ID ${it.oppgaveId()}. Avklaringsbehov: ${it.avklaringsbehovKode}")
                sendOppgaveStatusOppdatering(it.oppgaveId(), HendelseType.LUKKET, flytJobbRepository)
            }
    }

    private fun OppgaveOppdatering.hvemLøsteForrigeAvklaringsbehov(): Pair<AvklaringsbehovKode, String>? {
        val sisteAvsluttetAvklaringsbehov = avklaringsbehov
            .filter { it.status == AvklaringsbehovStatus.AVSLUTTET }
            .maxByOrNull { it.sistEndret() }

        if (sisteAvsluttetAvklaringsbehov == null) {
            val beskrivelse = avklaringsbehov.joinToString { beh ->
                val siste = beh.endringer.maxByOrNull { it.tidsstempel }
                "${beh.avklaringsbehovKode.kode}:${beh.status} (sistEndret=${siste?.tidsstempel}, av=${siste?.endretAv})"
            }
            log.info("Fant ingen avsluttede avklaringsbehov. Behovene: [$beskrivelse].")
            return null
        }

        if (sisteAvsluttetAvklaringsbehov.sistEndretAv() == KELVIN || sisteAvsluttetAvklaringsbehov.sistEndretAv() == TILBAKEKREVING) {
            log.info("Siste avsluttede avklaringsbehov ble løst av systembruker ${sisteAvsluttetAvklaringsbehov.sistEndretAv()}, oppgave vil ikke bli reservert.")
        }

        return Pair(sisteAvsluttetAvklaringsbehov.avklaringsbehovKode, sisteAvsluttetAvklaringsbehov.sistEndretAv())
    }

    private fun AvklaringsbehovHendelse.sisteEndring(status: AvklaringsbehovStatus = this.status): Endring {
        return try {
            endringer
                .sortedBy { it.tidsstempel }
                .last { it.status == status }
        } catch (e: NoSuchElementException) {
            throw IllegalStateException(
                "Ingen endringer med status $status. Endringer: ${this.endringer}. Avklaringsbehovkode: ${this.avklaringsbehovKode}",
                e
            )
        }
    }

    private fun AvklaringsbehovHendelse.sistEndretAv(status: AvklaringsbehovStatus = this.status) =
        sisteEndring(status).endretAv

    private fun AvklaringsbehovHendelse.sistEndret() = sisteEndring().tidsstempel

    private fun OppgaveOppdatering.opprettNyOppgave(
        personIdent: String,
        avklaringsbehovKode: AvklaringsbehovKode,
        behandlingstype: Behandlingstype,
        ident: String,
        enhet: String,
        oppfølgingsenhet: String?,
        veilederArbeid: String?,
        veilederSykdom: String?,
        påVentTil: LocalDate?,
        påVentÅrsak: String?,
        venteBegrunnelse: String?,
        vurderingsbehov: List<String>,
        årsakTilOpprettelse: String?,
        harFortroligAdresse: Boolean,
        erSkjermet: Boolean,
        harUlesteDokumenter: Boolean,
        returInformasjon: ReturInfo?,
        forespørselSendtTilBehandler: ForespørselSendtTilBehandler?,
        saksnummer: String? = null,
    ): OpprettOppgave {
        return OpprettOppgave(
            personIdent = personIdent,
            saksnummer = saksnummer,
            behandlingRef = this.referanse,
            journalpostId = this.journalpostId,
            enhet = enhet,
            oppfølgingsenhet = oppfølgingsenhet,
            veilederArbeid = veilederArbeid,
            veilederSykdom = veilederSykdom,
            behandlingOpprettet = this.opprettetTidspunkt,
            avklaringsbehovKode = avklaringsbehovKode.kode,
            behandlingstype = behandlingstype,
            opprettetAv = ident,
            opprettetTidspunkt = LocalDateTime.now(),
            påVentTil = påVentTil,
            påVentÅrsak = påVentÅrsak,
            venteBegrunnelse = venteBegrunnelse,
            vurderingsbehov = vurderingsbehov,
            årsakTilOpprettelse = årsakTilOpprettelse,
            harFortroligAdresse = harFortroligAdresse,
            erSkjermet = erSkjermet,
            returInformasjon = returInformasjon,
            harUlesteDokumenter = harUlesteDokumenter,
            forespørselSendtTilBehandler = forespørselSendtTilBehandler,
        )
    }

    private fun validerOppgaveTilstandEtterOppdatering(behandlingsreferanse: UUID) {
        val åpneOppgaver = oppgaveRepository.hentOppgaver(behandlingsreferanse).filter { it.status == Status.OPPRETTET }
        if (åpneOppgaver.size > 1) {
            throw IllegalStateException("Det finnes flere åpne oppgaver for behandlingsreferanse $behandlingsreferanse: ${åpneOppgaver.map { it.oppgaveId() }}")
        }
    }

    private fun prøvÅReservereTilDenSomLøsteForrigeAvklaringsbehov(
        oppgaveOppdatering: OppgaveOppdatering,
        eksisterendeOppgaveId: OppgaveId,
        avklaringsbehovHendelse: AvklaringsbehovHendelse,
        gjenåpnerOppgave: Boolean = false
    ) {
        val hvemLøsteForrigeAvklaringsbehov = oppgaveOppdatering.hvemLøsteForrigeAvklaringsbehov()
            ?: return

        val (forrigeAvklaringsbehovKode, hvemLøsteForrigeIdent) = hvemLøsteForrigeAvklaringsbehov
        if (hvemLøsteForrigeIdent == KELVIN) {
            log.info("Ingen automatisk tilordning av oppgave(id=${eksisterendeOppgaveId.id}): KELVIN løste forrige avklaringsbehov")
        } else if (sammeSaksbehandlerType(forrigeAvklaringsbehovKode, avklaringsbehovHendelse.avklaringsbehovKode)) {
            log.info("Prøver å tilordne oppgave(id=${eksisterendeOppgaveId.id}) automatisk til: $hvemLøsteForrigeIdent. Gjenåpnet: $gjenåpnerOppgave")
            reserverOppgaveService.reserverOppgaveUtenTilgangskontroll(
                oppgaveOppdatering.referanse,
                hvemLøsteForrigeIdent
            )
        } else {
            log.info("Ingen automatisk tilordning av oppgave(id=${eksisterendeOppgaveId.id}): Forskjellig saksbehandler-type mellom $forrigeAvklaringsbehovKode og ${avklaringsbehovHendelse.avklaringsbehovKode}")
        }
    }

    private fun sendOppgaveStatusOppdatert(behandlingsreferanse: UUID) {
        val åpenOppgave = oppgaveRepository
            .hentOppgaver(behandlingsreferanse)
            .firstOrNull { it.status == Status.OPPRETTET }
        if (åpenOppgave?.id != null) {
            sendOppgaveStatusOppdatering(
                oppgaveId = OppgaveId(åpenOppgave.id, åpenOppgave.versjon),
                hendelseType = HendelseType.OPPDATERT,
                repository = flytJobbRepository
            )
        }
    }
}
