package no.nav.aap.oppgave.nysaketteropphor

import no.nav.aap.komponenter.dbconnect.DBConnection
import no.nav.aap.komponenter.dbconnect.transaction
import no.nav.aap.komponenter.dbtest.TestDataSource
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NySakEtterOpphørArenaRepositoryTest {
    private lateinit var dataSource: TestDataSource

    @BeforeEach
    fun setup() {
        dataSource = TestDataSource()
    }

    @AfterEach
    fun tearDown() = dataSource.close()

    private val behandlingRef = UUID.randomUUID()
    private val kantIKant = NySakEtterOpphørArena(
        erKantIKant = true,
        maksdato = LocalDate.of(2026, 1, 2),
        kravdato = LocalDate.of(2026, 1, 5),
    )

    @Test
    fun `lagrer og henter ny sak etter opphør`() {
        dataSource.transaction { connection ->
            val repository = NySakEtterOpphørArenaRepository(connection)

            repository.lagre(behandlingRef, kantIKant)

            assertEquals(kantIKant, repository.hent(behandlingRef))
        }
    }

    @Test
    fun `lagring av samme verdi flere ganger gir én rad`() {
        dataSource.transaction { connection ->
            val repository = NySakEtterOpphørArenaRepository(connection)

            repository.lagre(behandlingRef, kantIKant)
            repository.lagre(behandlingRef, kantIKant)

            assertEquals(kantIKant, repository.hent(behandlingRef))
            assertEquals(1, antallRader(connection, behandlingRef))
        }
    }

    @Test
    fun `ny lagring overskriver eksisterende verdi`() {
        val ikkeKantIKant = kantIKant.copy(erKantIKant = false, kravdato = LocalDate.of(2026, 2, 1))

        dataSource.transaction { connection ->
            val repository = NySakEtterOpphørArenaRepository(connection)

            repository.lagre(behandlingRef, kantIKant)
            repository.lagre(behandlingRef, ikkeKantIKant)

            assertEquals(ikkeKantIKant, repository.hent(behandlingRef))
            assertEquals(1, antallRader(connection, behandlingRef))
        }
    }

    @Test
    fun `returnerer null når ingenting er lagret`() {
        dataSource.transaction { connection ->
            assertNull(NySakEtterOpphørArenaRepository(connection).hent(UUID.randomUUID()))
        }
    }

    private fun antallRader(connection: DBConnection, behandlingRef: UUID) =
        connection.queryFirst("SELECT count(*) AS antall FROM ny_sak_etter_opphor_arena WHERE behandling_ref = ?") {
            setParams { setUUID(1, behandlingRef) }
            setRowMapper { it.getInt("antall") }
        }
}
