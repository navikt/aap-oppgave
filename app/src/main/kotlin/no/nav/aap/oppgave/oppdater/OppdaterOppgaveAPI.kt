package no.nav.aap.oppgave.oppdater

import com.papsign.ktor.openapigen.route.path.normal.NormalOpenAPIRoute
import com.papsign.ktor.openapigen.route.response.respondWithStatus
import com.papsign.ktor.openapigen.route.route
import io.ktor.http.*
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.BehandlingFlytStoppetHendelse
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.TilbakekrevingsbehandlingOppdatertHendelse
import no.nav.aap.komponenter.dbconnect.transaction
import no.nav.aap.oppgave.OppgaveRepository
import no.nav.aap.oppgave.OppdaterPåminnelseRequest
import no.nav.aap.oppgave.enhet.EnhetService
import no.nav.aap.oppgave.klienter.nom.ansattinfo.AnsattInfoGateway
import no.nav.aap.oppgave.markering.MarkeringRepository
import no.nav.aap.oppgave.mdc.LoggingKontekst
import no.nav.aap.oppgave.metrikker.httpCallCounter
import no.nav.aap.oppgave.mottattdokument.MottattDokumentRepository
import no.nav.aap.oppgave.oppdater.hendelse.tilOppgaveOppdatering
import no.nav.aap.oppgave.prosessering.bufretStatistikk
import no.nav.aap.oppgave.tilbakekreving.TilbakekrevingRepository
import no.nav.aap.oppgave.unntaksvurdering.Vurdering1112OppdatertHendelse
import no.nav.aap.postmottak.kontrakt.hendelse.DokumentflytStoppetHendelse
import no.nav.aap.tilgang.AuthorizationBodyPathConfig
import no.nav.aap.tilgang.Operasjon
import no.nav.aap.tilgang.authorizedPost
import org.slf4j.LoggerFactory
import no.nav.aap.oppgave.uføreVedtak.UføreVedtakRepository
import no.nav.aap.oppgave.beslutter.IkkeBeslutterRepository
import no.nav.aap.oppgave.gjenståendesykedager.GjenståendeSykedagerRepository
import no.nav.aap.oppgave.nysaketteropphor.NySakEtterOpphørArenaRepository
import no.nav.aap.tilgang.Beslutter
import no.nav.aap.tilgang.Kvalitetssikrer
import no.nav.aap.tilgang.RollerConfig
import no.nav.aap.tilgang.SaksbehandlerNasjonal
import no.nav.aap.tilgang.SaksbehandlerOppfolging
import javax.sql.DataSource

fun NormalOpenAPIRoute.oppdaterBehandlingOppgaverApi(
    dataSource: DataSource,
    enhetService: EnhetService,
    prometheus: PrometheusMeterRegistry,
    ansattInfoGateway: AnsattInfoGateway,
) = route("/oppdater-oppgaver").authorizedPost<Unit, Unit, BehandlingFlytStoppetHendelse>(
    routeConfig = AuthorizationBodyPathConfig(
        operasjon = Operasjon.SAKSBEHANDLE,
        applicationsOnly = true,
        applicationRole = "oppdater-behandlingsflyt-oppgaver",
    )
) { _, request ->
    prometheus.httpCallCounter("/oppdater-oppgaver").increment()
    LoggingKontekst(
        saksnummer = request.saksnummer.toString(),
        referanse = request.referanse.referanse.toString(),
    ).use {
        dataSource.transaction { connection ->
            bufretStatistikk(connection) { flytJobbRepository ->
                OppdaterOppgaveService(
                    enhetService = enhetService,
                    oppgaveRepository = OppgaveRepository(connection),
                    flytJobbRepository = flytJobbRepository,
                    mottattDokumentRepository = MottattDokumentRepository(connection),
                    tilbakekrevingRepository = TilbakekrevingRepository(connection),
                    ansattInfoGateway = ansattInfoGateway,
                    markeringService = MarkeringService(
                        MarkeringRepository(connection),
                    ),
                    uføreVedtakRepository = UføreVedtakRepository(connection),
                    gjenståendeSykedagerRepository = GjenståendeSykedagerRepository(connection),
                    ikkeBeslutterRepository = IkkeBeslutterRepository(connection),
                    nySakEtterOpphørArenaRepository = NySakEtterOpphørArenaRepository(connection),
                ).håndterNyOppgaveOppdatering(
                    request.tilOppgaveOppdatering()
                )
            }
        }
    }
    respondWithStatus(HttpStatusCode.OK)
}

fun NormalOpenAPIRoute.oppdaterPostmottakOppgaverApi(
    dataSource: DataSource,
    enhetService: EnhetService,
    prometheus: PrometheusMeterRegistry,
    ansattInfoGateway: AnsattInfoGateway,
) = route("/oppdater-postmottak-oppgaver").authorizedPost<Unit, Unit, DokumentflytStoppetHendelse>(
    routeConfig = AuthorizationBodyPathConfig(
        operasjon = Operasjon.SAKSBEHANDLE,
        applicationsOnly = true,
        applicationRole = "oppdater-postmottak-oppgaver"
    )
) { _, request ->
    prometheus.httpCallCounter("/oppdater-postmottak-oppgaver").increment()
    LoggingKontekst(journalpostId = request.journalpostId.toString()).use {
        dataSource.transaction { connection ->
            bufretStatistikk(connection) { flytJobbRepository ->
                OppdaterOppgaveService(
                    enhetService = enhetService,
                    oppgaveRepository = OppgaveRepository(connection),
                    flytJobbRepository = flytJobbRepository,
                    mottattDokumentRepository = MottattDokumentRepository(connection),
                    tilbakekrevingRepository = TilbakekrevingRepository(connection),
                    ansattInfoGateway = ansattInfoGateway,
                    markeringService = MarkeringService(
                        MarkeringRepository(connection),
                    ),
                    uføreVedtakRepository = UføreVedtakRepository(connection),
                    gjenståendeSykedagerRepository = GjenståendeSykedagerRepository(connection),
                    ikkeBeslutterRepository = IkkeBeslutterRepository(connection),
                    nySakEtterOpphørArenaRepository = NySakEtterOpphørArenaRepository(connection),
                ).håndterNyOppgaveOppdatering(request.tilOppgaveOppdatering())
            }
        }
    }
    respondWithStatus(HttpStatusCode.OK)
}

fun NormalOpenAPIRoute.oppdaterTilbakekrevingOppgaverApi(
    dataSource: DataSource,
    enhetService: EnhetService,
    prometheus: PrometheusMeterRegistry,
    ansattInfoGateway: AnsattInfoGateway,
) = route("/oppdater-tilbakekreving-oppgaver").authorizedPost<Unit, Unit, TilbakekrevingsbehandlingOppdatertHendelse>(
    routeConfig = AuthorizationBodyPathConfig(
        operasjon = Operasjon.SAKSBEHANDLE,
        applicationsOnly = true,
        applicationRole = "oppdater-behandlingsflyt-oppgaver"
    )
) { _, request ->
    prometheus.httpCallCounter("/oppdater-tilbakekreving-oppgaver").increment()
    LoggerFactory.getLogger("tilbakekreving")
        .info("Mottatt melding om oppdatering av oppgave med tilbakekrevingsbehandling, saksnummer: ${request.saksnummer}")
    LoggingKontekst(
        saksnummer = request.saksnummer.toString(),
        referanse = request.behandlingref.referanse.toString(),
    ).use {
        dataSource.transaction { connection ->
            bufretStatistikk(connection) { flytJobbRepository ->
                OppdaterOppgaveService(
                    enhetService = enhetService,
                    oppgaveRepository = OppgaveRepository(connection),
                    flytJobbRepository = flytJobbRepository,
                    mottattDokumentRepository = MottattDokumentRepository(connection),
                    tilbakekrevingRepository = TilbakekrevingRepository(connection),
                    ansattInfoGateway = ansattInfoGateway,
                    markeringService = MarkeringService(
                        MarkeringRepository(connection),
                    ),
                    uføreVedtakRepository = UføreVedtakRepository(connection),
                    gjenståendeSykedagerRepository = GjenståendeSykedagerRepository(connection),
                    ikkeBeslutterRepository = IkkeBeslutterRepository(connection),
                    nySakEtterOpphørArenaRepository = NySakEtterOpphørArenaRepository(connection),
                ).håndterNyOppgaveOppdatering(request.tilOppgaveOppdatering())
            }
        }
    }
    respondWithStatus(HttpStatusCode.OK)
}

fun NormalOpenAPIRoute.oppdaterVurdering1112OppgaverApi(
    dataSource: DataSource,
    enhetService: EnhetService,
    prometheus: PrometheusMeterRegistry,
    ansattInfoGateway: AnsattInfoGateway,
) = route("/oppdater-arena-1112-oppgaver").authorizedPost<Unit, Unit, Vurdering1112OppdatertHendelse>(
    routeConfig = AuthorizationBodyPathConfig(
        operasjon = Operasjon.SAKSBEHANDLE,
        applicationsOnly = true,
        applicationRole = "oppdater-arena-1112-oppgaver"
    )
) { _, request ->
    prometheus.httpCallCounter("/oppdater-arena-1112-oppgaver").increment()
    LoggingKontekst(
        saksnummer = request.arenasaksnummer,
        referanse = request.referanse.toString(),
    ).use {
        dataSource.transaction { connection ->
            bufretStatistikk(connection) { flytJobbRepository ->
                OppdaterOppgaveService(
                    enhetService = enhetService,
                    oppgaveRepository = OppgaveRepository(connection),
                    flytJobbRepository = flytJobbRepository,
                    mottattDokumentRepository = MottattDokumentRepository(connection),
                    tilbakekrevingRepository = TilbakekrevingRepository(connection),
                    ansattInfoGateway = ansattInfoGateway,
                    markeringService = MarkeringService(
                        MarkeringRepository(connection),
                    ),
                    uføreVedtakRepository = UføreVedtakRepository(connection),
                    gjenståendeSykedagerRepository = GjenståendeSykedagerRepository(connection),
                    ikkeBeslutterRepository = IkkeBeslutterRepository(connection),
                    nySakEtterOpphørArenaRepository = NySakEtterOpphørArenaRepository(connection),
                ).håndterNyOppgaveOppdatering(request.tilOppgaveOppdatering())
            }
        }
    }
    respondWithStatus(HttpStatusCode.OK)
}

fun NormalOpenAPIRoute.oppdaterPåminnelseApi(
    dataSource: DataSource,
    prometheus: PrometheusMeterRegistry,
) = route("/oppdater-paaminnelse").authorizedPost<Unit, Unit, OppdaterPåminnelseRequest>(
    RollerConfig(listOf(SaksbehandlerNasjonal, SaksbehandlerOppfolging, Beslutter, Kvalitetssikrer))
    ) { _, request ->
        prometheus.httpCallCounter("/oppdater-paaminnelse").increment()
        LoggingKontekst(saksnummer = request.referanse.toString()).use {
            dataSource.transaction { connection ->
                OppgaveRepository(connection).oppdaterPåminnelse(
                    referanse = request.referanse,
                    påminnelseDato = request.påminnelseDato,
                    påminnelseAvbrutt = request.påminnelseAvbrutt,
                )
            }
        }
        respondWithStatus(HttpStatusCode.OK)
}
