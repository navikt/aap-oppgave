package no.nav.aap.oppgave.nysaketteropphor

import no.nav.aap.komponenter.dbconnect.DBConnection
import no.nav.aap.komponenter.dbconnect.Row
import java.util.UUID

class NySakEtterOpphørArenaRepository(
    private val connection: DBConnection
) {
    fun lagre(behandlingRef: UUID, nySakEtterOpphørArena: NySakEtterOpphørArena) {
        val query = """
            INSERT INTO NY_SAK_ETTER_OPPHOR_ARENA(behandling_ref, er_kant_i_kant, maksdato, krav_fradato)
            VALUES (?, ?, ?, ?)
            ON CONFLICT (behandling_ref) DO UPDATE SET
                er_kant_i_kant = EXCLUDED.er_kant_i_kant,
                maksdato = EXCLUDED.maksdato,
                krav_fradato = EXCLUDED.krav_fradato,
                endret_tidspunkt = current_timestamp
            WHERE (NY_SAK_ETTER_OPPHOR_ARENA.er_kant_i_kant, NY_SAK_ETTER_OPPHOR_ARENA.maksdato,
                   NY_SAK_ETTER_OPPHOR_ARENA.krav_fradato)
                IS DISTINCT FROM (EXCLUDED.er_kant_i_kant, EXCLUDED.maksdato, EXCLUDED.krav_fradato)
            """.trimIndent()

        connection.execute(query) {
            setParams {
                setUUID(1, behandlingRef)
                setBoolean(2, nySakEtterOpphørArena.erKantIKant)
                setLocalDate(3, nySakEtterOpphørArena.maksdato)
                setLocalDate(4, nySakEtterOpphørArena.kravFradato)
            }
        }
    }

    fun hent(behandlingRef: UUID): NySakEtterOpphørArena? =
        hentForBehandlinger(listOf(behandlingRef))[behandlingRef]

    fun hentForBehandlinger(behandlingRefs: Collection<UUID>): Map<UUID, NySakEtterOpphørArena> {
        if (behandlingRefs.isEmpty()) {
            return emptyMap()
        }
        val query = """
            SELECT behandling_ref, er_kant_i_kant, maksdato, krav_fradato FROM NY_SAK_ETTER_OPPHOR_ARENA
            WHERE behandling_ref = ANY(?::uuid[])
            """.trimIndent()

        return connection.queryList(query) {
            setParams {
                setArray(1, behandlingRefs.distinct().map { it.toString() })
            }
            setRowMapper {
                it.getUUID("behandling_ref") to nySakEtterOpphørArenaMapper(it)
            }
        }.toMap()
    }

    private fun nySakEtterOpphørArenaMapper(row: Row) = NySakEtterOpphørArena(
        erKantIKant = row.getBoolean("er_kant_i_kant"),
        maksdato = row.getLocalDate("maksdato"),
        kravFradato = row.getLocalDateOrNull("krav_fradato"),
    )
}
