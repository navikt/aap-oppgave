package no.nav.aap.oppgave.filter

import no.nav.aap.komponenter.dbconnect.DBConnection
import no.nav.aap.oppgave.verdityper.Behandlingstype

class FilterRepository(private val connection: DBConnection) {

    fun hentAlle(): List<Filter> {
        return hentFilter(null)
    }

    fun hent(filterId: Long): Filter? {
        return hentFilter(filterId).firstOrNull()
    }

    fun hentForEnheter(enheter: List<String>?): List<Filter> {
        return hentFilterForEnheter(enheter)
    }

    fun opprett(filter: OpprettFilter): Long {
        val filterId = opprettFilter(filter)
        opprettFilterAvklaringsbehovtyper(filterId, filter.avklaringsbehovKoder)
        opprettFilterBehandlingstyper(filterId, filter.behandlingstyper)
        opprettFilterEnheter(filterId, filter.enhetFilter)
        opprettFilterMarkeringer(filterId, filter.markeringer)

        return filterId
    }

    fun oppdater(filter: OppdaterFilter): Long {
        oppdaterFilter(filter)
        slettFilterParametre(filter.id)
        slettFilterEnheter(filter.id)
        opprettFilterAvklaringsbehovtyper(filter.id, filter.avklaringsbehovKoder)
        opprettFilterBehandlingstyper(filter.id, filter.behandlingstyper)
        opprettFilterEnheter(filter.id, filter.enhetFilter)
        opprettFilterMarkeringer(filter.id, filter.markeringer)
        return filter.id
    }

    fun hentAlleFilterEnheter(): Map<Long, List<EnhetFilter>> {
        val query = """
            SELECT
                FE.FILTER_ID,
                FE.ENHET,
                FE.FILTER_MODUS
            FROM
                FILTER_ENHET FE
                INNER JOIN FILTER F ON F.ID = FE.FILTER_ID
            WHERE
                F.SLETTET = FALSE
        """.trimIndent()

        val rows = connection.queryList(query) {
            setRowMapper { row ->
                Triple(
                    row.getLong("FILTER_ID"),
                    row.getString("ENHET"),
                    Filtermodus.valueOf(row.getString("FILTER_MODUS"))
                )
            }
        }

        return rows
            .groupBy { it.first }
            .mapValues { entry ->
                entry.value.map { EnhetFilter(it.second, it.third) }
            }
    }

    fun slettFilter(id: Long) {
        connection.execute("UPDATE FILTER SET SLETTET = TRUE WHERE ID = ?") {
            setParams {
                setLong(1, id)
            }
        }
    }

    private fun oppdaterFilter(filter: OppdaterFilter) {
        connection.execute(
            """
            UPDATE FILTER SET NAVN = ?, BESKRIVELSE = ?, ENDRET_AV = ?, ENDRET_TIDSPUNKT = ?,
                BEHANDLING_OPPRETTET_FOM = ?, BEHANDLING_OPPRETTET_TOM = ?,
                KUN_KANT_I_KANT = ?, KRAVDATO_FOM = ?, KRAVDATO_TOM = ?
            WHERE ID = ?
            """.trimIndent()
        ) {
            setParams {
                setString(1, filter.navn)
                setString(2, filter.beskrivelse)
                setString(3, filter.endretAv)
                setLocalDateTime(4, filter.endretTidspunkt)
                setLocalDate(5, filter.behandlingOpprettetFom)
                setLocalDate(6, filter.behandlingOpprettetTom)
                setBoolean(7, filter.kunKantIKant)
                setLocalDate(8, filter.kravdatoFom)
                setLocalDate(9, filter.kravdatoTom)
                setLong(10, filter.id)
            }
        }
    }

    private fun slettFilterParametre(filterId: Long) {
        connection.execute("DELETE FROM FILTER_AVKLARINGSBEHOVTYPE WHERE FILTER_ID = ?") {
            setParams { setLong(1, filterId) }
        }
        connection.execute("DELETE FROM FILTER_BEHANDLINGSTYPE WHERE FILTER_ID = ?") {
            setParams { setLong(1, filterId) }
        }

        connection.execute("DELETE FROM FILTER_MARKERING WHERE FILTER_ID = ?") {
            setParams { setLong(1, filterId) }
        }
    }

    private fun slettFilterEnheter(filterId: Long) {
        connection.execute("DELETE FROM FILTER_ENHET WHERE FILTER_ID = ?") {
            setParams { setLong(1, filterId) }
        }
    }

    private fun opprettFilter(filter: OpprettFilter): Long {
        val insertFilterSql = """
            INSERT INTO FILTER (NAVN, BESKRIVELSE, OPPRETTET_AV, OPPRETTET_TIDSPUNKT, TYPE, KUN_MED_GJENSTAENDE_SYKEDAGER, BEHANDLING_OPPRETTET_FOM, BEHANDLING_OPPRETTET_TOM, KUN_KANT_I_KANT, KRAVDATO_FOM, KRAVDATO_TOM) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """.trimIndent()

        return connection.executeReturnKey(insertFilterSql) {
            setParams {
                setString(1, filter.navn)
                setString(2, filter.beskrivelse)
                setString(3, filter.opprettetAv)
                setLocalDateTime(4, filter.opprettetTidspunkt)
                setString(5, filter.type.name)
                setBoolean(6, filter.kunMedGjenståendeSykedager)
                setLocalDate(7, filter.behandlingOpprettetFom)
                setLocalDate(8, filter.behandlingOpprettetTom)
                setBoolean(9, filter.kunKantIKant)
                setLocalDate(10, filter.kravdatoFom)
                setLocalDate(11, filter.kravdatoTom)
            }
        }
    }

    private fun opprettFilterAvklaringsbehovtyper(filterId: Long, avklaringsbehovtyper: Set<String>) {
        val insertFilterAvklaringsbehovtypeSql = """
            INSERT INTO FILTER_AVKLARINGSBEHOVTYPE (FILTER_ID, AVKLARINGSBEHOVTYPE) VALUES (?, ?)
        """.trimIndent()

        connection.executeBatch(insertFilterAvklaringsbehovtypeSql, avklaringsbehovtyper) {
            setParams {
                setLong(1, filterId)
                setString(2, it)
            }
        }
    }

    private fun opprettFilterBehandlingstyper(filterId: Long, behandlingstyper: Set<Behandlingstype>) {
        val insertFilterAvklaringsbehovtypeSql = """
            INSERT INTO FILTER_BEHANDLINGSTYPE (FILTER_ID, BEHANDLINGSTYPE) VALUES (?, ?)
        """.trimIndent()

        connection.executeBatch(insertFilterAvklaringsbehovtypeSql, behandlingstyper) {
            setParams {
                setLong(1, filterId)
                setString(2, it.name)
            }
        }
    }

    fun opprettFilterEnheter(filterId: Long, enhetFilter: List<EnhetFilter>? = null) {
        val insertFilterEnheterSql = """
            INSERT INTO FILTER_ENHET (FILTER_ID, ENHET, FILTER_MODUS) VALUES (?, ?, ?)
        """.trimIndent()

        if (enhetFilter.isNullOrEmpty()) {
            connection.execute(insertFilterEnheterSql) {
                setParams {
                    setLong(1, filterId)
                    setString(2, "ALLE")
                    setString(3, Filtermodus.INKLUDER.name)
                }
            }
            return
        }

        connection.executeBatch(insertFilterEnheterSql, enhetFilter) {
            setParams {
                setLong(1, filterId)
                setString(2, it.enhetNr)
                setString(3, it.filtermodus.name)
            }
        }
    }

    private fun opprettFilterMarkeringer(filterId: Long, markeringer: List<MarkeringFilter>) {
        val insertFilterMarkeringerSql = """
            INSERT INTO FILTER_MARKERING (FILTER_ID, TYPE, FILTERMODUS) VALUES (?, ?, ?)
        """.trimIndent()

        connection.executeBatch(insertFilterMarkeringerSql, markeringer) {
            setParams { markering ->
                setLong(1, filterId)
                setEnumName(2, markering.markeringType)
                setEnumName(3, markering.filtermodus)
            }
        }
    }


    private fun hentFilterForEnheter(enheter: List<String>?): List<Filter> {
        val enhetsfilter = if (!enheter.isNullOrEmpty())
            """AND ID IN (SELECT FILTER_ID FROM FILTER_ENHET WHERE FILTER_MODUS = 'INKLUDER' AND (ENHET = 'ALLE' OR ENHET = ANY(?::text[])))
               AND ID NOT IN (SELECT FILTER_ID FROM FILTER_ENHET WHERE FILTER_MODUS = 'EKSKLUDER' AND (ENHET = 'ALLE' OR ENHET = ANY(?::text[])))""".trimIndent()
        else ""

        val query = """
            SELECT 
                ID, NAVN, BESKRIVELSE, OPPRETTET_AV, OPPRETTET_TIDSPUNKT, ENDRET_AV, ENDRET_TIDSPUNKT, TYPE, KUN_MED_GJENSTAENDE_SYKEDAGER,
                BEHANDLING_OPPRETTET_FOM, BEHANDLING_OPPRETTET_TOM, KUN_KANT_I_KANT, KRAVDATO_FOM, KRAVDATO_TOM
            FROM 
                FILTER 
            WHERE SLETTET = FALSE 
                $enhetsfilter
            GROUP BY FILTER.ID
        """.trimIndent()

        val alleFilter = connection.queryList(query) {
            setParams {
                if (!enheter.isNullOrEmpty()) {
                    setArray(1, enheter)
                    setArray(2, enheter)
                }
            }
            setRowMapper { row ->
                Filter(
                    id = row.getLong("ID"),
                    navn = row.getString("NAVN"),
                    beskrivelse = row.getString("BESKRIVELSE"),
                    opprettetAv = row.getString("OPPRETTET_AV"),
                    opprettetTidspunkt = row.getLocalDateTime("OPPRETTET_TIDSPUNKT"),
                    endretAv = row.getStringOrNull("ENDRET_AV"),
                    endretTidspunkt = row.getLocalDateTimeOrNull("ENDRET_TIDSPUNKT"),
                    type = FilterType.valueOf(row.getString("TYPE")),
                    kunMedGjenståendeSykedager = row.getBoolean("KUN_MED_GJENSTAENDE_SYKEDAGER"),
                    behandlingOpprettetFom = row.getLocalDateOrNull("BEHANDLING_OPPRETTET_FOM"),
                    behandlingOpprettetTom = row.getLocalDateOrNull("BEHANDLING_OPPRETTET_TOM"),
                    kunKantIKant = row.getBoolean("KUN_KANT_I_KANT"),
                    kravdatoFom = row.getLocalDateOrNull("KRAVDATO_FOM"),
                    kravdatoTom = row.getLocalDateOrNull("KRAVDATO_TOM"),
                )
            }
        }

        val alleFilterAvklaringsbehovtype = hentAlleFilterAvklaringsbehovtype(null)
        val alleFilterBehandlingstyper = hentAlleFilterBehandlingstyper(null)
        val alleFilterMarkeringer = hentAlleFilterMarkeringer(null)
        val alleFilterMedFelter = alleFilter.map { filter ->
            filter.copy(
                avklaringsbehovKoder = alleFilterAvklaringsbehovtype[filter.id] ?: emptySet(),
                behandlingstyper = alleFilterBehandlingstyper[filter.id] ?: emptySet(),
                inkluderteMarkeringer = (alleFilterMarkeringer[filter.id] ?: emptyList())
                    .filter { it.filtermodus == Filtermodus.INKLUDER }
                    .map { it.markeringType }
                    .toSet(),
                ekskluderteMarkeringer = (alleFilterMarkeringer[filter.id] ?: emptyList())
                    .filter { it.filtermodus == Filtermodus.EKSKLUDER }
                    .map { it.markeringType }
                    .toSet(),
            )
        }
        return alleFilterMedFelter.sortedBy { it.navn }
    }


    private fun hentFilter(filterId: Long?): List<Filter> {
        val filterIdClause = if (filterId != null) " AND ID = ?" else ""
        val query = """
            SELECT 
                ID, NAVN, BESKRIVELSE, OPPRETTET_AV, OPPRETTET_TIDSPUNKT, ENDRET_AV, ENDRET_TIDSPUNKT, TYPE, KUN_MED_GJENSTAENDE_SYKEDAGER,
                BEHANDLING_OPPRETTET_FOM, BEHANDLING_OPPRETTET_TOM, KUN_KANT_I_KANT, KRAVDATO_FOM, KRAVDATO_TOM
            FROM 
                FILTER 
            WHERE 
                SLETTET = FALSE $filterIdClause
        """.trimIndent()

        val alleFilter = connection.queryList(query) {
            setParams {
                if (filterId != null) {
                    setLong(1, filterId)
                }
            }
            setRowMapper { row ->
                Filter(
                    id = row.getLong("ID"),
                    navn = row.getString("NAVN"),
                    beskrivelse = row.getString("BESKRIVELSE"),
                    opprettetAv = row.getString("OPPRETTET_AV"),
                    opprettetTidspunkt = row.getLocalDateTime("OPPRETTET_TIDSPUNKT"),
                    endretAv = row.getStringOrNull("ENDRET_AV"),
                    endretTidspunkt = row.getLocalDateTimeOrNull("ENDRET_TIDSPUNKT"),
                    type = FilterType.valueOf(row.getString("TYPE")),
                    kunMedGjenståendeSykedager = row.getBoolean("KUN_MED_GJENSTAENDE_SYKEDAGER"),
                    behandlingOpprettetFom = row.getLocalDateOrNull("BEHANDLING_OPPRETTET_FOM"),
                    behandlingOpprettetTom = row.getLocalDateOrNull("BEHANDLING_OPPRETTET_TOM"),
                    kunKantIKant = row.getBoolean("KUN_KANT_I_KANT"),
                    kravdatoFom = row.getLocalDateOrNull("KRAVDATO_FOM"),
                    kravdatoTom = row.getLocalDateOrNull("KRAVDATO_TOM"),
                )
            }
        }
        val alleFilterAvklaringsbehovtype = hentAlleFilterAvklaringsbehovtype(filterId)
        val alleFilterBehandlingstyper = hentAlleFilterBehandlingstyper(filterId)
        val alleFilterMarkeringer = hentAlleFilterMarkeringer(filterId)
        val alleFilterMedFelter = alleFilter.map { filter ->
            filter.copy(
                avklaringsbehovKoder = alleFilterAvklaringsbehovtype[filter.id] ?: emptySet(),
                behandlingstyper = alleFilterBehandlingstyper[filter.id] ?: emptySet(),
                inkluderteMarkeringer = (alleFilterMarkeringer[filter.id] ?: emptyList())
                    .filter { it.filtermodus == Filtermodus.INKLUDER }
                    .map { it.markeringType }
                    .toSet(),
                ekskluderteMarkeringer = (alleFilterMarkeringer[filter.id] ?: emptyList())
                    .filter { it.filtermodus == Filtermodus.EKSKLUDER }
                    .map { it.markeringType }
                    .toSet(),
            )
        }
        return alleFilterMedFelter
    }

    private fun hentAlleFilterAvklaringsbehovtype(filterId: Long?): Map<Long, Set<String>> {
        val filterIdClause = if (filterId != null) " AND FILTER_ID = ?" else ""
        val query = """
            SELECT
                F.ID AS FILTER_ID,
                FA.AVKLARINGSBEHOVTYPE
            FROM
                FILTER F,
                FILTER_AVKLARINGSBEHOVTYPE FA
            WHERE
                F.ID = FA.FILTER_ID AND
                F.SLETTET = FALSE
                $filterIdClause
        """.trimIndent()

        val alleAvklaringsbehovFiltre = connection.queryList(query) {
            setParams {
                if (filterId != null) {
                    setLong(1, filterId)
                }
            }
            setRowMapper { row ->
                Pair(row.getLong("FILTER_ID"), row.getString("AVKLARINGSBEHOVTYPE"))
            }
        }

        return alleAvklaringsbehovFiltre
            .groupBy { it.first }
            .mapValues { entry ->
                entry.value.map {
                    it.second
                }.toSet()
            }
    }

    private fun hentAlleFilterBehandlingstyper(filterId: Long?): Map<Long, Set<Behandlingstype>> {
        val filterIdClause = if (filterId != null) " AND FILTER_ID = ?" else ""
        val query = """
            SELECT
                F.ID AS FILTER_ID,
                FB.BEHANDLINGSTYPE
            FROM
                FILTER F,
                FILTER_BEHANDLINGSTYPE FB
            WHERE
                F.ID = FB.FILTER_ID AND
                F.SLETTET = FALSE
                $filterIdClause
        """.trimIndent()

        val alleBehandlingstypeFiltre = connection.queryList(query) {
            setParams {
                if (filterId != null) {
                    setLong(1, filterId)
                }
            }
            setRowMapper { row ->
                Pair(
                    row.getLong("FILTER_ID"),
                    Behandlingstype.valueOf(row.getString("BEHANDLINGSTYPE"))
                )
            }
        }

        return alleBehandlingstypeFiltre
            .groupBy { it.first }
            .mapValues { entry ->
                entry.value.map {
                    it.second
                }.toSet()
            }
    }

    private fun hentAlleFilterMarkeringer(filterId: Long?): Map<Long, List<MarkeringFilter>> {
        val filterIdClause = if (filterId != null) " AND FILTER_ID = ?" else ""
        val query = """
            SELECT
                F.ID AS FILTER_ID,
                FM.TYPE,
                FM.FILTERMODUS
            FROM
                FILTER F,
                FILTER_MARKERING FM
            WHERE
                F.ID = FM.FILTER_ID AND
                F.SLETTET = FALSE
                $filterIdClause
        """.trimIndent()

        val alleMarkeringFiltre = connection.queryList(query) {
            setParams {
                if (filterId != null) {
                    setLong(1, filterId)
                }
            }
            setRowMapper { row ->
                Pair(
                    row.getLong("FILTER_ID"),
                    MarkeringFilter(
                        markeringType = row.getEnum("TYPE"),
                        filtermodus = Filtermodus.valueOf(row.getString("FILTERMODUS"))
                    )
                )
            }
        }

        return alleMarkeringFiltre
            .groupBy { it.first }
            .mapValues { entry -> entry.value.map { it.second } }
    }

}

enum class Filtermodus {
    INKLUDER,
    EKSKLUDER
}
