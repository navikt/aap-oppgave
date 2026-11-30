package no.nav.aap.oppgave.nysaketteropphor

import no.nav.aap.komponenter.dbconnect.DBConnection
import java.util.UUID

class NySakEtterOpphørArenaRepository(
    private val connection: DBConnection
) {
    fun lagre(behandlingRef: UUID, nySakEtterOpphørArena: NySakEtterOpphørArena) {
        val query = """
            INSERT INTO NY_SAK_ETTER_OPPHOR_ARENA(behandling_ref, er_kant_i_kant, maksdato, kravdato)
            VALUES (?, ?, ?, ?)
            ON CONFLICT (behandling_ref) DO UPDATE SET
                er_kant_i_kant = EXCLUDED.er_kant_i_kant,
                maksdato = EXCLUDED.maksdato,
                kravdato = EXCLUDED.kravdato,
                endret_tidspunkt = current_timestamp
            WHERE (NY_SAK_ETTER_OPPHOR_ARENA.er_kant_i_kant, NY_SAK_ETTER_OPPHOR_ARENA.maksdato,
                   NY_SAK_ETTER_OPPHOR_ARENA.kravdato)
                IS DISTINCT FROM (EXCLUDED.er_kant_i_kant, EXCLUDED.maksdato, EXCLUDED.kravdato)
            """.trimIndent()

        connection.execute(query) {
            setParams {
                setUUID(1, behandlingRef)
                setBoolean(2, nySakEtterOpphørArena.erKantIKant)
                setLocalDate(3, nySakEtterOpphørArena.maksdato)
                setLocalDate(4, nySakEtterOpphørArena.kravdato)
            }
        }
    }

    fun hent(behandlingRef: UUID): NySakEtterOpphørArena? {
        val query = """
            SELECT er_kant_i_kant, maksdato, kravdato FROM NY_SAK_ETTER_OPPHOR_ARENA
            WHERE behandling_ref = ?
            """.trimIndent()

        return connection.queryFirstOrNull(query) {
            setParams {
                setUUID(1, behandlingRef)
            }
            setRowMapper {
                NySakEtterOpphørArena(
                    erKantIKant = it.getBoolean("er_kant_i_kant"),
                    maksdato = it.getLocalDate("maksdato"),
                    kravdato = it.getLocalDate("kravdato"),
                )
            }
        }
    }
}
