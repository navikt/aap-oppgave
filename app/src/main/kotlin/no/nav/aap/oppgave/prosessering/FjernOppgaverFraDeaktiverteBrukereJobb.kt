package no.nav.aap.oppgave.prosessering

import no.nav.aap.komponenter.dbconnect.DBConnection
import no.nav.aap.motor.FlytJobbRepository
import no.nav.aap.motor.FlytJobbRepositoryImpl
import no.nav.aap.motor.Jobb
import no.nav.aap.motor.JobbInput
import no.nav.aap.motor.JobbUtfører
import no.nav.aap.motor.cron.CronExpression
import no.nav.aap.oppgave.OppgaveId
import no.nav.aap.oppgave.OppgaveRepository
import no.nav.aap.oppgave.harSluttetEllerFinnesIkke
import no.nav.aap.oppgave.klienter.msgraph.MsGraphGateway
import no.nav.aap.oppgave.klienter.msgraph.IMsGraphGateway
import no.nav.aap.oppgave.klienter.nom.ansattinfo.AnsattInfoGateway
import no.nav.aap.oppgave.klienter.nom.ansattinfo.NomApiGateway
import no.nav.aap.oppgave.metrikker.prometheus
import no.nav.aap.oppgave.statistikk.HendelseType
import no.nav.aap.oppgave.unleash.FeatureToggles
import no.nav.aap.oppgave.unleash.IUnleashService
import no.nav.aap.oppgave.unleash.UnleashServiceProvider
import org.slf4j.LoggerFactory

class FjernOppgaverFraDeaktiverteBrukereJobb(
    private val repository: OppgaveRepository,
    private val flytJobbRepository: FlytJobbRepository,
    private val ansattInfoGateway: AnsattInfoGateway,
    private val msGraphClient: IMsGraphGateway,
    private val unleashService: IUnleashService =
        UnleashServiceProvider.provideUnleashService()

    ) : JobbUtfører {
    private val log = LoggerFactory.getLogger(FjernOppgaverFraDeaktiverteBrukereJobb::class.java)

    override fun utfør(input: JobbInput) {
        if (!unleashService.isEnabled(FeatureToggles.FjerneAnsatteSomHarSluttetJobb)) {
            log.info("FjerneAnsatteSomHarSluttetJobb toggle er ikke aktivert, hopper over kjøring av jobb.")
            return
        }
        val oppgaverForBruker = repository.finnÅpneOppgaverSomErReservert()
            .groupBy({ it.ident }, { it })
        if (oppgaverForBruker.isEmpty()) {
            return
        }
        val identerMedAapRolle = hentIdenterMedAapRolle(listOf("AAP_BESLUTTER", "AAP_KVALITETSSIKRER", "AAP_SAKSBEHANDLER_NASJONAL", "AAP_SAKSBEHANDLER_OPPFOLGING"))
        val identerUtenAapRolle = oppgaverForBruker.keys - identerMedAapRolle
        val identerSomHarSluttet = hentIdenterSomHarSluttetEllerIkkeFinnes(oppgaverForBruker.keys.toList())
        val identerSomMaaAvreserveres = identerUtenAapRolle + identerSomHarSluttet

        val oppgaverSomMåOppdateres = oppgaverForBruker
            .filterKeys { it in identerSomMaaAvreserveres }
            .flatMap { it.value }


        oppgaverSomMåOppdateres.forEach {
            repository.avreserverOppgave(OppgaveId(it.oppgaveId, it.versjon), "Kelvin")
            sendOppgaveStatusOppdatering(
                oppgaveId = OppgaveId(it.oppgaveId, it.versjon),
                hendelseType = HendelseType.AVRESERVERT,
                repository = flytJobbRepository
            )
        }


        log.info("Avreserverte ${oppgaverSomMåOppdateres.size} oppgaver for deaktiverte brukere")

    }

    companion object : Jobb {
        override fun konstruer(connection: DBConnection): JobbUtfører {
            return FjernOppgaverFraDeaktiverteBrukereJobb(
                OppgaveRepository(connection),
                FlytJobbRepositoryImpl(connection),
                NomApiGateway.withClientCredentialsRestClient(),
                MsGraphGateway(prometheus),
            )
        }

        override fun type() = "oppgave.fjernOppgaverFraDeaktiverteBrukere"
        override fun navn() = "Fjern oppgaver fra deaktiverte brukere"
        override fun beskrivelse() = "Fjerner oppgaver for brukere som er deaktivert"
        override fun cron(): CronExpression {
            return CronExpression.create("0 0 2 * * SAT")
        }
    }


    private fun hentIdenterSomHarSluttetEllerIkkeFinnes(navIdenter: List<String>): List<String> {

        return navIdenter.chunked(100).flatMap { navIdenter100 ->
            val resultater = ansattInfoGateway.hentAnsattStatuser(navIdenter100)
            resultater.filter { harSluttetEllerFinnesIkke(it) }.map { it.id }
        }
    }

    private fun hentIdenterMedAapRolle(roller: List<String>): List<String> {
        val saksbehandlere = roller.flatMap { msGraphClient.hentMedlemmerMedRolle( it).members }.distinct()
        if (saksbehandlere.isEmpty()) {
            log.warn("Fant ingen saksbehandlere med rollene $roller")
        }
        return saksbehandlere.map { it.navIdent }
    }
}
