package no.nav.aap.oppgave

import com.papsign.ktor.openapigen.route.path.normal.NormalOpenAPIRoute
import com.papsign.ktor.openapigen.route.response.respond
import com.papsign.ktor.openapigen.route.route
import no.nav.aap.komponenter.dbconnect.transaction
import no.nav.aap.oppgave.klienter.nom.ansattinfo.AnsattInfoGateway
import no.nav.aap.oppgave.plukk.AvreserverOppgaveDto
import no.nav.aap.oppgave.plukk.ReserverOppgaveService
import no.nav.aap.oppgave.server.authenticate.ident
import no.nav.aap.oppgave.verdityper.Status
import no.nav.aap.tilgang.Beslutter
import no.nav.aap.tilgang.Kvalitetssikrer
import no.nav.aap.tilgang.RollerConfig
import no.nav.aap.tilgang.SaksbehandlerNasjonal
import no.nav.aap.tilgang.SaksbehandlerOppfolging
import no.nav.aap.tilgang.authorizedPost
import javax.sql.DataSource

fun NormalOpenAPIRoute.avreserverOppgave(
    dataSource: DataSource,
    ansattInfoGateway: AnsattInfoGateway,
) {
    route("/avreserver-oppgaver").authorizedPost<Unit, List<OppgaveId>, AvreserverOppgaveDto>(
        routeConfig = RollerConfig(listOf(SaksbehandlerNasjonal, SaksbehandlerOppfolging, Beslutter, Kvalitetssikrer))
    ) { _, dto ->
        val oppgaver = dataSource.transaction { connection ->
            val oppgaverSomSkalAvreserveres = dto.oppgaver.map { oppgaveId ->
                OppgaveRepository(connection)
                    .hentOppgave(oppgaveId)
            }
                .filter { it.reservertAv != null && it.status != Status.AVSLUTTET }
                .map { it.oppgaveId() }
            val reserverOppgaveService = ReserverOppgaveService(connection, ansattInfoGateway)
            val ident = ident()
            oppgaverSomSkalAvreserveres.forEach {
                reserverOppgaveService.avreserverOppgave(it, ident)
            }
            oppgaverSomSkalAvreserveres
        }
        respond(oppgaver)
    }
}
