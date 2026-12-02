package no.nav.aap.oppgave.hent

import com.papsign.ktor.openapigen.route.path.normal.NormalOpenAPIRoute
import com.papsign.ktor.openapigen.route.response.respond
import com.papsign.ktor.openapigen.route.route
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import javax.sql.DataSource
import no.nav.aap.behandlingsflyt.kontrakt.behandling.BehandlingReferanse
import no.nav.aap.komponenter.dbconnect.transaction
import no.nav.aap.oppgave.OppgaveRepository
import no.nav.aap.oppgave.enhet.EnhetService
import no.nav.aap.oppgave.enhet.OppgaveEnhetResponse
import no.nav.aap.oppgave.markering.MarkeringRepository
import no.nav.aap.oppgave.mottattdokument.MottattDokumentRepository
import no.nav.aap.oppgave.metrikker.httpCallCounter
import no.nav.aap.oppgave.oppgaveliste.OppgavelisteService
import no.nav.aap.tilgang.AuthorizationParamPathConfig
import no.nav.aap.tilgang.authorizedGet
import no.nav.aap.oppgave.uføreVedtak.UføreVedtakRepository
import no.nav.aap.oppgave.beslutter.IkkeBeslutterRepository
import no.nav.aap.oppgave.gjenståendesykedager.GjenståendeSykedagerRepository
import no.nav.aap.oppgave.nysaketteropphor.NySakEtterOpphørArenaRepository

fun NormalOpenAPIRoute.hentOppgaveEnhetApi(
    dataSource: DataSource,
    enhetService: EnhetService,
    prometheus: PrometheusMeterRegistry
) = route("/{referanse}/hent-oppgave-enhet").authorizedGet<BehandlingReferanse, OppgaveEnhetResponse>(
    AuthorizationParamPathConfig(
        applicationRole = "hent-oppgave-enhet",
        applicationsOnly = true
    )
) { behandlingReferanse ->
    prometheus.httpCallCounter("/hent-oppgave-enhet").increment()
    val oppgaver = dataSource.transaction(readOnly = true) { connection ->
        OppgavelisteService(
            OppgaveRepository(connection),
            MarkeringRepository(connection),
            UføreVedtakRepository(connection),
            GjenståendeSykedagerRepository(connection),
            NySakEtterOpphørArenaRepository(connection),
            IkkeBeslutterRepository(connection),
            MottattDokumentRepository(connection),
            enhetService,
        ).hentOppgaveEnhetListe(behandlingReferanse)
    }

    respond(OppgaveEnhetResponse(oppgaver))
}
