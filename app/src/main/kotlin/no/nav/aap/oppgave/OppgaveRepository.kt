package no.nav.aap.oppgave

import no.nav.aap.behandlingsflyt.kontrakt.behandling.BehandlingReferanse
import no.nav.aap.komponenter.dbconnect.DBConnection
import no.nav.aap.komponenter.dbconnect.Row
import no.nav.aap.komponenter.verdityper.Bruker
import no.nav.aap.oppgave.drift.OppgaveIkkeEndretDto
import no.nav.aap.oppgave.enhet.EnhetInfo
import no.nav.aap.oppgave.enhet.NAY_ENHETER
import no.nav.aap.oppgave.filter.Filter
import no.nav.aap.oppgave.liste.OppgaveSorteringFelt
import no.nav.aap.oppgave.liste.OppgaveSorteringRekkefølge
import no.nav.aap.oppgave.liste.Paging
import no.nav.aap.oppgave.liste.UtvidetOppgavelisteFilter
import no.nav.aap.oppgave.oppdater.OpprettOppgave
import no.nav.aap.oppgave.oppdater.hendelse.KELVIN
import no.nav.aap.oppgave.tilbakekreving.TilbakekrevingRepository
import no.nav.aap.oppgave.verdityper.Behandlingstype
import no.nav.aap.oppgave.verdityper.MarkeringForBehandling
import no.nav.aap.oppgave.verdityper.ReturStatus
import no.nav.aap.oppgave.verdityper.Status
import no.nav.aap.oppgave.verdityper.ÅrsakTilReturKode
import org.slf4j.LoggerFactory
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

private val log = LoggerFactory.getLogger(OppgaveRepository::class.java)

class FeilVersjonException(
    val oppgaveId: OppgaveId,
    val faktiskVersjon: Long,
) : RuntimeException("Endring av $oppgaveId feilet fordi faktisk versjon er $faktiskVersjon")

class OppgaveRepository(private val connection: DBConnection) {

    fun opprettOppgave(oppgave: OpprettOppgave): OppgaveId {
        val query = """
            INSERT INTO OPPGAVE (
                SAKSNUMMER,
                BEHANDLING_REF,
                JOURNALPOST_ID,
                ENHET,
                OPPFOLGINGSENHET,
                BEHANDLING_OPPRETTET,
                AVKLARINGSBEHOV_TYPE,
                STATUS,
                BEHANDLINGSTYPE,
                PAA_VENT_TIL,
                PAA_VENT_AARSAK,
                OPPRETTET_AV,
                OPPRETTET_TIDSPUNKT,
                PERSON_IDENT,
                VEILEDER_ARBEID,
                VEILEDER_SYKDOM,
                AARSAKER_TIL_BEHANDLING,
                VENTE_BEGRUNNELSE,
                SISTE_PAA_VENT_AARSAK,
                SISTE_VENTE_BEGRUNNELSE,
                FORTROLIG_ADRESSE,
                ULESTE_DOKUMENTER,
                RETUR_AARSAK,
                retur_begrunnelse,
                retur_aarsaker,
                retur_returnert_av,
                aarsak_til_opprettelse,
                er_skjermet,
                FORESPORSEL_SENDT_TIL_BEHANDLER,
                FORESPORSEL_PAAMINNELSE_DATO,
                FORESPORSEL_PAAMINNELSE_AVBRUTT
            ) VALUES (
                ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?
            )
            
        """.trimIndent()
        val id = connection.executeReturnKey(query) {
            setParams {
                setString(1, oppgave.saksnummer)
                setUUID(2, oppgave.behandlingRef)
                setLong(3, oppgave.journalpostId)
                setString(4, oppgave.enhet)
                setString(5, oppgave.oppfølgingsenhet)
                setLocalDateTime(6, oppgave.behandlingOpprettet)
                setString(7, oppgave.avklaringsbehovKode)
                setString(8, oppgave.status.name)
                setString(9, oppgave.behandlingstype.name)
                setLocalDate(10, oppgave.påVentTil)
                setString(11, oppgave.påVentÅrsak)
                setString(12, oppgave.opprettetAv)
                setLocalDateTime(13, oppgave.opprettetTidspunkt)
                setString(14, oppgave.personIdent)
                setString(15, oppgave.veilederArbeid)
                setString(16, oppgave.veilederSykdom)
                setArray(17, oppgave.vurderingsbehov)
                setString(18, oppgave.venteBegrunnelse)
                setString(19, oppgave.påVentÅrsak)
                setString(20, oppgave.venteBegrunnelse)
                setBoolean(21, oppgave.harFortroligAdresse)
                setBoolean(22, oppgave.harUlesteDokumenter)
                setEnumName(23, oppgave.returInformasjon?.status)
                setString(24, oppgave.returInformasjon?.begrunnelse)
                setArray(25, oppgave.returInformasjon?.årsaker?.map { it.name } ?: emptyList())
                setString(26, oppgave.returInformasjon?.endretAv)
                setString(27, oppgave.årsakTilOpprettelse)
                setBoolean(28, oppgave.erSkjermet)
                setBoolean(29, oppgave.forespørselSendtTilBehandler != null)
                setLocalDate(30, oppgave.forespørselSendtTilBehandler?.påminnelseDato)
                setBoolean(31, oppgave.forespørselSendtTilBehandler?.påminnelseAvbrutt)
            }
        }
        return OppgaveId(id, 0L)
    }

    fun hentAktivOppgave(behandlingReferanse: BehandlingReferanse): Oppgave? {
        val oppgaverForIdQuery = """
            SELECT 
                $alleOppgaveFelt
            FROM 
                OPPGAVE 
            WHERE 
                BEHANDLING_REF = ?
            AND STATUS = 'OPPRETTET'
            ORDER BY OPPRETTET_TIDSPUNKT DESC
        """.trimIndent()

        return connection.queryFirstOrNull(oppgaverForIdQuery) {
            setParams {
                setUUID(1, behandlingReferanse.referanse)
            }
            setRowMapper { row ->
                val tilbakekreving = getTilbakekreving(row, connection)
                oppgaveMapper(row, tilbakekreving)
            }
        }
    }

    fun hentOppgaverForIdent(ident: String): List<Oppgave> {
        val oppgaverForIdQuery = """
            SELECT 
                $alleOppgaveFelt
            FROM 
                OPPGAVE 
            WHERE 
                PERSON_IDENT = ?
            ORDER BY OPPRETTET_TIDSPUNKT DESC
        """.trimIndent()

        return connection.queryList(oppgaverForIdQuery) {
            setParams {
                setString(1, ident)
            }
            setRowMapper { row ->
                val tilbakekreving = getTilbakekreving(row, connection)
                oppgaveMapper(row, tilbakekreving)
            }
        }
    }

    fun hentOppgave(oppgaveId: Long): Oppgave {
        val oppgaverForIdQuery = """
            SELECT 
                $alleOppgaveFelt
            FROM 
                OPPGAVE 
            WHERE 
                ID = ?
        """.trimIndent()

        return connection.queryFirst(oppgaverForIdQuery) {
            setParams {
                setLong(1, oppgaveId)
            }
            setRowMapper { row ->
                val tilbakekreving = getTilbakekreving(row, connection)
                oppgaveMapper(row, tilbakekreving)
            }
        }
    }

    fun hentOppgaver(referanse: UUID): List<Oppgave> {
        val oppgaverForReferanseQuery = """
        SELECT 
            $alleOppgaveFelt
        FROM 
            OPPGAVE 
        WHERE 
            BEHANDLING_REF = ?
    """.trimIndent()

        return connection.queryList(oppgaverForReferanseQuery) {
            setParams {
                setUUID(1, referanse)
            }
            setRowMapper { row ->
                val tilbakekreving = getTilbakekreving(row, connection)
                oppgaveMapper(row, tilbakekreving)
            }
        }
    }

    fun oppdaterPåminnelse(
        referanse: UUID,
        påminnelseDato: LocalDate?,
        påminnelseAvbrutt: Boolean?,
    ): Boolean {
        val oppgave = hentAktivOppgave(BehandlingReferanse(referanse)) ?: return false
        val query = """
            UPDATE OPPGAVE
            SET
                FORESPORSEL_PAAMINNELSE_DATO = CASE WHEN ? = FALSE THEN FORESPORSEL_PAAMINNELSE_DATO ELSE ? END,
                FORESPORSEL_PAAMINNELSE_AVBRUTT = ?,
                ENDRET_AV = ?,
                ENDRET_TIDSPUNKT = CURRENT_TIMESTAMP,
                VERSJON = VERSJON + 1
            WHERE ID = ? AND VERSJON = ? AND STATUS = 'OPPRETTET'
        """.trimIndent()

        connection.execute(query) {
            setParams {
                setBoolean(1, påminnelseAvbrutt)
                setLocalDate(2, påminnelseDato)
                setBoolean(3, påminnelseAvbrutt)
                setString(4, KELVIN)
                setLong(5, oppgave.id)
                setLong(6, oppgave.versjon)
            }
            setResultValidator {
                require(it == 1) {
                    "Påminnelsen ble ikke oppdatert. Oppgaven kan ha blitt endret eller avsluttet."
                }
            }
        }
        return true
    }

    fun hentAktiveOppgaverPåSak(saksnummer: String): List<Oppgave> {
        val oppgaverForSakQuery = """
        SELECT 
            $alleOppgaveFelt
        FROM 
            OPPGAVE 
        WHERE 
            SAKSNUMMER = ?
            AND STATUS = 'OPPRETTET'
    """.trimIndent()

        return connection.queryList(oppgaverForSakQuery) {
            setParams {
                setString(1, saksnummer)
            }
            setRowMapper { row ->
                oppgaveMapper(row, null)
            }
        }
    }

    fun oppdatereOppgave(
        oppgaveId: OppgaveId,
        endretAvIdent: String,
        personIdent: String?,
        enhet: String,
        påVentTil: LocalDate?,
        påVentÅrsak: String?,
        påVentBegrunnelse: String?,
        oppfølgingsenhet: String?,
        veilederArbeid: String?,
        veilederSykdom: String?,
        vurderingsbehov: List<String>,
        harFortroligAdresse: Boolean? = false,
        erSkjermet: Boolean,
        harUlesteDokumenter: Boolean? = false,
        returInformasjon: ReturInfo?,
        utløptVentefrist: LocalDate? = null,
        forrigeKvalitetssikrerIdent: String? = null,
        forrigeKvalitetssikrerNavn: String? = null,
        forespørselSendtTilBehandler: ForespørselSendtTilBehandler? = null,
    ) {
        val query = """
            UPDATE 
                OPPGAVE 
            SET 
                STATUS = 'OPPRETTET', 
                ENDRET_AV = ?,
                ENDRET_TIDSPUNKT = CURRENT_TIMESTAMP,
                ENHET = ?,
                OPPFOLGINGSENHET = ?,
                PAA_VENT_TIL = ?,
                PAA_VENT_AARSAK= ?,
                VENTE_BEGRUNNELSE = ?,
                SISTE_PAA_VENT_AARSAK   = COALESCE(?, SISTE_PAA_VENT_AARSAK),
                SISTE_VENTE_BEGRUNNELSE = COALESCE(?, SISTE_VENTE_BEGRUNNELSE),
                PERSON_IDENT = ?,
                VEILEDER_ARBEID = ?,
                VEILEDER_SYKDOM = ?,
                AARSAKER_TIL_BEHANDLING = ?,
                FORTROLIG_ADRESSE = ?,
                ULESTE_DOKUMENTER = ?,
                RETUR_AARSAK = ?,
                retur_returnert_av = ?,
                retur_aarsaker = ?,
                RETUR_BEGRUNNELSE = ?,
                ER_SKJERMET = ?,
                UTLOEPT_VENTEFRIST = ?,
                FORRIGE_KVALITETSSIKRER_IDENT = ?,
                FORRIGE_KVALITETSSIKRER_NAVN = ?,
                FORESPORSEL_SENDT_TIL_BEHANDLER = ?,
                FORESPORSEL_PAAMINNELSE_DATO = ?,
                FORESPORSEL_PAAMINNELSE_AVBRUTT = ?,
                VERSJON = VERSJON + 1
            WHERE 
                ID = ? AND
                VERSJON = ?
                
        """.trimIndent()
        connection.execute(query) {
            setParams {
                setString(1, endretAvIdent)
                setString(2, enhet)
                setString(3, oppfølgingsenhet)
                setLocalDate(4, påVentTil)
                setString(5, påVentÅrsak)
                setString(6, påVentBegrunnelse)
                setString(7, påVentÅrsak)
                setString(8, påVentBegrunnelse)
                setString(9, personIdent)
                setString(10, veilederArbeid)
                setString(11, veilederSykdom)
                setArray(12, vurderingsbehov)
                setBoolean(13, harFortroligAdresse)
                setBoolean(14, harUlesteDokumenter)
                setEnumName(15, returInformasjon?.status)
                setString(16, returInformasjon?.endretAv)
                setArray(17, returInformasjon?.årsaker?.map { it.name } ?: emptyList())
                setString(18, returInformasjon?.begrunnelse)
                setBoolean(19, erSkjermet)
                setLocalDate(20, utløptVentefrist)
                setString(21, forrigeKvalitetssikrerIdent)
                setString(22, forrigeKvalitetssikrerNavn)
                setBoolean(23, forespørselSendtTilBehandler != null)
                setLocalDate(24, forespørselSendtTilBehandler?.påminnelseDato)
                setBoolean(25, forespørselSendtTilBehandler?.påminnelseAvbrutt)
                setLong(26, oppgaveId.id)
                setLong(27, oppgaveId.versjon)
            }
            setResultValidator { require(it == 1) { "Prøvde å oppdatere én oppgave, men fant $it oppgaver. Oppgave: $oppgaveId" } }
        }
    }

    fun avsluttOppgave(oppgaveId: OppgaveId, ident: String) {
        val query = """
            UPDATE 
                OPPGAVE 
            SET 
                STATUS = 'AVSLUTTET', 
                ENDRET_AV = ?,
                ENDRET_TIDSPUNKT = CURRENT_TIMESTAMP,
                RESERVERT_AV = NULL,
                RESERVERT_TIDSPUNKT = NULL,
                RESERVERT_AV_NAVN = NULL,
                UTLOEPT_VENTEFRIST = NULL,
                VERSJON = VERSJON + 1
            WHERE 
                ID = ? AND
                STATUS != 'AVSLUTTET' AND
                VERSJON = ?
        """.trimIndent()
        connection.execute(query) {
            setParams {
                setString(1, ident)
                setLong(2, oppgaveId.id)
                setLong(3, oppgaveId.versjon)
            }
        }
    }

    fun avreserverOppgave(oppgaveId: OppgaveId, ident: String) {
        val query = """
            UPDATE 
                OPPGAVE 
            SET 
                RESERVERT_AV = NULL, 
                RESERVERT_TIDSPUNKT = NULL,
                RESERVERT_AV_NAVN = NULL,
                ENDRET_AV = ?,
                ENDRET_TIDSPUNKT = CURRENT_TIMESTAMP,
                VERSJON = VERSJON + 1
            WHERE 
                ID = ? AND 
                STATUS != 'AVSLUTTET' AND
                VERSJON = ?
        """.trimIndent()
        connection.execute(query) {
            setParams {
                setString(1, ident)
                setLong(2, oppgaveId.id)
                setLong(3, oppgaveId.versjon)
            }
            setResultValidator { require(it == 1) { "Prøvde å avreservere én oppgave, men fant $it oppgaver. Oppgave: $oppgaveId" } }
        }
    }

    fun settFortroligAdresse(oppgaveId: OppgaveId, harFortroligAdresse: Boolean) {
        val query = """
            UPDATE 
                OPPGAVE 
            SET 
                FORTROLIG_ADRESSE = ?,
                VERSJON = VERSJON + 1
            WHERE 
                ID = ? AND
                STATUS != 'AVSLUTTET' AND
                VERSJON = ?
        """.trimIndent()

        connection.execute(query) {
            setParams {
                setBoolean(1, harFortroligAdresse)
                setLong(2, oppgaveId.id)
                setLong(3, oppgaveId.versjon)
            }
            setResultValidator { require(it == 1) { "Prøvde å oppdatere fortrolig adresse for én oppgave, men fant $it oppgaver. Oppgave: $oppgaveId" } }
        }
    }

    fun settUlesteDokumenter(oppgaveId: OppgaveId, harUlesteDokumenter: Boolean) {
        val query = """
            UPDATE 
                OPPGAVE 
            SET 
                ULESTE_DOKUMENTER = ?,
                VERSJON = VERSJON + 1
            WHERE 
                ID = ? AND
                STATUS != 'AVSLUTTET' AND
                VERSJON = ?
        """.trimIndent()

        connection.execute(query) {
            setParams {
                setBoolean(1, harUlesteDokumenter)
                setLong(2, oppgaveId.id)
                setLong(3, oppgaveId.versjon)
            }
            setResultValidator { require(it == 1) { "Prøvde å oppdatere uleste dokumenter-feltet for én oppgave, men fant $it oppgaver. Oppgave: $oppgaveId" } }
        }
    }

    enum class Rekkefølge { asc, desc }

    private fun utvidetFilterQuery(utvidetFilter: UtvidetOppgavelisteFilter): String {
        val sb = StringBuilder()

        if (utvidetFilter.årsaker.isNotEmpty()) {
            val stringListeÅrsaker =
                utvidetFilter.årsaker.joinToString(prefix = "('{", postfix = "}')", separator = ", ") { it }
            sb.append(" AND AARSAKER_TIL_BEHANDLING && $stringListeÅrsaker")
        }

        if (utvidetFilter.saksbehandlere.isNotEmpty()) {
            val stringListeSaksbehandlere =
                utvidetFilter.saksbehandlere
                    .joinToString(prefix = "(", postfix = ")", separator = ", ") { "'$it'" }
            sb.append(" AND RESERVERT_AV IN $stringListeSaksbehandlere")
        }

        if (utvidetFilter.beløpMindreEnn != null) {
            sb.append(" AND (t.belop <= ${utvidetFilter.beløpMindreEnn})")
        }

        if (utvidetFilter.beløpMerEnn != null) {
            sb.append(" AND (t.belop >= ${utvidetFilter.beløpMerEnn})")
        }

        val returStatuserNotEmpty = utvidetFilter.returStatuser.isNotEmpty()
        val påVent = utvidetFilter.påVent == true

        if (påVent) {
            if (returStatuserNotEmpty) {
                val stringListeReturStatuser = utvidetFilter.returStatuser
                    .joinToString(prefix = "(", postfix = ")", separator = ", ") { "'$it'" }
                sb.append(" AND (RETUR_AARSAK IN $stringListeReturStatuser OR PAA_VENT_AARSAK IS NOT NULL)")
            } else {
                sb.append(" AND PAA_VENT_AARSAK IS NOT NULL")
            }
        } else if (returStatuserNotEmpty) {
            val stringListeReturStatuser =
                utvidetFilter.returStatuser.joinToString(prefix = "(", postfix = ")", separator = ", ") { "'$it'" }
            sb.append(" AND RETUR_AARSAK IN $stringListeReturStatuser")
        }

        if (utvidetFilter.ventefristUtløpt == true) {
            sb.append(" AND UTLOEPT_VENTEFRIST IS NOT NULL")
        }

        if (utvidetFilter.fom != null) {
            sb.append(" AND BEHANDLING_OPPRETTET >= '${utvidetFilter.fom}'")
        }

        if (utvidetFilter.tom != null) {
            sb.append(" AND BEHANDLING_OPPRETTET <= '${utvidetFilter.tom}'")
        }

        if (utvidetFilter.markertHaster == true) {
            sb.append(" AND ${behandlingHarAktivMarkeringClause("('${MarkeringForBehandling.HASTER}')")}")
        }

        if (utvidetFilter.klarTilBehandling == true) {
            sb.append(" AND ${behandlingHarAktivMarkeringClause("('${MarkeringForBehandling.KLAR_TIL_BEHANDLING}')")}")
        }

        return sb.toString()
    }

    fun finnOppgaver(
        filter: Filter,
        rekkefølge: OppgaveSorteringRekkefølge = OppgaveSorteringRekkefølge.ASC,
        paging: Paging? = null,
        kunLedigeOppgaver: Boolean? = true,
        utvidetFilter: UtvidetOppgavelisteFilter? = null,
        sortBy: OppgaveSorteringFelt? = null,
        enheterMedNavn: Map<String, String> = emptyMap(),
        hastemarkeringerFørst: Boolean
    ): FinnOppgaverDto {
        val offset = if (paging != null) {
            (paging.side - 1) * paging.antallPerSide
        } else {
            0
        }
        val limit = paging?.antallPerSide ?: 50
        val kunLedigeQuery =
            if (kunLedigeOppgaver == true) "AND RESERVERT_AV IS NULL AND PAA_VENT_TIL IS NULL" else ""
        val utvidetFilterQuery = if (utvidetFilter != null) utvidetFilterQuery(utvidetFilter) else ""
        val sortering = oppgaveSorteringQuery(
            sortBy ?: OppgaveSorteringFelt.BEHANDLING_OPPRETTET,
        )
        val sorteringsRekkefølge = oppgaveRekkefølge(rekkefølge)
        val nullhåndtering = oppgaveNullhåndtering(sortBy)
        val orderBy = if (hastemarkeringerFørst) {
            "ORDER BY CASE WHEN ${behandlingHarAktivMarkeringClause("('${MarkeringForBehandling.HASTER}')")} THEN 0 ELSE 1 END, $sortering $sorteringsRekkefølge$nullhåndtering"
        } else {
            "ORDER BY $sortering $sorteringsRekkefølge$nullhåndtering"
        }

        // COUNT(*) OVER() beregnes som et vindusfunksjonskall før OFFSET/FETCH, så vi slipper en ekstra spørring
        val hentNesteOppgaveQuery = """
            SELECT OPPGAVE.*, sao.enhet_forrige_oppgave as ENHET_FORRIGE_OPPGAVE, COUNT(*) OVER() AS total_count
            FROM 
                OPPGAVE
            LEFT JOIN TILBAKEKREVING_OPPGAVE_VAR t on OPPGAVE.ID = t.OPPGAVE_ID
            LEFT JOIN LATERAL (
                SELECT enhet as enhet_forrige_oppgave
                FROM OPPGAVE sao_inner
                WHERE sao_inner.behandling_ref = OPPGAVE.behandling_ref
                  AND sao_inner.status = 'AVSLUTTET'
                ORDER BY sao_inner.endret_tidspunkt DESC
                LIMIT 1
            ) sao ON true
            WHERE 
                ${filter.whereClause()} OPPGAVE.STATUS != 'AVSLUTTET' $utvidetFilterQuery $kunLedigeQuery
            
            $orderBy
            OFFSET $offset ROWS FETCH NEXT $limit ROWS ONLY
        """.trimIndent()

        val resultat = connection.queryList(hentNesteOppgaveQuery) {
            setRowMapper { row ->
                val tilbakekreving = getTilbakekreving(row, connection)
                val enhetNrForrigeOppgave = try {
                    row.getStringOrNull("ENHET_FORRIGE_OPPGAVE")
                } catch (_: Exception) {
                    null
                }
                Pair(
                    oppgaveMapper(row, tilbakekreving, enhetNrForrigeOppgave, enheterMedNavn),
                    row.getInt("total_count")
                )
            }
        }

        val oppgaver = resultat.map { it.first }
        val alleOppgaverCount = resultat.firstOrNull()?.second ?: 0
        val gjenstaaendeOppgaverAntall = maxOf(0, alleOppgaverCount - (offset + oppgaver.size))

        return FinnOppgaverDto(oppgaver, gjenstaaendeOppgaverAntall, alleOppgaverCount)
    }


    data class IdentMedOppgaveId(val ident: String, val oppgaveId: Long, val versjon: Long)
    data class FinnOppgaverDto(val oppgaver: List<Oppgave>, val antallGjenstaaende: Int, val antallTotalt: Int)

    fun finnÅpneOppgaverIkkeVikafossen(): List<IdentMedOppgaveId> {
        val query = """
            SELECT 
                PERSON_IDENT, ID, VERSJON
            FROM 
                OPPGAVE 
            WHERE 
                ENHET != '2103'
                AND STATUS != 'AVSLUTTET'
        """.trimIndent()

        return connection.queryList(query) {
            setRowMapper { row ->
                IdentMedOppgaveId(row.getString("PERSON_IDENT"), row.getLong("ID"), row.getLong("VERSJON"))
            }
        }
    }

    fun finnÅpneOppgaverSomErReservert(): List<IdentMedOppgaveId> {
        val query = """
            SELECT 
                RESERVERT_AV, ID, VERSJON
            FROM 
                OPPGAVE 
            WHERE 
                STATUS != 'AVSLUTTET'
            AND 
                RESERVERT_AV IS NOT NULL
        """.trimIndent()

        return connection.queryList(query) {
            setRowMapper { row ->
                IdentMedOppgaveId(row.getString("RESERVERT_AV"), row.getLong("ID"), row.getLong("VERSJON"))
            }
        }
    }

    fun oppdaterOppgaveEnhetOgFjernReservasjonBatch(oppgaveIds: List<Long>, enhet: String): Int {
        require(oppgaveIds.isNotEmpty()) { "Må ha minst en oppgave å oppdatere" }
        val query = """
            UPDATE 
                OPPGAVE 
            SET 
                ENHET = ?,
                RESERVERT_AV = NULL, 
                RESERVERT_TIDSPUNKT = NULL,
                RESERVERT_AV_NAVN = NULL,
                ENDRET_AV = ?,
                ENDRET_TIDSPUNKT = CURRENT_TIMESTAMP,
                VERSJON = VERSJON + 1
            WHERE 
                ID IN (${oppgaveIds.joinToString(",")})
        """.trimIndent()

        return connection.executeReturnUpdated(query) {
            setParams {
                setString(1, enhet)
                setString(
                    2,
                    KELVIN
                ) // TODO: Kan øke kolonnestørrelse for å få plass til jobbtype hvis det er interessant
            }
        }
    }

    fun finnOppgaverGittSaksnummer(saksnummer: String): List<Oppgave> {
        val hentOppgaverGittSaksnummerQuery = """
            SELECT 
                   $alleOppgaveFelt
            FROM 
                OPPGAVE 
            WHERE 
                UPPER(SAKSNUMMER) = ? AND STATUS != 'AVSLUTTET'
            ORDER BY BEHANDLING_OPPRETTET
        """.trimIndent()

        return connection.queryList(hentOppgaverGittSaksnummerQuery) {
            setParams {
                setString(1, saksnummer.uppercase())
            }
            setRowMapper { row ->
                val tilbakekreving = getTilbakekreving(row, connection)
                oppgaveMapper(row, tilbakekreving)
            }
        }
    }

    fun finnÅpneOppgaverGittPersonident(personIdent: String): List<Oppgave> {
        val hentOppgaverGittPersonidentQuery = """
            SELECT 
                   $alleOppgaveFelt
            FROM 
                OPPGAVE 
            WHERE 
                PERSON_IDENT = ? AND STATUS != 'AVSLUTTET'
            ORDER BY BEHANDLING_OPPRETTET, opprettet_tidspunkt
        """.trimIndent()

        return connection.queryList(hentOppgaverGittPersonidentQuery) {
            setParams {
                setString(1, personIdent)
            }
            setRowMapper { row ->
                val tilbakekreving = getTilbakekreving(row, connection)
                oppgaveMapper(row, tilbakekreving)
            }
        }
    }

    fun reserverOppgave(
        oppgaveId: OppgaveId,
        endretAvIdent: String,
        reservertAvIdent: String,
        reservertAvNavn: String?
    ) {
        require(reservertAvIdent != KELVIN) { "kan ikke reservere oppgave til KELVIN" }
        val updaterOppgaveReservasjonQuery = """
            UPDATE 
                OPPGAVE 
            SET 
                RESERVERT_AV = ?,
                RESERVERT_AV_NAVN = ?,
                RESERVERT_TIDSPUNKT = CURRENT_TIMESTAMP,
                ENDRET_AV = ?,
                ENDRET_TIDSPUNKT = CURRENT_TIMESTAMP,
                VERSJON = VERSJON + 1
            WHERE 
                ID = ? AND
                STATUS != 'AVSLUTTET' AND
                VERSJON = ?
        """.trimIndent()

        connection.execute(updaterOppgaveReservasjonQuery) {
            setParams {
                setString(1, reservertAvIdent)
                setString(2, reservertAvNavn)
                setString(3, endretAvIdent)
                setLong(4, oppgaveId.id)
                setLong(5, oppgaveId.versjon)
            }
            setResultValidator { endredeRader ->
                require(endredeRader <= 1) { "Prøvde å reservere én oppgave, men fant $endredeRader oppgaver. Oppgave: $oppgaveId" }

                if (endredeRader == 0) {
                    val lagretOppgave = hentOppgave(oppgaveId.id)
                    if (lagretOppgave.reservertAv == reservertAvIdent && lagretOppgave.endretAv == endretAvIdent) {
                        /* Noop / idempotent oppførsel. Oppgaven er allerede reservert riktig. Kanskje vi fikk samme request to
                         * ganger på grunn av at bruker klikket to ganger raskt etter hverandre fordi vi har treghet i systemet?
                         */
                    } else {
                        throw FeilVersjonException(oppgaveId, lagretOppgave.versjon)
                    }
                }
            }
        }
    }

    fun hentMineOppgaver(
        ident: String,
        kunPåVent: Boolean = false,
        sortBy: OppgaveSorteringFelt? = null,
        sortOrder: OppgaveSorteringRekkefølge? = null
    ): List<Oppgave> {
        val kunPåVentQuery = if (kunPåVent) " AND PAA_VENT_TIL IS NOT NULL" else ""
        val sortering = oppgaveSorteringQuery(
            sortBy ?: OppgaveSorteringFelt.BEHANDLING_OPPRETTET,
        )
        val sorteringRekkefølge = oppgaveRekkefølge(sortOrder ?: OppgaveSorteringRekkefølge.ASC)
        val nullhåndtering = oppgaveNullhåndtering(sortBy)

        val query = """
            SELECT $alleOppgaveFelt
            FROM OPPGAVE
            LEFT JOIN TILBAKEKREVING_OPPGAVE_VAR t on OPPGAVE.ID = t.OPPGAVE_ID
            WHERE RESERVERT_AV = ?
              AND STATUS != 'AVSLUTTET' $kunPåVentQuery
            ORDER BY $sortering $sorteringRekkefølge$nullhåndtering
        """.trimIndent()

        return connection.queryList(query) {
            setParams {
                setString(1, ident)
            }
            setRowMapper { row ->
                val tilbakekreving = getTilbakekreving(row, connection)
                oppgaveMapper(row, tilbakekreving)
            }
        }
    }


    internal fun hentOppgaverIkkeEndret(
        antallUker: Long,
        kunUreserverte: Boolean,
        nå: LocalDateTime = LocalDateTime.now(),
    ): List<OppgaveIkkeEndretDto> {
        val reserveringsfilter = if (kunUreserverte) "AND RESERVERT_AV IS NULL" else ""
        val query = """
            SELECT ID, BEHANDLING_REF, SAKSNUMMER, AVKLARINGSBEHOV_TYPE,
                   COALESCE(OPPFOLGINGSENHET, ENHET) AS ENHET_FOR_KO,
                   OPPRETTET_TIDSPUNKT, ENDRET_TIDSPUNKT
            FROM OPPGAVE
            WHERE STATUS != 'AVSLUTTET'
              $reserveringsfilter
              AND (
                  PAA_VENT_TIL IS NULL
                  OR (
                      BEHANDLINGSTYPE = ?
                      AND PAA_VENT_TIL <= ?
                      AND UTLOEPT_VENTEFRIST IS NULL
                  )
              )
              AND COALESCE(ENDRET_TIDSPUNKT, OPPRETTET_TIDSPUNKT) < ?
              AND COALESCE(OPPFOLGINGSENHET, ENHET) <> ALL(?::text[])
        """.trimIndent()

        return connection.queryList(query) {
            setParams {
                setString(1, Behandlingstype.TILBAKEKREVING.name)
                setLocalDate(2, nå.toLocalDate())
                setLocalDateTime(3, nå.minusWeeks(antallUker))
                setArray(4, NAY_ENHETER.map { it.kode })
            }
            setRowMapper { row ->
                OppgaveIkkeEndretDto(
                    oppgaveId = row.getLong("ID"),
                    behandlingRef = row.getUUID("BEHANDLING_REF"),
                    saksnummer = row.getStringOrNull("SAKSNUMMER"),
                    avklaringsbehovKode = row.getString("AVKLARINGSBEHOV_TYPE"),
                    enhetForKø = row.getString("ENHET_FOR_KO"),
                    opprettetTidspunkt = row.getLocalDateTime("OPPRETTET_TIDSPUNKT"),
                    endretTidspunkt = row.getLocalDateTimeOrNull("ENDRET_TIDSPUNKT"),
                )
            }
        }
    }

    fun hentAlleÅpneOppgaver(): List<Oppgave> {
        val query = """
            SELECT 
                $alleOppgaveFelt
            FROM
                OPPGAVE    
            WHERE
                STATUS != 'AVSLUTTET'
        """.trimIndent()

        return connection.queryList(query) {
            setRowMapper { row ->
                val tilbakekreving = getTilbakekreving(row, connection)
                oppgaveMapper(row, tilbakekreving)
            }
        }
    }

    /**
     * Hent åpen oppgave på behandling
     */
    fun hentÅpneOppgaver(behandlingsReferanse: UUID): OppgaveId? {
        val oppgaverForReferanseQuery = """
            SELECT 
                ID, VERSJON
            FROM 
                OPPGAVE 
            WHERE 
                BEHANDLING_REF = ? AND
                STATUS != 'AVSLUTTET'
        """.trimIndent()

        val oppgaver = connection.queryList(oppgaverForReferanseQuery) {
            setParams {
                setUUID(1, behandlingsReferanse)
            }
            setRowMapper { row ->
                OppgaveId(row.getLong("ID"), row.getLong("VERSJON"))
            }
        }
        if (oppgaver.size != 1) {
            log.error("Hent oppgave skal alltid returnere 1 oppgave. Kall med behandlingsreferanse $behandlingsReferanse fant ${oppgaver.size} oppgaver.")
        }
        return oppgaver.firstOrNull()
    }

    fun hentSisteOppfølgingsenhetForPersonIdent(
        ident: String,
    ): String? {
        val query = """
            SELECT OPPFOLGINGSENHET
            FROM OPPGAVE
            WHERE PERSON_IDENT = ?
              AND OPPFOLGINGSENHET IS NOT NULL
            ORDER BY BEHANDLING_OPPRETTET DESC, OPPRETTET_TIDSPUNKT DESC
            LIMIT 1
        """.trimIndent()

        return connection.queryFirstOrNull(query) {
            setParams {
                setString(1, ident)
            }
            setRowMapper { row ->
                row.getString("OPPFOLGINGSENHET")
            }
        }
    }

    fun hentSisteEndretAvSaksbehandler(bruker: Bruker): List<SakOgAvklaringsbehov> {
        val query = """
            SELECT saksnummer, avklaringsbehov_type, endret_tidspunkt
            FROM (
                SELECT DISTINCT ON (o.saksnummer) o.saksnummer, o.avklaringsbehov_type, oh.endret_tidspunkt
                FROM oppgave o
                    INNER JOIN oppgave_historikk oh ON o.id = oh.oppgave_id
                WHERE oh.endret_av = ?
                    AND saksnummer IS NOT NULL
                ORDER BY o.saksnummer, oh.endret_tidspunkt DESC
            ) historikk
            ORDER BY endret_tidspunkt DESC
            LIMIT 15
        """.trimIndent()

        return connection.queryList(query) {
            setParams {
                setString(1, bruker.ident)
            }
            setRowMapper { row ->
                SakOgAvklaringsbehov(
                    saksnummer = row.getString("saksnummer"),
                    avklaringsbehovKode = row.getString("avklaringsbehov_type")
                )
            }
        }
    }

    private fun Filter.whereClause(): String {
        val sb = StringBuilder()

        // Avklaringsbehov
        if (avklaringsbehovKoder.isNotEmpty()) {
            val stringListeAvklaringsbehovKoder =
                avklaringsbehovKoder.joinToString(prefix = "(", postfix = ")", separator = ", ") { "'$it'" }
            sb.append("AVKLARINGSBEHOV_TYPE IN $stringListeAvklaringsbehovKoder AND ")
        }
        // Behandlingstyper
        if (behandlingstyper.isNotEmpty()) {
            val stringListeAvBehandlingstyper =
                behandlingstyper.joinToString(prefix = "(", postfix = ")", separator = ", ") { "'${it.name}'" }
            sb.append("BEHANDLINGSTYPE in $stringListeAvBehandlingstyper AND ")
        }

        // Markeringer - inkluder
        if (inkluderteMarkeringer.isNotEmpty()) {
            val stringListeAvMarkeringer =
                inkluderteMarkeringer.joinToString(prefix = "(", postfix = ")", separator = ", ") { "'${it.name}'" }
            sb.append("${behandlingHarAktivMarkeringClause(stringListeAvMarkeringer)} AND ")
        }

        // Markeringer - ekskluder
        if (ekskluderteMarkeringer.isNotEmpty()) {
            val stringListeAvMarkeringer =
                ekskluderteMarkeringer.joinToString(prefix = "(", postfix = ")", separator = ", ") { "'${it.name}'" }
            sb.append("NOT ${behandlingHarAktivMarkeringClause(stringListeAvMarkeringer)} AND ")
        }

        // Sykepenger
        if (kunMedGjenståendeSykedager) {
            sb.append(
                "EXISTS (SELECT 1 FROM GJENSTAENDE_SYKEDAGER gs " +
                    "WHERE gs.behandling_ref = OPPGAVE.behandling_ref " +
                    "AND gs.grunnlag != '${GjenståendeSykedagerGrunnlag.INGEN_SYKEPENGER_SISTE_26_UKER.name}') AND "
            )
        }

        // Behandling opprettet (fra og med / til og med)
        if (behandlingOpprettetFom != null) {
            sb.append("BEHANDLING_OPPRETTET >= '$behandlingOpprettetFom' AND ")
        }
        if (behandlingOpprettetTom != null) {
            sb.append("BEHANDLING_OPPRETTET < '${behandlingOpprettetTom.plusDays(1)}' AND ")
        }

        // Ny sak etter opphør i Arena: førstegangsbehandlinger der ny sak er kant i kant med Arena-saken,
        // eller der krav fra og med-dato er maks 30 dager etter Arena-maksdato
        if (kunNySakEtterOpphør) {
            sb.append(
                "BEHANDLINGSTYPE = '${Behandlingstype.FØRSTEGANGSBEHANDLING.name}' AND " +
                    "EXISTS (SELECT 1 FROM NY_SAK_ETTER_OPPHOR_ARENA n " +
                    "WHERE n.behandling_ref = OPPGAVE.behandling_ref " +
                    "AND (n.er_kant_i_kant OR n.krav_fradato <= n.maksdato + 30)) AND "
            )
        }

        // Enheter
        if (enheter.isNotEmpty()) {
            val stringListeEnheter = enheter.joinToString(prefix = "(", postfix = ")", separator = ", ") { "'$it'" }
            sb.append("(OPPFOLGINGSENHET IN $stringListeEnheter OR (OPPFOLGINGSENHET IS NULL AND ENHET IN $stringListeEnheter)) AND ")
        }

        // Veileder
        if (veileder != null) {
            sb.append("(VEILEDER_ARBEID = '$veileder' OR ")
            sb.append("VEILEDER_SYKDOM = '$veileder') AND ")
        }

        return sb.toString()
    }

    private fun oppgaveMapper(
        row: Row,
        tilbakekrevingVars: TilbakekrevingsVars?,
        enhetNrForrigeOppgave: String? = null,
        enheterMedNavn: Map<String, String> = emptyMap()
    ): Oppgave {
        val enhetForrigeOppgave = enhetNrForrigeOppgave?.let { enhetNr ->
            EnhetInfo(enhetNr = enhetNr, navn = enheterMedNavn[enhetNr] ?: enhetNr)
        }

        val standardOppgave = Oppgave(
            id = row.getLong("ID"),
            personIdent = row.getString("PERSON_IDENT"),
            saksnummer = row.getStringOrNull("SAKSNUMMER"),
            behandlingRef = row.getUUID("BEHANDLING_REF"),
            journalpostId = row.getLongOrNull("JOURNALPOST_ID"),
            enhet = row.getString("ENHET"),
            enhetForrigeOppgave = enhetForrigeOppgave,
            oppfølgingsenhet = row.getStringOrNull("OPPFOLGINGSENHET"),
            veilederArbeid = row.getStringOrNull("VEILEDER_ARBEID"),
            veilederSykdom = row.getStringOrNull("VEILEDER_SYKDOM"),
            behandlingOpprettet = row.getLocalDateTime("BEHANDLING_OPPRETTET"),
            avklaringsbehovKode = row.getString("AVKLARINGSBEHOV_TYPE"),
            status = Status.valueOf(row.getString("STATUS")),
            behandlingstype = Behandlingstype.valueOf(row.getString("BEHANDLINGSTYPE")),
            påVentTil = row.getLocalDateOrNull("PAA_VENT_TIL"),
            påVentÅrsak = row.getStringOrNull("PAA_VENT_AARSAK"),
            venteBegrunnelse = row.getStringOrNull("VENTE_BEGRUNNELSE"),
            forrigePåVentÅrsak = row.getStringOrNull("SISTE_PAA_VENT_AARSAK"),
            forrigeVenteBegrunnelse = row.getStringOrNull("SISTE_VENTE_BEGRUNNELSE"),
            vurderingsbehov = row.getArray("AARSAKER_TIL_BEHANDLING", String::class),
            reservertAv = row.getStringOrNull("RESERVERT_AV"),
            reservertAvNavn = row.getStringOrNull("RESERVERT_AV_NAVN"),
            reservertTidspunkt = row.getLocalDateTimeOrNull("RESERVERT_TIDSPUNKT"),
            opprettetAv = row.getString("OPPRETTET_AV"),
            opprettetTidspunkt = row.getLocalDateTime("OPPRETTET_TIDSPUNKT"),
            endretAv = row.getStringOrNull("ENDRET_AV"),
            endretTidspunkt = row.getLocalDateTimeOrNull("ENDRET_TIDSPUNKT"),
            versjon = row.getLong("VERSJON"),
            harFortroligAdresse = row.getBoolean("FORTROLIG_ADRESSE"),
            erSkjermet = row.getBoolean("ER_SKJERMET"),
            harUlesteDokumenter = row.getBoolean("ULESTE_DOKUMENTER"),
            årsakTilOpprettelse = row.getStringOrNull("AARSAK_TIL_OPPRETTELSE"),
            utløptVentefrist = row.getLocalDateOrNull("UTLOEPT_VENTEFRIST"),
            returInformasjon = row.getEnumOrNull<ReturStatus>("RETUR_AARSAK")?.let {
                ReturInfo(
                    status = it,
                    årsaker = row.getArray("RETUR_AARSAKER", String::class)
                        .map { årsak -> ÅrsakTilReturKode.valueOf(årsak) },
                    begrunnelse = row.getStringOrNull("RETUR_BEGRUNNELSE") ?: "",
                    endretAv = row.getStringOrNull("retur_returnert_av") ?: "UKJENT",
                )
            },
            tilbakekrevingsVars = tilbakekrevingVars,
            forrigeKvalitetssikrerInfo = row.getStringOrNull("FORRIGE_KVALITETSSIKRER_IDENT")?.let {
                ForrigeKvalitetssikrer(
                    forrigeKvalitetssikrerIdent = it,
                    forrigeKvalitetssikrerNavn = row.getStringOrNull("FORRIGE_KVALITETSSIKRER_NAVN")
                )
            },
            forespørselSendtTilBehandler = if (row.getBoolean("FORESPORSEL_SENDT_TIL_BEHANDLER")) {
                ForespørselSendtTilBehandler(
                    påminnelseDato = row.getLocalDateOrNull("FORESPORSEL_PAAMINNELSE_DATO"),
                    påminnelseAvbrutt = row.getBooleanOrNull("FORESPORSEL_PAAMINNELSE_AVBRUTT"),
                )
            } else {
                null
            }
        )

        val behandlingstype = Behandlingstype.valueOf(row.getString("BEHANDLINGSTYPE"))
        return when (behandlingstype) {
            Behandlingstype.TILBAKEKREVING -> tilpassPåventDataForTilbakekreving(standardOppgave, row)
            else -> standardOppgave
        }

    }

    /* Oppgaver av typen tilbakekreving benytter samme påvent-status i oppgavelista som standard oppgaver
       Men oppgaver fra tilbakeløsningen har andre triggere for endringer av påvent-tilstanden
        - Kafka-topic behandling_endres fra tilbake-løsning kan komme inn med ny eller oppdatert oppgave som skal vises med status påvent hvis grunn/gjenopptas-dato ikke er null
        - Utløpt påvent frist blir ikke varslet fra tilbake-løsninge, vi må selv sjekke ved henting av oppgaveliste om dagens dato har passert frist(gjenopptas) dato
        - Oppheving av status påvent (påvent-status eller utløpt-status) skjer når tilbakeløsningen sender inn kafka behandling_endres uten grunn/gjenopptas-dato */
    private fun tilpassPåventDataForTilbakekreving(
        standardOppgave: Oppgave,
        row: Row
    ): Oppgave {

        val påVentTil = row.getLocalDateOrNull("PAA_VENT_TIL")
        val utløptVentefrist = row.getLocalDateOrNull("UTLOEPT_VENTEFRIST")
        val erFristUtløpt = påVentTil != null && påVentTil <= LocalDate.now() && utløptVentefrist == null

        return standardOppgave.copy(
            påVentTil = if (erFristUtløpt) null else påVentTil,
            påVentÅrsak = if (erFristUtløpt) null else row.getStringOrNull("PAA_VENT_AARSAK"),
            venteBegrunnelse = if (erFristUtløpt) null else row.getStringOrNull("VENTE_BEGRUNNELSE"),
            forrigePåVentÅrsak = if (erFristUtløpt) row.getStringOrNull("PAA_VENT_AARSAK") else row.getStringOrNull("SISTE_PAA_VENT_AARSAK"),
            forrigeVenteBegrunnelse = if (erFristUtløpt) row.getStringOrNull("VENTE_BEGRUNNELSE") else row.getStringOrNull(
                "SISTE_VENTE_BEGRUNNELSE"
            ),
            utløptVentefrist = utløptVentefrist ?: if (erFristUtløpt) påVentTil else null
        )
    }

    private fun getTilbakekreving(
        row: Row,
        connection: DBConnection
    ): TilbakekrevingsVars? {
        var tilbakekrevingVars: TilbakekrevingsVars? = null
        val behandlingstype = Behandlingstype.valueOf(row.getString("BEHANDLINGSTYPE"))
        if (behandlingstype == Behandlingstype.TILBAKEKREVING) {
            val tilbakekreving = TilbakekrevingRepository(connection).hent(row.getLong("ID"))
            tilbakekrevingVars =
                TilbakekrevingsVars(
                    tilbakekreving.url,
                    tilbakekreving.beløp
                )

        }
        return tilbakekrevingVars
    }

    private fun oppgaveSorteringQuery(sortBy: OppgaveSorteringFelt): String {
        return when (sortBy) {
            OppgaveSorteringFelt.PERSONIDENT -> "OPPGAVE.person_ident"
            OppgaveSorteringFelt.SAKSNUMMER -> "OPPGAVE.saksnummer"
            OppgaveSorteringFelt.BEHANDLINGSTYPE -> "OPPGAVE.behandlingstype"
            OppgaveSorteringFelt.BEHANDLING_OPPRETTET -> "OPPGAVE.behandling_opprettet"
            OppgaveSorteringFelt.ÅRSAK_TIL_OPPRETTELSE -> "OPPGAVE.aarsak_til_opprettelse"
            OppgaveSorteringFelt.AVKLARINGSBEHOV_KODE -> "OPPGAVE.avklaringsbehov_type"
            OppgaveSorteringFelt.OPPRETTET_TIDSPUNKT -> "OPPGAVE.opprettet_tidspunkt"
            OppgaveSorteringFelt.RESERVERT_AV -> "OPPGAVE.reservert_av"
            OppgaveSorteringFelt.TILBAKEKREVINGS_BELOP -> "t.belop"
            OppgaveSorteringFelt.MAKSDATO_SP ->
                "(SELECT gs.maksdato FROM GJENSTAENDE_SYKEDAGER gs WHERE gs.behandling_ref = OPPGAVE.behandling_ref)"

            OppgaveSorteringFelt.HASTEMARKERT_DATO ->
                """
                (SELECT CASE WHEN m.hendelse_type IS DISTINCT FROM 'FJERNET' THEN m.opprettet_tid END
                 FROM MARKERING m
                 WHERE m.behandling_ref = OPPGAVE.behandling_ref AND m.markering_type = 'HASTER'
                 ORDER BY m.opprettet_tid DESC
                 LIMIT 1)
                """.trimIndent()
            OppgaveSorteringFelt.MAKSDATO_ARENA ->
                "(SELECT n.maksdato FROM NY_SAK_ETTER_OPPHOR_ARENA n WHERE n.behandling_ref = OPPGAVE.behandling_ref)"
            OppgaveSorteringFelt.KRAVDATO_ARENA ->
                "(SELECT n.krav_fradato FROM NY_SAK_ETTER_OPPHOR_ARENA n WHERE n.behandling_ref = OPPGAVE.behandling_ref)"
        }
    }

    // Oppgaver uten maksdato eller kravdato skal alltid ligge sist, uavhengig av rekkefølge
    private fun oppgaveNullhåndtering(sortBy: OppgaveSorteringFelt?): String =
        when (sortBy) {
            OppgaveSorteringFelt.MAKSDATO_SP,
            OppgaveSorteringFelt.MAKSDATO_ARENA,
            OppgaveSorteringFelt.KRAVDATO_ARENA,
            OppgaveSorteringFelt.HASTEMARKERT_DATO -> " NULLS LAST"
            else -> ""
        }

    private fun oppgaveRekkefølge(sortOrder: OppgaveSorteringRekkefølge): Rekkefølge {
        return when (sortOrder) {
            OppgaveSorteringRekkefølge.ASC -> Rekkefølge.asc
            OppgaveSorteringRekkefølge.DESC -> Rekkefølge.desc
        }
    }

    private fun behandlingHarAktivMarkeringClause(markeringTyperSql: String): String {
        // nyeste markering-hendelse på behandling må ha hendelse-type lik null eller OPPRETTET
        return """
        EXISTS (
            SELECT 1 FROM (
                SELECT DISTINCT ON (markering_type) hendelse_type
                FROM MARKERING
                WHERE behandling_ref = OPPGAVE.behandling_ref
                  AND markering_type IN $markeringTyperSql
                ORDER BY markering_type, opprettet_tid DESC
            ) gjeldende
            WHERE gjeldende.hendelse_type IS DISTINCT FROM 'FJERNET'
        )
    """.trimIndent()
    }


    private companion object {
        val alleOppgaveFelt = """
            OPPGAVE.ID,
            OPPGAVE.PERSON_IDENT,
            OPPGAVE.SAKSNUMMER,
            OPPGAVE.BEHANDLING_REF,
            OPPGAVE.JOURNALPOST_ID,
            OPPGAVE.ENHET,
            OPPGAVE.OPPFOLGINGSENHET,
            OPPGAVE.VEILEDER_ARBEID,
            OPPGAVE.VEILEDER_SYKDOM,
            OPPGAVE.BEHANDLING_OPPRETTET,
            OPPGAVE.AVKLARINGSBEHOV_TYPE,
            OPPGAVE.STATUS,
            OPPGAVE.BEHANDLINGSTYPE,
            OPPGAVE.PAA_VENT_TIL,
            OPPGAVE.PAA_VENT_AARSAK,
            OPPGAVE.VENTE_BEGRUNNELSE,
            OPPGAVE.SISTE_PAA_VENT_AARSAK,
            OPPGAVE.SISTE_VENTE_BEGRUNNELSE,
            OPPGAVE.RESERVERT_AV,
            OPPGAVE.RESERVERT_AV_NAVN,
            OPPGAVE.RESERVERT_TIDSPUNKT,
            OPPGAVE.OPPRETTET_AV,
            OPPGAVE.OPPRETTET_TIDSPUNKT,
            OPPGAVE.ENDRET_AV,
            OPPGAVE.ENDRET_TIDSPUNKT,
            OPPGAVE.VERSJON,
            OPPGAVE.AARSAKER_TIL_BEHANDLING,
            OPPGAVE.FORTROLIG_ADRESSE,
            OPPGAVE.ER_SKJERMET,
            OPPGAVE.ULESTE_DOKUMENTER,
            OPPGAVE.RETUR_AARSAK,
            OPPGAVE.RETUR_BEGRUNNELSE,
            OPPGAVE.retur_aarsaker,
            OPPGAVE.retur_returnert_av,
            OPPGAVE.AARSAK_TIL_OPPRETTELSE,
            OPPGAVE.UTLOEPT_VENTEFRIST,
            OPPGAVE.FORRIGE_KVALITETSSIKRER_IDENT,
            OPPGAVE.FORRIGE_KVALITETSSIKRER_NAVN,
            OPPGAVE.FORESPORSEL_SENDT_TIL_BEHANDLER,
            OPPGAVE.FORESPORSEL_PAAMINNELSE_DATO,
            OPPGAVE.FORESPORSEL_PAAMINNELSE_AVBRUTT
        """.trimIndent()

    }

}