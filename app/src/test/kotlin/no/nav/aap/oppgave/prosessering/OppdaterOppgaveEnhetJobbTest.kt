package no.nav.aap.oppgave.prosessering

import no.nav.aap.komponenter.dbconnect.transaction
import no.nav.aap.komponenter.dbtest.TestDataSource
import no.nav.aap.motor.FlytJobbRepositoryImpl
import no.nav.aap.motor.JobbInput
import no.nav.aap.oppgave.Oppgave
import no.nav.aap.oppgave.OppgaveId
import no.nav.aap.oppgave.OppgaveRepository
import no.nav.aap.oppgave.enhet.Enhet
import no.nav.aap.oppgave.fakes.FORTROLIG_IDENT
import no.nav.aap.oppgave.fakes.Fakes
import no.nav.aap.oppgave.fakes.IKKE_FUNNET_IDENT
import no.nav.aap.oppgave.fakes.STRENGT_FORTROLIG_IDENT
import no.nav.aap.oppgave.fakes.STRENGT_FORTROLIG_UTLAND_IDENT
import no.nav.aap.oppgave.fakes.TOM_ADRESSEBESKYTTELSE_IDENT
import no.nav.aap.oppgave.fakes.UGRADERT_IDENT
import no.nav.aap.oppgave.fakes.pdlBatchSizes
import no.nav.aap.oppgave.fakes.pdlRequestCounter
import no.nav.aap.oppgave.klienter.pdl.PdlGraphqlGateway
import no.nav.aap.oppgave.opprettOppgave
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith

@ExtendWith(Fakes::class)
class OppdaterOppgaveEnhetJobbTest {
    private lateinit var dataSource: TestDataSource

    @BeforeEach
    fun setup() {
        dataSource = TestDataSource()
    }

    @AfterEach
    fun tearDown() = dataSource.close()

    @Test
    fun `Skal avreservere og flytte oppgaver for begge strengt fortrolige graderinger til Vikafossen`() {
        val strengtFortroligId = opprettOppgave(personIdent = STRENGT_FORTROLIG_IDENT, dataSource = dataSource)
        val strengtFortroligUtlandId =
            opprettOppgave(personIdent = STRENGT_FORTROLIG_UTLAND_IDENT, dataSource = dataSource)
        val fortroligId = opprettOppgave(personIdent = FORTROLIG_IDENT, dataSource = dataSource)
        val ugradertId = opprettOppgave(personIdent = UGRADERT_IDENT, dataSource = dataSource)
        val utenAdressebeskyttelseId =
            opprettOppgave(personIdent = TOM_ADRESSEBESKYTTELSE_IDENT, dataSource = dataSource)

        listOf(strengtFortroligId, strengtFortroligUtlandId, fortroligId, ugradertId, utenAdressebeskyttelseId)
            .forEach { reserverOppgave(it) }

        val fortroligFør = hentOppgave(fortroligId)
        val ugradertFør = hentOppgave(ugradertId)
        val utenAdressebeskyttelseFør = hentOppgave(utenAdressebeskyttelseId)
        assertEquals("saksbehandler", hentOppgave(strengtFortroligId).reservertAv)
        assertEquals("saksbehandler", hentOppgave(strengtFortroligUtlandId).reservertAv)

        kjørJobb()

        assertFlyttetTilVikafossen(hentOppgave(strengtFortroligId))
        assertFlyttetTilVikafossen(hentOppgave(strengtFortroligUtlandId))
        assertEquals(fortroligFør, hentOppgave(fortroligId))
        assertEquals(ugradertFør, hentOppgave(ugradertId))
        assertEquals(utenAdressebeskyttelseFør, hentOppgave(utenAdressebeskyttelseId))
    }

    @Test
    fun `Skal flytte øvrige oppgaver selv om PDL ikke finner en av personene`() {
        val ikkeFunnetId = opprettOppgave(personIdent = IKKE_FUNNET_IDENT, dataSource = dataSource)
        val strengtFortroligId = opprettOppgave(personIdent = STRENGT_FORTROLIG_IDENT, dataSource = dataSource)
        val ikkeFunnetFør = hentOppgave(ikkeFunnetId)

        kjørJobb()

        assertEquals(ikkeFunnetFør, hentOppgave(ikkeFunnetId))
        assertFlyttetTilVikafossen(hentOppgave(strengtFortroligId))
    }

    @Test
    fun `Skal gjøre 2 kall til PDL når det er mellom 1000 og 2000 identer med maks 1000 i hvert kall`() {
        (1..1500).map { i ->
            val ident = "$i".padStart(11, '0') // Genererer bare ugyldig men unik ident med 11 tegn
            opprettOppgave(personIdent = ident, dataSource = dataSource)
        }

        pdlRequestCounter = 0
        pdlBatchSizes.clear()

        kjørJobb()

        assertThat(pdlRequestCounter).withFailMessage("Forventet nøyaktig 2 kall til PDL").isEqualTo(2)

        pdlBatchSizes.forEach { batchSize ->
            assertThat(batchSize).withFailMessage("Batchstørrelsen skal være maksimalt 1000, men var $batchSize")
                .isLessThanOrEqualTo(1000)
        }

        assertThat(pdlBatchSizes.sum()).withFailMessage("Totalt antall behandlede identifikatorer skal være 1500")
            .isEqualTo(1500)
    }

    private fun kjørJobb() {
        dataSource.transaction {
            OppdaterOppgaveEnhetJobb(
                OppgaveRepository(it),
                FlytJobbRepositoryImpl(it),
                PdlGraphqlGateway.withClientCredentialsRestClient()
            ).utfør(JobbInput(OppdaterOppgaveEnhetJobb))
        }
    }

    private fun assertFlyttetTilVikafossen(oppgave: Oppgave) {
        assertEquals(Enhet.NAV_VIKAFOSSEN.kode, oppgave.enhet)
        assertNull(oppgave.reservertAv)
        assertEquals("Kelvin", oppgave.endretAv)
    }

    private fun reserverOppgave(oppgaveId: OppgaveId) {
        dataSource.transaction {
            OppgaveRepository(it).reserverOppgave(oppgaveId, "saksbehandler", "saksbehandler", null)
        }
    }

    private fun hentOppgave(oppgaveId: OppgaveId): Oppgave {
        return dataSource.transaction { OppgaveRepository(it).hentOppgave(oppgaveId.id) }
    }
}
