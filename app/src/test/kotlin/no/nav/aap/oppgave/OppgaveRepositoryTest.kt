package no.nav.aap.oppgave

import no.nav.aap.behandlingsflyt.kontrakt.avklaringsbehov.Definisjon
import no.nav.aap.behandlingsflyt.kontrakt.behandling.BehandlingReferanse
import no.nav.aap.komponenter.dbconnect.transaction
import no.nav.aap.komponenter.dbtest.TestDataSource
import no.nav.aap.oppgave.enhet.Enhet
import no.nav.aap.oppgave.filter.Filter
import no.nav.aap.oppgave.filter.FilterType
import no.nav.aap.oppgave.gjenståendesykedager.GjenståendeSykedager
import no.nav.aap.oppgave.gjenståendesykedager.GjenståendeSykedagerRepository
import no.nav.aap.oppgave.nysaketteropphor.NySakEtterOpphørArena
import no.nav.aap.oppgave.nysaketteropphor.NySakEtterOpphørArenaRepository
import no.nav.aap.oppgave.liste.OppgaveSorteringFelt
import no.nav.aap.oppgave.liste.OppgaveSorteringRekkefølge
import no.nav.aap.oppgave.liste.Paging
import no.nav.aap.oppgave.liste.UtvidetOppgavelisteFilter
import no.nav.aap.oppgave.markering.Markering
import no.nav.aap.oppgave.markering.MarkeringRepository
import no.nav.aap.oppgave.oppgaveliste.utledAvklaringsbehovKoderForUtvidetFilter
import no.nav.aap.oppgave.tilbakekreving.TilbakekrevingRepository
import no.nav.aap.oppgave.tilbakekreving.TilbakekrevingVars
import no.nav.aap.oppgave.verdityper.Behandlingstype
import no.nav.aap.oppgave.verdityper.MarkeringForBehandling
import no.nav.aap.oppgave.verdityper.MarkeringHendelseType
import no.nav.aap.oppgave.verdityper.ReturStatus
import no.nav.aap.oppgave.verdityper.Status
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.math.BigDecimal
import java.sql.SQLException
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID
import kotlin.test.fail

class OppgaveRepositoryTest {
    private lateinit var dataSource: TestDataSource

    @BeforeEach
    fun setup() {
        dataSource = TestDataSource()
    }

    @AfterEach
    fun tearDown() = dataSource.close()

    private val ENHET_NAV_ENEBAKK = "0229"
    private val ENHET_NAV_LØRENSKOG = "0230"
    private val ENHET_NAV_LILLESTRØM = "0231"

    private val VEILEDER_IDENT_1 = "Z999999"
    private val VEILEDER_IDENT_2 = "Z111111"

    @Test
    fun `Opprett ny oppgave`() {
        opprettOppgaveMedDataSource()
    }

    @Test
    fun `Opprettelse av duplikat oppgave skal feile`() {
        val uuid = UUID.randomUUID()
        opprettOppgaveMedDataSource(saksnummer = "999", behandlingRef = uuid)
        try {
            opprettOppgaveMedDataSource(saksnummer = "999", behandlingRef = uuid)
        } catch (e: SQLException) {
            if (e.sqlState != "23505") {
                fail("Skulle mottatt sqlState 23505 når det blir forsøkt lagret duplikat oppgave")
            }
        }
    }

    @Test
    fun `Avslutt åpen oppgave`() {
        val oppgaveId = opprettOppgaveMedDataSource()
        dataSource.transaction { connection ->
            OppgaveRepository(connection).avsluttOppgave(oppgaveId, "test")
        }
    }

    @Test
    fun `Henter oppfølgingsoppgaver korrekt`() {
        (1..10).forEach { _ ->
            opprettOppgaveMedDataSource(
                behandlingstype = Behandlingstype.OPPFØLGINGSBEHANDLING,
                enhet = Enhet.NAY.kode
            )
        }
        (1..5).forEach { _ ->
            opprettOppgaveMedDataSource(
                behandlingstype = Behandlingstype.OPPFØLGINGSBEHANDLING,
                enhet = Enhet.NAV_UTLAND.kode
            )
        }

        val oppgaverOppfølgingNay = dataSource.transaction { connection ->
            OppgaveRepository(connection).finnOppgaver(
                filter = Filter(
                    id = 1,
                    navn = "NAY oppfølgingsoppgave",
                    beskrivelse = "NAY oppfølgingsoppgave",
                    opprettetAv = "naboens katt",
                    opprettetTidspunkt = LocalDateTime.now().minusDays(10),
                    enheter = setOf(Enhet.NAY.kode),
                    type = FilterType.GENERELL,
                ),
                hastemarkeringerFørst = true
            )
        }

        val oppgaverOppfølgingNavKontor = dataSource.transaction { connection ->
            OppgaveRepository(connection).finnOppgaver(
                filter = Filter(
                    id = 1,
                    navn = "Oppfølgingsoppgave kontor",
                    beskrivelse = "Oppfølgingsoppgave kontor",
                    opprettetAv = "en geit",
                    opprettetTidspunkt = LocalDateTime.now().minusDays(10),
                    enheter = setOf(Enhet.NAV_UTLAND.kode),
                    type = FilterType.GENERELL,
                ),
                hastemarkeringerFørst = true
            )
        }

        assertThat(oppgaverOppfølgingNay.oppgaver.size).isEqualTo(10)
        assertThat(oppgaverOppfølgingNavKontor.oppgaver.size).isEqualTo(5)
    }

    @Test
    fun `Teller alle oppgaver gitt enhetsfilter`() {
        // Lager 20 oppgaver totalt, 10 på hver enhet
        (1..10).forEach { _ ->
            opprettOppgaveMedDataSource(
                behandlingstype = Behandlingstype.FØRSTEGANGSBEHANDLING,
                enhet = ENHET_NAV_ENEBAKK
            )
        }
        (1..10).forEach { _ ->
            opprettOppgaveMedDataSource(
                behandlingstype = Behandlingstype.FØRSTEGANGSBEHANDLING,
                enhet = ENHET_NAV_LØRENSKOG
            )
        }
        val oppgaverBeggeEnheter = dataSource.transaction { connection ->
            OppgaveRepository(connection).finnOppgaver(
                filter = Filter(
                    id = 1,
                    navn = "alle oppgaver",
                    beskrivelse = "alle oppgaver",
                    opprettetAv = "saksbehandler",
                    opprettetTidspunkt = LocalDateTime.now().minusDays(10),
                    enheter = setOf(ENHET_NAV_LØRENSKOG, ENHET_NAV_ENEBAKK),
                    type = FilterType.GENERELL,
                ),
                paging = Paging(
                    side = 1,
                    antallPerSide = 5
                ),
                hastemarkeringerFørst = true
            )
        }
        // Sender med 5 oppgaver til frontend, men det finnes 20 totalt
        assertThat(oppgaverBeggeEnheter.oppgaver.size).isEqualTo(5)
        assertThat(oppgaverBeggeEnheter.antallTotalt).isEqualTo(20)

        val oppgaverLørenskog = dataSource.transaction { connection ->
            OppgaveRepository(connection).finnOppgaver(
                filter = Filter(
                    id = 1,
                    navn = "alle oppgaver",
                    beskrivelse = "alle oppgaver",
                    opprettetAv = "saksbehandler",
                    opprettetTidspunkt = LocalDateTime.now().minusDays(10),
                    enheter = setOf(ENHET_NAV_LØRENSKOG),
                    type = FilterType.GENERELL,
                ),
                paging = Paging(
                    side = 1,
                    antallPerSide = 5
                ),
                hastemarkeringerFørst = true
            )
        }

        // Teller bare oppgavene for Lørenskog
        assertThat(oppgaverLørenskog.antallTotalt).isEqualTo(10)

    }

    @Test
    fun `Hent mine reserverte oppgaver som ikke er avsluttet`() {
        val oppgaveId1 = opprettOppgaveMedDataSource()
        val oppgaveId2 = opprettOppgaveMedDataSource()
        val oppgaveId3 = opprettOppgaveMedDataSource()
        val oppgaveId4 = opprettOppgaveMedDataSource()

        val saksbehandlerNavn = "Test Testesen"

        reserverOppgave(oppgaveId1, "bruker1", saksbehandlerNavn)
        reserverOppgave(oppgaveId2, "bruker2", saksbehandlerNavn)
        reserverOppgave(oppgaveId3, "bruker1", saksbehandlerNavn)
        reserverOppgave(oppgaveId4, "bruker1", saksbehandlerNavn)

        val mineOppgaverFørAvslutt = mineOppgaver("bruker1")
        assertThat(mineOppgaverFørAvslutt).hasSize(3)
        assertThat(mineOppgaverFørAvslutt.first().reservertAvNavn).isEqualTo(saksbehandlerNavn)

        val oppgaveSomSkalAvsluttes = mineOppgaverFørAvslutt.first { it.id == oppgaveId4.id }
        avsluttOppgave(oppgaveSomSkalAvsluttes.oppgaveId())

        dataSource.transaction { connection ->
            val oppgaver = OppgaveRepository(connection).hentMineOppgaver("bruker1")
            assertThat(oppgaver).hasSize(2)
        }
    }

    @Test
    fun `Avregistrer oppgave`() {
        val oppgaveId = opprettOppgaveMedDataSource()

        reserverOppgave(oppgaveId, "saksbehandler1")
        var mineOppgaver = mineOppgaver("saksbehandler1")
        assertThat(mineOppgaver).hasSize(1)

        avreserverOppgave(mineOppgaver.first().oppgaveId(), "saksbehandler1")
        mineOppgaver = mineOppgaver("saksbehandler1")
        assertThat(mineOppgaver).hasSize(0)

        dataSource.transaction { connection ->
            val oppgave = OppgaveRepository(connection).hentOppgave(oppgaveId.id)
            assertThat(oppgave.reservertAv).isNull()
            assertThat(oppgave.reservertAvNavn).isNull()
            assertThat(oppgave.reservertTidspunkt).isNull()
        }
    }

    @Test
    fun `Skal finne oppgaver for angitt veileder for arbeidsoppfølging`() {
        opprettOppgaveMedDataSource(veilederArbeid = VEILEDER_IDENT_2)
        val oppgaveId2 = opprettOppgaveMedDataSource(veilederArbeid = VEILEDER_IDENT_1)

        val oppgaver = finnLedigeOppgaver(
            filter(
                veileder = VEILEDER_IDENT_1,
                enheter = setOf(ENHET_NAV_LØRENSKOG)
            )
        ).oppgaver

        assertThat(oppgaver).hasSize(1)
        assertThat(oppgaver.map { it.id }).contains(oppgaveId2.id)
    }

    @Test
    fun `Skal finne oppgaver for angitt veileder for sykefraværsoppfølging`() {
        opprettOppgaveMedDataSource(veilederSykdom = VEILEDER_IDENT_2)
        val oppgaveId2 = opprettOppgaveMedDataSource(veilederArbeid = VEILEDER_IDENT_1)

        val oppgaver = finnLedigeOppgaver(
            filter(
                veileder = VEILEDER_IDENT_1,
                enheter = setOf(ENHET_NAV_LØRENSKOG)
            )
        ).oppgaver

        assertThat(oppgaver).hasSize(1)
        assertThat(oppgaver.map { it.id }).contains(oppgaveId2.id)
    }

    @Test
    fun `Skal finne oppgaver for angitt veileder for både arbeidsoppfølging og sykefraværsoppfølging`() {
        opprettOppgaveMedDataSource(veilederSykdom = VEILEDER_IDENT_2)
        val oppgaveId2 = opprettOppgaveMedDataSource(veilederArbeid = VEILEDER_IDENT_1)
        val oppgaveId3 = opprettOppgaveMedDataSource(veilederSykdom = VEILEDER_IDENT_1)

        val oppgaver = finnLedigeOppgaver(
            filter(
                veileder = VEILEDER_IDENT_1,
                enheter = setOf(ENHET_NAV_LØRENSKOG)
            )
        ).oppgaver

        assertThat(oppgaver).hasSize(2)
        assertThat(oppgaver.map { it.id }).containsAll(setOf(oppgaveId2.id, oppgaveId3.id))
    }

    @Test
    fun `Skal finne oppgaver basert på saksnummer uavhengig av store og små bokstaver i saksnummeret`() {
        val saksnummerMixCase = "ABC123o"
        val saksnummerUppercase = "ABC123D"
        opprettOppgaveMedDataSource(saksnummer = saksnummerMixCase)
        opprettOppgaveMedDataSource(saksnummer = saksnummerUppercase)

        assertThat(finnOppgaverForSak(saksnummerMixCase)).hasSize(1)
        assertThat(finnOppgaverForSak(saksnummerMixCase.uppercase())).hasSize(1)
        assertThat(finnOppgaverForSak(saksnummerMixCase.lowercase())).hasSize(1)
        assertThat(finnOppgaverForSak(saksnummerUppercase)).hasSize(1)
        assertThat(finnOppgaverForSak(saksnummerUppercase.uppercase())).hasSize(1)
        assertThat(finnOppgaverForSak(saksnummerUppercase.lowercase())).hasSize(1)
    }

    @Test
    fun `Skal finne oppgaver knyttet til enhet`() {
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK)
        val oppgaveId2 = opprettOppgaveMedDataSource(enhet = ENHET_NAV_LØRENSKOG)
        val oppgaveId3 = opprettOppgaveMedDataSource(enhet = ENHET_NAV_LØRENSKOG)

        val oppgaver = finnLedigeOppgaver(filter(enheter = setOf(ENHET_NAV_LØRENSKOG))).oppgaver

        assertThat(oppgaver).hasSize(2)
        assertThat(oppgaver.map { it.id }[0]).isEqualTo(oppgaveId2.id)
        assertThat(oppgaver.map { it.id }[1]).isEqualTo(oppgaveId3.id)
    }

    @Test
    fun `Kan bruke paging`() {
        val søkUtenTreff = finnLedigeOppgaver(filter(enheter = setOf(ENHET_NAV_LILLESTRØM)))
        assertThat(søkUtenTreff.oppgaver).hasSize(0)
        assertThat(søkUtenTreff.antallGjenstaaende).isEqualTo(0)

        val bruker = "user"
        val oppgave1 = opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK)
        val oppgave2 = opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK)
        val oppgave3 = opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK)
        val oppgave4 = opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK)

        val søkUtenPaging = finnLedigeOppgaver(filter(enheter = setOf(ENHET_NAV_ENEBAKK)))
        assertThat(søkUtenPaging.oppgaver).hasSize(4)
        assertThat(søkUtenPaging.antallGjenstaaende).isEqualTo(0)

        val søkMedPaging =
            finnLedigeOppgaver(filter(enheter = setOf(ENHET_NAV_ENEBAKK)), paging = Paging(1, 1))
        assertThat(søkMedPaging.oppgaver).hasSize(1)
        assertThat(søkMedPaging.antallGjenstaaende).isEqualTo(3)

        val søkMedPagingPå10 =
            finnLedigeOppgaver(filter(enheter = setOf(ENHET_NAV_ENEBAKK)), paging = Paging(1, 10))
        assertThat(søkMedPagingPå10.oppgaver).hasSize(4)
        assertThat(søkMedPagingPå10.antallGjenstaaende).isEqualTo(0)

        val søkMedPagingSomIkkeFinnes =
            finnLedigeOppgaver(filter(enheter = setOf(ENHET_NAV_ENEBAKK)), paging = Paging(2, 25))
        assertThat(søkMedPagingSomIkkeFinnes.oppgaver).hasSize(0)
        assertThat(søkMedPagingSomIkkeFinnes.antallGjenstaaende).isEqualTo(0)

        reserverOppgave(oppgave1, bruker)
        reserverOppgave(oppgave2, bruker)
        reserverOppgave(oppgave3, bruker)
        reserverOppgave(oppgave4, bruker)
    }

    @Test
    fun `antallTotalt reflekterer alle treff, ikke bare gjeldende side`() {
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK)
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK)
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK)
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK)

        // Hent side 2 med 2 oppgaver per side — kun 2 oppgaver returneres, men totalen skal være 4
        val side2 = finnLedigeOppgaver(filter(enheter = setOf(ENHET_NAV_ENEBAKK)), paging = Paging(2, 2))
        assertThat(side2.oppgaver).hasSize(2)
        assertThat(side2.antallTotalt).isEqualTo(4)
    }

    @Test
    fun `Kan sortere og endre rekkefølge på oppgaver fra finnOppgaver`() {

        val sorterteDatoer = listOf(
            LocalDateTime.of(2027, 1, 1, 0, 0),
            LocalDateTime.of(2024, 1, 1, 0, 0),
            LocalDateTime.of(2022, 1, 1, 0, 0),
            LocalDateTime.of(2019, 1, 1, 0, 0),
        )
        val sorterteBehandlingstyper = listOf(
            Behandlingstype.AKTIVITETSPLIKT,
            Behandlingstype.DOKUMENT_HÅNDTERING,
            Behandlingstype.FØRSTEGANGSBEHANDLING,
            Behandlingstype.REVURDERING,
        )

        opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            behandlingOpprettet = sorterteDatoer[2],
            behandlingstype = sorterteBehandlingstyper[2]
        )
        opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            behandlingOpprettet = sorterteDatoer[0],
            behandlingstype = sorterteBehandlingstyper[0]
        )
        opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            behandlingOpprettet = sorterteDatoer[3],
            behandlingstype = sorterteBehandlingstyper[3]
        )
        opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            behandlingOpprettet = sorterteDatoer[1],
            behandlingstype = sorterteBehandlingstyper[1]
        )

        // Sorter på behandling_opprettet stigende
        val oppgavelisteBehandlingOpprettetAsc = finnAlleOppgaverMedSortering(
            filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            null,
            OppgaveSorteringFelt.BEHANDLING_OPPRETTET,
            OppgaveSorteringRekkefølge.ASC
        )
        val oppgavelisteSorterteDatoerAsc = oppgavelisteBehandlingOpprettetAsc.oppgaver.map { it.behandlingOpprettet }
        assertThat(oppgavelisteSorterteDatoerAsc).isEqualTo(sorterteDatoer.reversed())

        // Sorter på behandling_opprettet synkende
        val oppgavelisteBehandlingOpprettetDesc = finnAlleOppgaverMedSortering(
            filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            null,
            OppgaveSorteringFelt.BEHANDLING_OPPRETTET,
            OppgaveSorteringRekkefølge.DESC
        )
        val oppgavelisteSorterteDatoerDesc = oppgavelisteBehandlingOpprettetDesc.oppgaver.map { it.behandlingOpprettet }
        assertThat(oppgavelisteSorterteDatoerDesc).isEqualTo(sorterteDatoer)

        // Sorter på behandlingstype stigende
        val oppgavelisteBehandlingstypeAsc = finnAlleOppgaverMedSortering(
            filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            null,
            OppgaveSorteringFelt.BEHANDLINGSTYPE,
            OppgaveSorteringRekkefølge.ASC
        )
        val oppgavelisteSorterteBehandlingstyperAsc = oppgavelisteBehandlingstypeAsc.oppgaver.map { it.behandlingstype }
        assertThat(oppgavelisteSorterteBehandlingstyperAsc).isEqualTo(sorterteBehandlingstyper)

        // Sorter på behandling_opprettet synkende
        val oppgavelisteBehandlingstyperDesc = finnAlleOppgaverMedSortering(
            filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            null,
            OppgaveSorteringFelt.BEHANDLINGSTYPE,
            OppgaveSorteringRekkefølge.DESC
        )
        val oppgavelisteSorterteBehandlingstyperDesc =
            oppgavelisteBehandlingstyperDesc.oppgaver.map { it.behandlingstype }
        assertThat(oppgavelisteSorterteBehandlingstyperDesc).isEqualTo(sorterteBehandlingstyper.reversed())
    }

    @Test
    fun `Kan sortere på maksdato sykepenger og oppgaver uten maksdato havner sist`() {
        val senest = UUID.randomUUID()
        val tidligst = UUID.randomUUID()
        val utenMaksdato = UUID.randomUUID()
        val utenSykedager = UUID.randomUUID()
        val oppgaveIdPerBehandling = listOf(senest, utenMaksdato, tidligst, utenSykedager).associateWith {
            opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = it)
        }
        dataSource.transaction { connection ->
            val repository = GjenståendeSykedagerRepository(connection)
            fun sykedager(maksdato: LocalDate?) =
                GjenståendeSykedager(GjenståendeSykedagerGrunnlag.VEDTAK_I_NY_LØSNING, 10, null, maksdato)
            repository.lagre(senest, sykedager(LocalDate.of(2026, 6, 1)))
            repository.lagre(tidligst, sykedager(LocalDate.of(2026, 2, 1)))
            repository.lagre(utenMaksdato, sykedager(null))
        }

        fun refs(rekkefølge: OppgaveSorteringRekkefølge) = finnAlleOppgaverMedSortering(
            filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            null,
            OppgaveSorteringFelt.MAKSDATO_SP,
            rekkefølge
        ).oppgaver.map { it.behandlingRef }

        assertThat(refs(OppgaveSorteringRekkefølge.ASC).take(2)).containsExactly(tidligst, senest)
        assertThat(refs(OppgaveSorteringRekkefølge.DESC).take(2)).containsExactly(senest, tidligst)
        assertThat(refs(OppgaveSorteringRekkefølge.ASC).takeLast(2)).containsExactlyInAnyOrder(utenMaksdato, utenSykedager)
        assertThat(refs(OppgaveSorteringRekkefølge.DESC).takeLast(2)).containsExactlyInAnyOrder(utenMaksdato, utenSykedager)

        listOf(senest, tidligst, utenMaksdato).forEach {
            reserverOppgave(oppgaveIdPerBehandling.getValue(it), "bruker1")
        }
        val mine = dataSource.transaction { connection ->
            OppgaveRepository(connection).hentMineOppgaver(
                "bruker1", sortBy = OppgaveSorteringFelt.MAKSDATO_SP, sortOrder = OppgaveSorteringRekkefølge.DESC
            )
        }
        assertThat(mine.map { it.behandlingRef }).containsExactly(senest, tidligst, utenMaksdato)
    }

    @Test
    fun `Sorterer oppgaver etter dato for hastemarkering i stigende og synkende rekkefølge`() {
        val tidligHastemarkering = UUID.randomUUID()
        val senHastemarkering = UUID.randomUUID()
        val utenMarkering = UUID.randomUUID()
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = senHastemarkering)
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = utenMarkering)
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = tidligHastemarkering)

        dataSource.transaction { connection ->
            val markeringRepository = MarkeringRepository(connection)
            markeringRepository.lagreMarkeringHendelse(
                tidligHastemarkering,
                Markering(
                    MarkeringForBehandling.HASTER,
                    "test",
                    opprettetAv = "test",
                    opprettetTidspunkt = LocalDateTime.of(2026, 1, 1, 0, 0),
                    hendelseType = MarkeringHendelseType.OPPRETTET
                )
            )
            markeringRepository.lagreMarkeringHendelse(
                senHastemarkering,
                Markering(
                    MarkeringForBehandling.HASTER,
                    "test",
                    opprettetAv = "test",
                    opprettetTidspunkt = LocalDateTime.of(2026, 1, 2, 0, 0),
                    hendelseType = MarkeringHendelseType.OPPRETTET
                )
            )
        }

        val stigende = dataSource.transaction { connection ->
            OppgaveRepository(connection).finnOppgaver(
                filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
                sortBy = OppgaveSorteringFelt.HASTEMARKERT_DATO,
                rekkefølge = OppgaveSorteringRekkefølge.ASC,
                hastemarkeringerFørst = true
            ).oppgaver
        }
        assertThat(stigende.map { it.behandlingRef })
            .containsExactly(tidligHastemarkering, senHastemarkering, utenMarkering)

        val synkende = dataSource.transaction { connection ->
            OppgaveRepository(connection).finnOppgaver(
                filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
                sortBy = OppgaveSorteringFelt.HASTEMARKERT_DATO,
                rekkefølge = OppgaveSorteringRekkefølge.DESC,
                hastemarkeringerFørst = true
            ).oppgaver
        }
        assertThat(synkende.map { it.behandlingRef })
            .containsExactly(senHastemarkering, tidligHastemarkering, utenMarkering)
    }

    @Test
    fun `Filter for ny sak etter opphør tar bare med oppgaver som er kant i kant`() {
        val kantIKant = UUID.randomUUID()
        val ikkeKantIKant = UUID.randomUUID()
        val utenArenaMaksdato = UUID.randomUUID()
        val behandlinger = listOf(kantIKant, ikkeKantIKant, utenArenaMaksdato)
        behandlinger.forEach {
            opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = it)
        }
        dataSource.transaction { connection ->
            val repository = NySakEtterOpphørArenaRepository(connection)
            repository.lagre(kantIKant, nySakEtterOpphør(erKantIKant = true, kravdato = LocalDate.of(2026, 1, 5)))
            repository.lagre(ikkeKantIKant, nySakEtterOpphør(erKantIKant = false, kravdato = LocalDate.of(2026, 2, 1)))
        }

        val kantIKantKø = finnAlleOppgaver(filter(enheter = setOf(ENHET_NAV_ENEBAKK), kunKantIKant = true))
        assertThat(kantIKantKø.oppgaver.map { it.behandlingRef }).containsExactly(kantIKant)
        assertThat(kantIKantKø.antallTotalt).isEqualTo(1)

        val vanligKø = finnAlleOppgaver(filter(enheter = setOf(ENHET_NAV_ENEBAKK)))
        assertThat(vanligKø.oppgaver.map { it.behandlingRef }).containsExactlyInAnyOrderElementsOf(behandlinger)
    }

    @Test
    fun `kø-filter med kravdato fom og tom er inklusivt og utelater oppgaver uten kravdato`() {
        val førFom = UUID.randomUUID()
        val påFom = UUID.randomUUID()
        val påTom = UUID.randomUUID()
        val etterTom = UUID.randomUUID()
        val utenKravdato = UUID.randomUUID()
        listOf(førFom, påFom, påTom, etterTom, utenKravdato).forEach {
            opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = it)
        }
        dataSource.transaction { connection ->
            val repository = NySakEtterOpphørArenaRepository(connection)
            repository.lagre(førFom, nySakEtterOpphør(kravdato = LocalDate.of(2026, 1, 9)))
            repository.lagre(påFom, nySakEtterOpphør(kravdato = LocalDate.of(2026, 1, 10)))
            repository.lagre(påTom, nySakEtterOpphør(kravdato = LocalDate.of(2026, 1, 20)))
            repository.lagre(etterTom, nySakEtterOpphør(kravdato = LocalDate.of(2026, 1, 21)))
        }

        fun refs(fom: LocalDate?, tom: LocalDate?) = finnAlleOppgaver(
            filter(enheter = setOf(ENHET_NAV_ENEBAKK), kravdatoFom = fom, kravdatoTom = tom)
        ).oppgaver.map { it.behandlingRef }

        assertThat(refs(LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 20))).containsExactlyInAnyOrder(påFom, påTom)
        assertThat(refs(LocalDate.of(2026, 1, 10), null)).containsExactlyInAnyOrder(påFom, påTom, etterTom)
        assertThat(refs(null, LocalDate.of(2026, 1, 20))).containsExactlyInAnyOrder(førFom, påFom, påTom)
    }

    @Test
    fun `kant i kant og kravdato kan kombineres i samme filter`() {
        val kantIKantInnenfor = UUID.randomUUID()
        val kantIKantUtenfor = UUID.randomUUID()
        val ikkeKantIKantInnenfor = UUID.randomUUID()
        listOf(kantIKantInnenfor, kantIKantUtenfor, ikkeKantIKantInnenfor).forEach {
            opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = it)
        }
        dataSource.transaction { connection ->
            val repository = NySakEtterOpphørArenaRepository(connection)
            repository.lagre(kantIKantInnenfor, nySakEtterOpphør(erKantIKant = true, kravdato = LocalDate.of(2026, 1, 15)))
            repository.lagre(kantIKantUtenfor, nySakEtterOpphør(erKantIKant = true, kravdato = LocalDate.of(2026, 3, 1)))
            repository.lagre(ikkeKantIKantInnenfor, nySakEtterOpphør(erKantIKant = false, kravdato = LocalDate.of(2026, 1, 15)))
        }

        val resultat = finnAlleOppgaver(
            filter(
                enheter = setOf(ENHET_NAV_ENEBAKK),
                kunKantIKant = true,
                kravdatoFom = LocalDate.of(2026, 1, 1),
                kravdatoTom = LocalDate.of(2026, 1, 31),
            )
        )
        assertThat(resultat.oppgaver.map { it.behandlingRef }).containsExactly(kantIKantInnenfor)
    }

    @Test
    fun `Kan sortere på Arena-maksdato og kravdato og oppgaver uten verdi havner sist`() {
        val tidligMaksdatoSenKravdato = UUID.randomUUID()
        val senMaksdatoTidligKravdato = UUID.randomUUID()
        val utenArena = UUID.randomUUID()
        listOf(utenArena, senMaksdatoTidligKravdato, tidligMaksdatoSenKravdato).forEach {
            opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = it)
        }
        dataSource.transaction { connection ->
            val repository = NySakEtterOpphørArenaRepository(connection)
            repository.lagre(
                tidligMaksdatoSenKravdato,
                NySakEtterOpphørArena(true, maksdato = LocalDate.of(2026, 1, 2), kravdato = LocalDate.of(2026, 3, 1))
            )
            repository.lagre(
                senMaksdatoTidligKravdato,
                NySakEtterOpphørArena(true, maksdato = LocalDate.of(2026, 2, 2), kravdato = LocalDate.of(2026, 2, 3))
            )
        }

        fun refs(sortBy: OppgaveSorteringFelt, rekkefølge: OppgaveSorteringRekkefølge) = finnAlleOppgaverMedSortering(
            filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            null,
            sortBy,
            rekkefølge
        ).oppgaver.map { it.behandlingRef }

        assertThat(refs(OppgaveSorteringFelt.MAKSDATO_ARENA, OppgaveSorteringRekkefølge.ASC))
            .containsExactly(tidligMaksdatoSenKravdato, senMaksdatoTidligKravdato, utenArena)
        assertThat(refs(OppgaveSorteringFelt.MAKSDATO_ARENA, OppgaveSorteringRekkefølge.DESC))
            .containsExactly(senMaksdatoTidligKravdato, tidligMaksdatoSenKravdato, utenArena)
        assertThat(refs(OppgaveSorteringFelt.KRAVDATO_ARENA, OppgaveSorteringRekkefølge.ASC))
            .containsExactly(senMaksdatoTidligKravdato, tidligMaksdatoSenKravdato, utenArena)
        assertThat(refs(OppgaveSorteringFelt.KRAVDATO_ARENA, OppgaveSorteringRekkefølge.DESC))
            .containsExactly(tidligMaksdatoSenKravdato, senMaksdatoTidligKravdato, utenArena)
    }

    private fun nySakEtterOpphør(erKantIKant: Boolean = true, kravdato: LocalDate) =
        NySakEtterOpphørArena(erKantIKant = erKantIKant, maksdato = LocalDate.of(2026, 1, 2), kravdato = kravdato)

    @Test
    fun `Filter for sykepenger utelater oppgaver uten opplysninger og uten sykepenger siste 26 uker`() {
        val medSykedager = UUID.randomUUID()
        val utenSykedager = UUID.randomUUID()
        val ukjentMaksdato = UUID.randomUUID()
        val ingenSykepengerSiste26Uker = UUID.randomUUID()
        val behandlinger = listOf(medSykedager, utenSykedager, ukjentMaksdato, ingenSykepengerSiste26Uker)
        behandlinger.forEach {
            opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = it)
        }
        dataSource.transaction { connection ->
            val repository = GjenståendeSykedagerRepository(connection)
            repository.lagre(
                medSykedager,
                GjenståendeSykedager(GjenståendeSykedagerGrunnlag.VEDTAK_I_NY_LØSNING, 10, null, null)
            )
            repository.lagre(
                ukjentMaksdato,
                GjenståendeSykedager(GjenståendeSykedagerGrunnlag.MANGLER_MAKSDATO_I_INFOTRYGD, null, null, null)
            )
            repository.lagre(
                ingenSykepengerSiste26Uker,
                GjenståendeSykedager(GjenståendeSykedagerGrunnlag.INGEN_SYKEPENGER_SISTE_26_UKER, 0, null, null)
            )
        }

        val sykepengerKø = finnAlleOppgaverMedSortering(
            filter(enheter = setOf(ENHET_NAV_ENEBAKK), kunMedGjenståendeSykedager = true),
            null,
            OppgaveSorteringFelt.BEHANDLING_OPPRETTET,
            OppgaveSorteringRekkefølge.ASC
        )
        assertThat(sykepengerKø.oppgaver.map { it.behandlingRef }).containsExactlyInAnyOrder(medSykedager, ukjentMaksdato)
        assertThat(sykepengerKø.antallTotalt).isEqualTo(2)

        val vanligKø = finnAlleOppgaverMedSortering(
            filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            null,
            OppgaveSorteringFelt.BEHANDLING_OPPRETTET,
            OppgaveSorteringRekkefølge.ASC
        )
        assertThat(vanligKø.oppgaver.map { it.behandlingRef }).containsExactlyInAnyOrderElementsOf(behandlinger)
        assertThat(vanligKø.antallTotalt).isEqualTo(4)
    }

    @Test
    fun `Kan sortere og endre rekkefølge på oppgaver fra finnOppgaver med paginering`() {

        val sorterteDatoer = listOf(
            LocalDateTime.of(2027, 1, 1, 0, 0),
            LocalDateTime.of(2026, 1, 1, 0, 0),
            LocalDateTime.of(2025, 1, 1, 0, 0),
            LocalDateTime.of(2024, 1, 1, 0, 0),
            LocalDateTime.of(2023, 1, 1, 0, 0),
            LocalDateTime.of(2022, 1, 1, 0, 0),
            LocalDateTime.of(2021, 1, 1, 0, 0),
            LocalDateTime.of(2020, 1, 1, 0, 0),
            LocalDateTime.of(2019, 1, 1, 0, 0),
        )

        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingOpprettet = sorterteDatoer[6])
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingOpprettet = sorterteDatoer[4])
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingOpprettet = sorterteDatoer[0])
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingOpprettet = sorterteDatoer[5])
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingOpprettet = sorterteDatoer[1])
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingOpprettet = sorterteDatoer[2])
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingOpprettet = sorterteDatoer[8])
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingOpprettet = sorterteDatoer[3])
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingOpprettet = sorterteDatoer[7])

        // Sorter på behandling_opprettet stigende side 1
        val oppgavelisteBehandlingOpprettetAscEn = finnAlleOppgaverMedSortering(
            filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            Paging(side = 1, antallPerSide = 3),
            OppgaveSorteringFelt.BEHANDLING_OPPRETTET,
            OppgaveSorteringRekkefølge.ASC
        )
        val oppgavelisteSorterteDatoerAscEn =
            oppgavelisteBehandlingOpprettetAscEn.oppgaver.map { it.behandlingOpprettet }
        assertThat(oppgavelisteSorterteDatoerAscEn).isEqualTo(sorterteDatoer.reversed().subList(0, 3))

        // Sorter på behandling_opprettet stigende side 2
        val oppgavelisteBehandlingOpprettetAscTo = finnAlleOppgaverMedSortering(
            filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            Paging(side = 2, antallPerSide = 3),
            OppgaveSorteringFelt.BEHANDLING_OPPRETTET,
            OppgaveSorteringRekkefølge.ASC
        )
        val oppgavelisteSorterteDatoerAscTo =
            oppgavelisteBehandlingOpprettetAscTo.oppgaver.map { it.behandlingOpprettet }
        assertThat(oppgavelisteSorterteDatoerAscTo).isEqualTo(sorterteDatoer.reversed().subList(3, 6))

        // Sorter på behandling_opprettet stigende side 3
        val oppgavelisteBehandlingOpprettetAscTre = finnAlleOppgaverMedSortering(
            filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            Paging(side = 3, antallPerSide = 3),
            OppgaveSorteringFelt.BEHANDLING_OPPRETTET,
            OppgaveSorteringRekkefølge.ASC
        )
        val oppgavelisteSorterteDatoerAscTre =
            oppgavelisteBehandlingOpprettetAscTre.oppgaver.map { it.behandlingOpprettet }
        assertThat(oppgavelisteSorterteDatoerAscTre).isEqualTo(sorterteDatoer.reversed().subList(6, 9))
    }

    @Test
    fun `Skal kunne vise ledige oppgaver eller alle oppgaver`() {
        val reservertOppgaveId = opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK)
        reserverOppgave(reservertOppgaveId, "saksbehandler")

        val ledigOppgaveId = opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK)

        val oppgavePåVentId = opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            påVentTil = LocalDate.now().plusDays(3),
            påVentÅrsak = "årsak",
            venteBegrunnelse = "grunn"
        )

        // skal kun inneholde ledig oppgave
        val ledigeOppgaver = finnLedigeOppgaver(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
        )
        assertThat(ledigeOppgaver.oppgaver.first().id == ledigOppgaveId.id)
        assertThat(ledigeOppgaver.oppgaver.map { it.id }.contains(oppgavePåVentId.id)).isFalse()
        assertThat(ledigeOppgaver.oppgaver).hasSize(1)

        // skal inneholde ledig, reservert og på vent
        val alleOppgaver = finnAlleOppgaver(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
        )
        assertThat(alleOppgaver.oppgaver).hasSize(3)
        assertThat(reservertOppgaveId.id in alleOppgaver.oppgaver.map { it.id })
        assertThat(oppgavePåVentId.id in alleOppgaver.oppgaver.map { it.id })
        assertThat(ledigOppgaveId.id in alleOppgaver.oppgaver.map { it.id })
    }

    @Test
    fun `skal hente siste på vent begrunnelse og årsak`() {
        val oppgaveId = opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            påVentTil = LocalDate.now().plusDays(3),
            påVentÅrsak = "VENTER_PAA_BRUKER",
            venteBegrunnelse = "Venter på dokumentasjon"
        )

        val oppgavePåVent = hentOppgave(oppgaveId)
        assertThat(oppgavePåVent.forrigePåVentÅrsak).isEqualTo("VENTER_PAA_BRUKER")
        assertThat(oppgavePåVent.forrigeVenteBegrunnelse).isEqualTo("Venter på dokumentasjon")

        dataSource.transaction { connection ->
            OppgaveRepository(connection).oppdatereOppgave(
                oppgaveId = oppgavePåVent.oppgaveId(),
                endretAvIdent = "z123",
                personIdent = oppgavePåVent.personIdent,
                enhet = oppgavePåVent.enhet,
                oppfølgingsenhet = oppgavePåVent.oppfølgingsenhet,
                påVentTil = null,
                påVentÅrsak = null,
                påVentBegrunnelse = null,
                veilederArbeid = oppgavePåVent.veilederArbeid,
                veilederSykdom = oppgavePåVent.veilederSykdom,
                vurderingsbehov = oppgavePåVent.vurderingsbehov,
                harFortroligAdresse = oppgavePåVent.harFortroligAdresse,
                erSkjermet = oppgavePåVent.erSkjermet == true,
                harUlesteDokumenter = oppgavePåVent.harUlesteDokumenter,
                returInformasjon = oppgavePåVent.returInformasjon
            )
        }

        val oppgaveEtterAvVent = hentOppgave(oppgaveId)
        assertThat(oppgaveEtterAvVent.påVentÅrsak).isNull()
        assertThat(oppgaveEtterAvVent.venteBegrunnelse).isNull()
        assertThat(oppgaveEtterAvVent.forrigePåVentÅrsak).isEqualTo("VENTER_PAA_BRUKER")
        assertThat(oppgaveEtterAvVent.forrigeVenteBegrunnelse).isEqualTo("Venter på dokumentasjon")

        dataSource.transaction { connection ->
            OppgaveRepository(connection).oppdatereOppgave(
                oppgaveId = oppgaveEtterAvVent.oppgaveId(),
                endretAvIdent = "z123",
                personIdent = oppgaveEtterAvVent.personIdent,
                enhet = oppgaveEtterAvVent.enhet,
                oppfølgingsenhet = oppgaveEtterAvVent.oppfølgingsenhet,
                påVentTil = LocalDate.now().plusDays(7),
                påVentÅrsak = "VENTER_PAA_NAV",
                påVentBegrunnelse = "Venter på intern avklaring",
                veilederArbeid = oppgaveEtterAvVent.veilederArbeid,
                veilederSykdom = oppgaveEtterAvVent.veilederSykdom,
                vurderingsbehov = oppgaveEtterAvVent.vurderingsbehov,
                harFortroligAdresse = oppgaveEtterAvVent.harFortroligAdresse,
                erSkjermet = oppgaveEtterAvVent.erSkjermet == true,
                harUlesteDokumenter = oppgaveEtterAvVent.harUlesteDokumenter,
                returInformasjon = oppgaveEtterAvVent.returInformasjon
            )
        }

        val oppgavePåVentIgjen = hentOppgave(oppgaveId)
        assertThat(oppgavePåVentIgjen.påVentÅrsak).isEqualTo("VENTER_PAA_NAV")
        assertThat(oppgavePåVentIgjen.venteBegrunnelse).isEqualTo("Venter på intern avklaring")
        assertThat(oppgavePåVentIgjen.forrigePåVentÅrsak).isEqualTo("VENTER_PAA_NAV")
        assertThat(oppgavePåVentIgjen.forrigeVenteBegrunnelse).isEqualTo("Venter på intern avklaring")
    }

    fun opprettTilbakekrevingVars(oppgaveId: Long, beløp: BigDecimal, url: String) {
        dataSource.transaction { connection ->
            TilbakekrevingRepository(connection).lagre(
                TilbakekrevingVars(
                    oppgaveId = oppgaveId,
                    beløp = beløp,
                    url = url
                )
            )
        }
    }

    @Test
    fun `Kan bruke utvidet filter`() {
        val tilbakekrevingOppgave =
            opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingstype = Behandlingstype.TILBAKEKREVING)
        opprettTilbakekrevingVars(
            tilbakekrevingOppgave.id,
            BigDecimal(1000.00),
            "http://tilbakekreving.nav.no/oppgave/12345"
        )
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK)
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, avklaringsbehovKode = AvklaringsbehovKode("5003"))
        opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            påVentÅrsak = "VENTER_PÅ_SVAR_FRA_BRUKER"
        )
        opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            avklaringsbehovKode = AvklaringsbehovKode("5003"),
            påVentÅrsak = "VENTER_PÅ_SVAR_FRA_BRUKER",
            returInformasjon = ReturInfo(ReturStatus.RETUR_FRA_BESLUTTER, listOf(), "", "")
        )
        val hasterBehandlingsref = UUID.randomUUID()
        val hasteOppgave = opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            avklaringsbehovKode = AvklaringsbehovKode("5003"),
            returInformasjon = ReturInfo(ReturStatus.RETUR_FRA_BESLUTTER, listOf(), "", ""),
            behandlingRef = hasterBehandlingsref
        )
        markerHasteOppgave(hasterBehandlingsref)

        val oppgave6Id = opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            avklaringsbehovKode = AvklaringsbehovKode("5003"),
        )
        val oppgave6 = hentOppgave(oppgave6Id)
        settUtløptVentefrist(oppgave6, utløptVentefrist = LocalDate.now())

        val utvidetFilter = UtvidetOppgavelisteFilter(
            årsaker = setOf(),
            behandlingstyper = setOf(Behandlingstype.FØRSTEGANGSBEHANDLING),
            fom = LocalDate.of(2020, 1, 1),
            tom = LocalDate.now().plusDays(1),
            avklaringsbehovKoder = setOf("5003", "12341234")
        )

        val utvidetFilterMedStatusPåVent = UtvidetOppgavelisteFilter(
            årsaker = setOf(),
            påVent = true
        )

        val utvidetFilterMedStatusPåVentOgReturStatus = UtvidetOppgavelisteFilter(
            årsaker = setOf(),
            behandlingstyper = setOf(Behandlingstype.FØRSTEGANGSBEHANDLING),
            fom = LocalDate.of(2020, 1, 1),
            tom = LocalDate.now().plusDays(1),
            avklaringsbehovKoder = setOf("5003", "12341234"),
            påVent = true,
            returStatuser = setOf(ReturStatus.RETUR_FRA_BESLUTTER)
        )

        val utvidetFilterMedStatusVentefristUtløpt = UtvidetOppgavelisteFilter(
            årsaker = setOf(),
            behandlingstyper = setOf(Behandlingstype.FØRSTEGANGSBEHANDLING),
            fom = LocalDate.of(2020, 1, 1),
            tom = LocalDate.now().plusDays(1),
            avklaringsbehovKoder = setOf("5003", "12341234"),
            ventefristUtløpt = true
        )

        val utvidetFilterMedHastesøk = UtvidetOppgavelisteFilter(
            årsaker = setOf(),
            markertHaster = true
        )

        val utvidetFilterMerEnnInkludert = UtvidetOppgavelisteFilter(
            beløpMerEnn = 1001.toBigDecimal()
        )

        val utvidetFilterMerEnnEksludert = UtvidetOppgavelisteFilter(
            beløpMerEnn = 900.toBigDecimal()
        )

        val merEnnSøkInk = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            paging = null,
            utvidetOppgavelisteFilter = utvidetFilterMerEnnEksludert,
        )

        val merEnnSøkEks = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            paging = null,
            utvidetOppgavelisteFilter = utvidetFilterMerEnnInkludert,
        )


        val søkMedUtvidetFilter = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            paging = null,
            utvidetOppgavelisteFilter = utvidetFilter,
        )

        val søkMedUtvidetFilterPåVent = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            paging = null,
            utvidetOppgavelisteFilter = utvidetFilterMedStatusPåVent,
        )

        val søkMedutvidetFilterMedStatusPåVentOgReturStatus = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            paging = null,
            utvidetOppgavelisteFilter = utvidetFilterMedStatusPåVentOgReturStatus,
        )

        val søkMedUtvidetFilterVentefristUtløpt = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            paging = null,
            utvidetOppgavelisteFilter = utvidetFilterMedStatusVentefristUtløpt
        )

        val søkMedUtvidetFilterHastesøk = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            paging = null,
            utvidetOppgavelisteFilter = utvidetFilterMedHastesøk,
        )

        val alleOppgaver = finnAlleOppgaver(
            filter = filter(
                enheter = setOf(ENHET_NAV_ENEBAKK)
            )
        )

        assertThat(alleOppgaver.oppgaver).hasSize(7)
        assertThat(søkMedUtvidetFilter.oppgaver).hasSize(4)
        assertThat(søkMedUtvidetFilter.oppgaver.first().id).isEqualTo(hasteOppgave.id)
        assertThat(søkMedutvidetFilterMedStatusPåVentOgReturStatus.oppgaver).hasSize(2)
        assertThat(søkMedUtvidetFilterPåVent.oppgaver).hasSize(2)
        assertThat(søkMedUtvidetFilterHastesøk.oppgaver).hasSize(1)
        assertThat(søkMedUtvidetFilterVentefristUtløpt.oppgaver).hasSize(1)
        assertThat(merEnnSøkEks.oppgaver).hasSize(0)
        assertThat(merEnnSøkInk.oppgaver).hasSize(1)
    }

    @Test
    fun `fom og tom i utvidet filter filtrerer på behandling opprettet`() {
        val innenforRange = opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            behandlingOpprettet = LocalDateTime.of(2024, 1, 15, 12, 0)
        )
        opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            behandlingOpprettet = LocalDateTime.of(2024, 1, 9, 12, 0)
        )
        opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            behandlingOpprettet = LocalDateTime.of(2024, 1, 21, 12, 0)
        )

        val resultat = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            utvidetOppgavelisteFilter = UtvidetOppgavelisteFilter(
                fom = LocalDate.of(2024, 1, 10),
                tom = LocalDate.of(2024, 1, 20)
            ),
        )

        assertThat(resultat.oppgaver.map { it.id }).containsExactly(innenforRange.id)
    }

    @Test
    fun `kø-filter med behandling opprettet fom og tom er inklusivt på begge dager`() {
        val førFom = opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            behandlingOpprettet = LocalDateTime.of(2025, 1, 9, 23, 59)
        )
        val påFom = opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            behandlingOpprettet = LocalDateTime.of(2025, 1, 10, 0, 0)
        )
        val påTom = opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            behandlingOpprettet = LocalDateTime.of(2025, 1, 20, 23, 59)
        )
        val etterTom = opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            behandlingOpprettet = LocalDateTime.of(2025, 1, 21, 0, 0)
        )

        val medBeggeGrenser = finnAlleOppgaver(
            filter(
                enheter = setOf(ENHET_NAV_ENEBAKK),
                behandlingOpprettetFom = LocalDate.of(2025, 1, 10),
                behandlingOpprettetTom = LocalDate.of(2025, 1, 20),
            )
        )
        assertThat(medBeggeGrenser.oppgaver.map { it.id }).containsExactlyInAnyOrder(påFom.id, påTom.id)

        val kunFom = finnAlleOppgaver(
            filter(enheter = setOf(ENHET_NAV_ENEBAKK), behandlingOpprettetFom = LocalDate.of(2025, 1, 10))
        )
        assertThat(kunFom.oppgaver.map { it.id }).containsExactlyInAnyOrder(påFom.id, påTom.id, etterTom.id)

        val kunTom = finnAlleOppgaver(
            filter(enheter = setOf(ENHET_NAV_ENEBAKK), behandlingOpprettetTom = LocalDate.of(2025, 1, 20))
        )
        assertThat(kunTom.oppgaver.map { it.id }).containsExactlyInAnyOrder(førFom.id, påFom.id, påTom.id)
    }

    @Test
    fun `beløpMerEnn filter er inklusiv - inkluderer tilbakekrevingsoppgaver med eksakt beløp`() {
        val tilbakekrevingOppgave = opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            behandlingstype = Behandlingstype.TILBAKEKREVING
        )
        opprettTilbakekrevingVars(
            tilbakekrevingOppgave.id,
            BigDecimal("1000.00"),
            "http://tilbakekreving.nav.no/oppgave/12345"
        )

        val filterEksaktBeløp = UtvidetOppgavelisteFilter(beløpMerEnn = BigDecimal("1000.00"))
        val filterOverBeløp = UtvidetOppgavelisteFilter(beløpMerEnn = BigDecimal("1000.01"))
        val filterUnderBeløp = UtvidetOppgavelisteFilter(beløpMerEnn = BigDecimal("999.99"))

        val resultatEksakt = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            utvidetOppgavelisteFilter = filterEksaktBeløp,
        )
        val resultatOver = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            utvidetOppgavelisteFilter = filterOverBeløp,
        )
        val resultatUnder = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            utvidetOppgavelisteFilter = filterUnderBeløp,
        )

        assertThat(resultatEksakt.oppgaver).hasSize(1)
        assertThat(resultatOver.oppgaver).hasSize(0)
        assertThat(resultatUnder.oppgaver).hasSize(1)
    }

    @Test
    fun `beløpMindreEnn filter er inklusiv - inkluderer tilbakekrevingsoppgaver med eksakt beløp`() {
        val tilbakekrevingOppgave = opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            behandlingstype = Behandlingstype.TILBAKEKREVING
        )
        opprettTilbakekrevingVars(
            tilbakekrevingOppgave.id,
            BigDecimal("1000.00"),
            "http://tilbakekreving.nav.no/oppgave/12345"
        )

        val filterEksaktBeløp = UtvidetOppgavelisteFilter(beløpMindreEnn = BigDecimal("1000.00"))
        val filterOverBeløp = UtvidetOppgavelisteFilter(beløpMindreEnn = BigDecimal("1000.01"))
        val filterUnderBeløp = UtvidetOppgavelisteFilter(beløpMindreEnn = BigDecimal("999.99"))

        val resultatEksakt = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            utvidetOppgavelisteFilter = filterEksaktBeløp,
        )
        val resultatOver = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            utvidetOppgavelisteFilter = filterOverBeløp,
        )
        val resultatUnder = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            utvidetOppgavelisteFilter = filterUnderBeløp,
        )

        assertThat(resultatEksakt.oppgaver).hasSize(1)
        assertThat(resultatOver.oppgaver).hasSize(1)
        assertThat(resultatUnder.oppgaver).hasSize(0)
    }

    @Test
    fun `beløpMerEnn og beløpMindreEnn kan kombineres som range-filter for tilbakekrevingsoppgaver`() {
        val tilbakekrevingOppgave = opprettOppgaveMedDataSource(
            enhet = ENHET_NAV_ENEBAKK,
            behandlingstype = Behandlingstype.TILBAKEKREVING
        )
        opprettTilbakekrevingVars(
            tilbakekrevingOppgave.id,
            BigDecimal("1000.00"),
            "http://tilbakekreving.nav.no/oppgave/12345"
        )

        val filterInkludert = UtvidetOppgavelisteFilter(
            beløpMerEnn = BigDecimal("500.00"),
            beløpMindreEnn = BigDecimal("1500.00"),
        )
        val filterEksluderPgaMerEnn = UtvidetOppgavelisteFilter(
            beløpMerEnn = BigDecimal("1500.00"),
            beløpMindreEnn = BigDecimal("2000.00"),
        )
        val filterEksluderPgaMindreEnn = UtvidetOppgavelisteFilter(
            beløpMerEnn = BigDecimal("100.00"),
            beløpMindreEnn = BigDecimal("500.00"),
        )

        val resultatInkludert = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            utvidetOppgavelisteFilter = filterInkludert,
        )
        val resultatEksluderPgaMerEnn = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            utvidetOppgavelisteFilter = filterEksluderPgaMerEnn,
        )
        val resultatEksluderPgaMindreEnn = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
            utvidetOppgavelisteFilter = filterEksluderPgaMindreEnn,
        )

        assertThat(resultatInkludert.oppgaver).hasSize(1)
        assertThat(resultatEksluderPgaMerEnn.oppgaver).hasSize(0)
        assertThat(resultatEksluderPgaMindreEnn.oppgaver).hasSize(0)
    }

    @Test
    fun `Kan bruke utvidet filter i kombinasjon med kø-filter`() {
        val oppgaveLovvalg = opprettOppgaveMedDataSource(
            enhet = "4491",
            behandlingstype = Behandlingstype.FØRSTEGANGSBEHANDLING,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.AVKLAR_LOVVALG_MEDLEMSKAP.kode.name)
        )
        opprettOppgaveMedDataSource(
            enhet = "4491",
            behandlingstype = Behandlingstype.FØRSTEGANGSBEHANDLING,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.FASTSETT_BEREGNINGSTIDSPUNKT.kode.name)
        )

        opprettOppgaveMedDataSource(
            enhet = "4491",
            behandlingstype = Behandlingstype.FØRSTEGANGSBEHANDLING,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.FATTE_VEDTAK.kode.name)
        )

        val oppgaveSkrivBrevBeslutter = opprettOppgaveMedDataSource(
            enhet = "4491",
            behandlingstype = Behandlingstype.FØRSTEGANGSBEHANDLING,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.SKRIV_VEDTAKSBREV.kode.name)
        )

        // Lovvalg-medlemskap-kø skal bare inneholde lovvalgsoppgaven
        val oppgavelisteLovvalg = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(
                enheter = setOf("4491"),
                avklaringsbehovKoder = setOf(Definisjon.AVKLAR_LOVVALG_MEDLEMSKAP.kode.name)
            ),
            paging = null,
            utvidetOppgavelisteFilter = UtvidetOppgavelisteFilter(
                årsaker = setOf(),
                behandlingstyper = setOf(Behandlingstype.FØRSTEGANGSBEHANDLING),
                fom = LocalDate.of(2020, 1, 1),
                tom = LocalDate.now().plusDays(1),
                avklaringsbehovKoder = emptySet(),
            ),
        )

        assertThat(oppgavelisteLovvalg.oppgaver).hasSize(1)
        assertThat(oppgavelisteLovvalg.oppgaver.first().id).isEqualTo(oppgaveLovvalg.id)

        val oppgavelisteHeleNAY = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(enheter = setOf("4491"), avklaringsbehovKoder = emptySet()),
            paging = null,
            utvidetOppgavelisteFilter = UtvidetOppgavelisteFilter(
                årsaker = setOf(),
                behandlingstyper = setOf(Behandlingstype.FØRSTEGANGSBEHANDLING),
                fom = LocalDate.of(2020, 1, 1),
                tom = LocalDate.now().plusDays(1),
                avklaringsbehovKoder = emptySet(),
            ),
        )

        assertThat(oppgavelisteHeleNAY.oppgaver).hasSize(4)

        val oppgavelisteBeslutter = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(
                enheter = setOf("4491"), avklaringsbehovKoder = setOf(
                    Definisjon.FATTE_VEDTAK.kode.name,
                    Definisjon.SKRIV_VEDTAKSBREV.kode.name
                )
            ),
            paging = null,
            utvidetOppgavelisteFilter = UtvidetOppgavelisteFilter(
                årsaker = setOf(),
                behandlingstyper = setOf(Behandlingstype.FØRSTEGANGSBEHANDLING),
                fom = LocalDate.of(2020, 1, 1),
                tom = LocalDate.now().plusDays(1),
                avklaringsbehovKoder = emptySet(),
            ),
        )

        assertThat(oppgavelisteBeslutter.oppgaver).hasSize(2)

        // Skal kunne filtrere beslutter-køen på spesifikk beslutter-oppgave
        val oppgavelisteBeslutterBareVedtaksbrev = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(
                enheter = setOf("4491"), avklaringsbehovKoder = setOf(
                    Definisjon.FATTE_VEDTAK.kode.name,
                    Definisjon.SKRIV_VEDTAKSBREV.kode.name
                )
            ),
            paging = null,
            utvidetOppgavelisteFilter = UtvidetOppgavelisteFilter(
                årsaker = setOf(),
                behandlingstyper = setOf(Behandlingstype.FØRSTEGANGSBEHANDLING),
                fom = LocalDate.of(2020, 1, 1),
                tom = LocalDate.now().plusDays(1),
                avklaringsbehovKoder = setOf(Definisjon.SKRIV_VEDTAKSBREV.kode.name),
            ),
        )
        assertThat(oppgavelisteBeslutterBareVedtaksbrev.oppgaver).hasSize(1)
        assertThat(oppgavelisteBeslutterBareVedtaksbrev.oppgaver.first().id).isEqualTo(oppgaveSkrivBrevBeslutter.id)

        // Om man prøver å filtrere på en avklaringsbehovkode som ikke er i køen, returneres ingen oppgaver
        val oppgavelisteRequestInkonsistenteverdier = finnAlleOppgaverMedUtvidetFilter(
            filter = filter(
                enheter = setOf("4491"), avklaringsbehovKoder = setOf(
                    Definisjon.FATTE_VEDTAK.kode.name,
                    Definisjon.SKRIV_VEDTAKSBREV.kode.name
                )
            ),
            paging = null,
            utvidetOppgavelisteFilter = UtvidetOppgavelisteFilter(
                årsaker = setOf(),
                behandlingstyper = setOf(Behandlingstype.FØRSTEGANGSBEHANDLING),
                fom = LocalDate.of(2020, 1, 1),
                tom = LocalDate.now().plusDays(1),
                avklaringsbehovKoder = setOf(Definisjon.AVKLAR_SYKDOM.kode.name),
            ),
        )

        assertThat(oppgavelisteRequestInkonsistenteverdier.oppgaver).isEmpty()
    }

    @Test
    fun `Skal finne oppgaver knyttet til oppfølgingsenhet dersom den er satt`() {
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK)
        val oppgaveId2 =
            opprettOppgaveMedDataSource(enhet = ENHET_NAV_LØRENSKOG, oppfølgingsenhet = ENHET_NAV_LILLESTRØM)
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_LØRENSKOG)

        val oppgaver = finnLedigeOppgaver(filter(enheter = setOf(ENHET_NAV_LILLESTRØM))).oppgaver

        assertThat(oppgaver).hasSize(1)
        assertThat(oppgaver.map { it.id }).contains(oppgaveId2.id)
    }

    @Test
    fun `skal markere oppgave med uleste dokumenter`() {
        val oppgaveId = opprettOppgaveMedDataSource(harUlesteDokumenter = true)
        val oppgave = dataSource.transaction { connection ->
            OppgaveRepository(connection).hentOppgave(oppgaveId.id)
        }

        assertThat(oppgave.harUlesteDokumenter).isTrue
    }

    @Test
    fun `skal hente nyeste aktive oppgave`() {
        val behandlingRef = BehandlingReferanse(UUID.randomUUID())
        opprettOppgaveMedDataSource(behandlingRef = behandlingRef.referanse)
        val oppgaveNyeste =
            opprettOppgaveMedDataSource(
                behandlingRef = behandlingRef.referanse,
                avklaringsbehovKode = AvklaringsbehovKode("2000")
            )
        val oppgave = dataSource.transaction { connection ->
            OppgaveRepository(connection).hentAktivOppgave(behandlingRef)
        }

        assertThat(oppgave?.behandlingRef).isEqualTo(behandlingRef.referanse)
        assertThat(oppgave?.id).isEqualTo(oppgaveNyeste.id)
    }

    @Test
    fun `skal returne null hvis ingen aktiv oppgave finnes`() {
        val behandlingRef = BehandlingReferanse(UUID.randomUUID())
        opprettOppgaveMedDataSource(behandlingRef = behandlingRef.referanse, status = Status.AVSLUTTET)
        val oppgave = dataSource.transaction { connection ->
            OppgaveRepository(connection).hentAktivOppgave(behandlingRef)
        }

        assertThat(oppgave).isNull()
    }


    @Test
    fun `Oppgaver med hastemarkering skal ligge først etter sortering`() {
        val hasteBehandlingref1 = UUID.randomUUID()
        val hasteBehandlingref2 = UUID.randomUUID()
        val hasteBehandlingref3 = UUID.randomUUID()
        val avslag11_5Behandlingref = UUID.randomUUID()
        markerHasteOppgave(hasteBehandlingref1)
        markerHasteOppgave(hasteBehandlingref2)
        markerHasteOppgave(hasteBehandlingref3)
        markerOppgave(avslag11_5Behandlingref, MarkeringForBehandling.AVSLAG_11_5)
        val hasteOppgave1 = opprettOppgaveMedDataSource(
            behandlingRef = hasteBehandlingref1,
            enhet = ENHET_NAV_ENEBAKK,
            behandlingOpprettet = LocalDateTime.now().minusDays(4)
        )
        val hasteOppgave2 = opprettOppgaveMedDataSource(
            behandlingRef = hasteBehandlingref2,
            enhet = ENHET_NAV_ENEBAKK,
            behandlingOpprettet = LocalDateTime.now().minusDays(3)
        )
        val hasteOppgave3 = opprettOppgaveMedDataSource(
            behandlingRef = hasteBehandlingref3,
            enhet = ENHET_NAV_ENEBAKK,
            behandlingOpprettet = LocalDateTime.now().minusDays(1)
        )
        val vanligOppgave1 =
            opprettOppgaveMedDataSource(
                enhet = ENHET_NAV_ENEBAKK,
                behandlingOpprettet = LocalDateTime.now().minusDays(10)
            )

        opprettOppgaveMedDataSource(
            behandlingRef = avslag11_5Behandlingref,
            enhet = ENHET_NAV_ENEBAKK,
            behandlingOpprettet = LocalDateTime.now()
        )

        val vanligOppgave2 =
            opprettOppgaveMedDataSource(
                enhet = ENHET_NAV_ENEBAKK,
                behandlingOpprettet = LocalDateTime.now().plusDays(10)
            )
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK)


        val søkMedPaging2PåBehandlingOpprettetNyesteFørst =
            finnLedigeOppgaver(
                filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
                paging = Paging(1, 2),
                sortBy = OppgaveSorteringFelt.BEHANDLING_OPPRETTET,
                rekkefølge = OppgaveSorteringRekkefølge.DESC
            )

        // forventer to hastemarkeringer, selv om en vanlig oppgave egentlig er nyest
        assertThat(søkMedPaging2PåBehandlingOpprettetNyesteFørst.oppgaver).hasSize(2)
        assertThat(søkMedPaging2PåBehandlingOpprettetNyesteFørst.oppgaver[0].id).isEqualTo(hasteOppgave3.id)
        assertThat(søkMedPaging2PåBehandlingOpprettetNyesteFørst.oppgaver[1].id).isEqualTo(hasteOppgave2.id)
        assertThat(søkMedPaging2PåBehandlingOpprettetNyesteFørst.antallGjenstaaende).isEqualTo(5)

        val søkMedPaging5PåBehandlingOpprettetNyesteFørst =
            finnLedigeOppgaver(
                filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
                paging = Paging(1, 5),
                sortBy = OppgaveSorteringFelt.BEHANDLING_OPPRETTET,
                rekkefølge = OppgaveSorteringRekkefølge.DESC
            )

        // forventer de tre hastemarkeringene øverst, så den nyeste av de vanlige oppgavene
        assertThat(søkMedPaging5PåBehandlingOpprettetNyesteFørst.oppgaver[0].id).isEqualTo(hasteOppgave3.id)
        assertThat(søkMedPaging5PåBehandlingOpprettetNyesteFørst.oppgaver[3].id).isEqualTo(vanligOppgave2.id)
        assertThat(søkMedPaging5PåBehandlingOpprettetNyesteFørst.antallGjenstaaende).isEqualTo(2)

        val søkMedPaging10PåBehandlingOpprettetEldsteFørst =
            finnLedigeOppgaver(
                filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
                paging = Paging(1, 10),
                sortBy = OppgaveSorteringFelt.BEHANDLING_OPPRETTET,
                rekkefølge = OppgaveSorteringRekkefølge.ASC
            )

        assertThat(søkMedPaging10PåBehandlingOpprettetEldsteFørst.oppgaver[0].id).isEqualTo(hasteOppgave1.id)
        assertThat(søkMedPaging10PåBehandlingOpprettetEldsteFørst.oppgaver[3].id).isEqualTo(vanligOppgave1.id)
    }

    @Test
    fun `Når hastemarkering fjernes skal oppgave ikke ligge først etter sortering lenger`() {
        val hasteBehandlingref1 = UUID.randomUUID()
        markerHasteOppgave(hasteBehandlingref1)
        val hasteOppgave = opprettOppgaveMedDataSource(
            behandlingRef = hasteBehandlingref1,
            enhet = ENHET_NAV_ENEBAKK,
            behandlingOpprettet = LocalDateTime.now().minusDays(10)
        )

        val vanligOppgave =
            opprettOppgaveMedDataSource(
                enhet = ENHET_NAV_ENEBAKK,
                behandlingOpprettet = LocalDateTime.now().minusDays(4)
            )

        val søkPåBehandlingOpprettetNyesteFørst =
            finnLedigeOppgaver(
                filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
                sortBy = OppgaveSorteringFelt.BEHANDLING_OPPRETTET,
                rekkefølge = OppgaveSorteringRekkefølge.DESC
            )

        assertThat(søkPåBehandlingOpprettetNyesteFørst.oppgaver.first().oppgaveId()).isEqualTo(hasteOppgave)
        assertThat(søkPåBehandlingOpprettetNyesteFørst.oppgaver.last().oppgaveId()).isEqualTo(vanligOppgave)

        // fjerner hastemarkering
        fjernHastemarkering(hasteBehandlingref1)

        val søkPåBehandlingOpprettetNyesteFørst2 =
            finnLedigeOppgaver(
                filter(enheter = setOf(ENHET_NAV_ENEBAKK)),
                sortBy = OppgaveSorteringFelt.BEHANDLING_OPPRETTET,
                rekkefølge = OppgaveSorteringRekkefølge.DESC
            )

        assertThat(søkPåBehandlingOpprettetNyesteFørst2.oppgaver.first().oppgaveId()).isEqualTo(vanligOppgave)
        assertThat(søkPåBehandlingOpprettetNyesteFørst2.oppgaver.last().oppgaveId()).isEqualTo(hasteOppgave)
    }

    @Test
    fun `Skal filtrere oppgaver basert på én markeringstype`() {
        val hasteRef = UUID.randomUUID()
        val avslag115Ref = UUID.randomUUID()
        val ingenMarkeringRef = UUID.randomUUID()

        val hasteOppgave = opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = hasteRef)
        val avslag115Oppgave = opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = avslag115Ref)
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = ingenMarkeringRef)

        markerOppgave(hasteRef, MarkeringForBehandling.HASTER)
        markerOppgave(avslag115Ref, MarkeringForBehandling.AVSLAG_11_5)

        val hasterResultat = finnAlleOppgaver(
            filter(
                enheter = setOf(ENHET_NAV_ENEBAKK),
                inkluderteMarkeringer = setOf(MarkeringForBehandling.HASTER)
            )
        )
        assertThat(hasterResultat.oppgaver.map { it.id }).containsExactly(hasteOppgave.id)

        val avslagResultat = finnAlleOppgaver(
            filter(
                enheter = setOf(ENHET_NAV_ENEBAKK),
                inkluderteMarkeringer = setOf(MarkeringForBehandling.AVSLAG_11_5)
            )
        )
        assertThat(avslagResultat.oppgaver.map { it.id }).containsExactly(avslag115Oppgave.id)
    }

    @Test
    fun `Skal filtrere oppgaver basert på flere markeringstyper`() {
        val hasteRef = UUID.randomUUID()
        val spesialRef = UUID.randomUUID()
        val ingenMarkeringRef = UUID.randomUUID()

        val hasteOppgave = opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = hasteRef)
        val avslag115Oppgave = opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = spesialRef)
        opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = ingenMarkeringRef)

        markerOppgave(hasteRef, MarkeringForBehandling.HASTER)
        markerOppgave(spesialRef, MarkeringForBehandling.AVSLAG_11_5)

        val resultat = finnAlleOppgaver(
            filter(
                enheter = setOf(ENHET_NAV_ENEBAKK),
                inkluderteMarkeringer = setOf(MarkeringForBehandling.HASTER, MarkeringForBehandling.AVSLAG_11_5)
            )
        )

        assertThat(resultat.oppgaver).hasSize(2)
        assertThat(resultat.oppgaver.map { it.id }).containsExactlyInAnyOrder(hasteOppgave.id, avslag115Oppgave.id)
    }

    @Test
    fun `Tom markeringsliste i filter returnerer alle oppgaver uavhengig av markering`() {
        val hasteRef = UUID.randomUUID()
        val ingenMarkeringRef = UUID.randomUUID()

        val hasteOppgave = opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = hasteRef)
        val umarkertOppgave = opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = ingenMarkeringRef)

        markerOppgave(hasteRef, MarkeringForBehandling.HASTER)

        val resultat = finnAlleOppgaver(
            filter(enheter = setOf(ENHET_NAV_ENEBAKK), inkluderteMarkeringer = emptySet())
        )

        assertThat(resultat.oppgaver).hasSize(2)
        assertThat(resultat.oppgaver.map { it.id }).containsExactlyInAnyOrder(hasteOppgave.id, umarkertOppgave.id)
    }

    @Test
    fun `Skal ekskludere oppgaver med gitt markeringstype fra filter`() {
        val hasteRef = UUID.randomUUID()
        val avslag115Ref = UUID.randomUUID()
        val ingenMarkeringRef = UUID.randomUUID()

        val avslag115Oppgave = opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = avslag115Ref)
        val umarkertOppgave = opprettOppgaveMedDataSource(enhet = ENHET_NAV_ENEBAKK, behandlingRef = ingenMarkeringRef)

        markerOppgave(hasteRef, MarkeringForBehandling.HASTER)
        markerOppgave(avslag115Ref, MarkeringForBehandling.AVSLAG_11_5)

        // Ekskluder HASTER — skal returnere avslag115 og umarkert, men ikke haste
        val utenHaste = finnAlleOppgaver(
            filter(
                enheter = setOf(ENHET_NAV_ENEBAKK),
                ekskluderteMarkeringer = setOf(MarkeringForBehandling.HASTER)
            )
        )
        assertThat(utenHaste.oppgaver).hasSize(2)
        assertThat(utenHaste.oppgaver.map { it.id }).containsExactlyInAnyOrder(avslag115Oppgave.id, umarkertOppgave.id)

        // Ekskluder begge — skal kun returnere umarkert
        val utenBegge = finnAlleOppgaver(
            filter(
                enheter = setOf(ENHET_NAV_ENEBAKK),
                ekskluderteMarkeringer = setOf(MarkeringForBehandling.HASTER, MarkeringForBehandling.AVSLAG_11_5)
            )
        )
        assertThat(utenBegge.oppgaver).hasSize(1)
        assertThat(utenBegge.oppgaver.map { it.id }).containsExactly(umarkertOppgave.id)
    }

    @Test
    fun `Skal ikke reservere avsluttet oppgave`() {
        val oppgaveId = opprettOppgave(status = Status.AVSLUTTET, dataSource = dataSource)

        assertThrows<FeilVersjonException> {
            reserverOppgave(oppgaveId, "saksbehandler1")
        }

        dataSource.transaction { connection ->
            val lagret = OppgaveRepository(connection).hentOppgave(oppgaveId.id)
            assertThat(lagret.status).isEqualTo(Status.AVSLUTTET)
            assertThat(lagret.reservertAv).isNull()
            assertThat(lagret.reservertTidspunkt).isNull()
            assertThat(lagret.versjon).isEqualTo(oppgaveId.versjon)
        }
    }

    private fun avsluttOppgave(oppgaveId: OppgaveId) {
        dataSource.transaction { connection ->
            OppgaveRepository(connection).avsluttOppgave(oppgaveId, "test")
        }
    }

    private fun reserverOppgave(oppgaveId: OppgaveId, ident: String, navn: String? = null) {
        return dataSource.transaction { connection ->
            OppgaveRepository(connection).reserverOppgave(oppgaveId, ident, ident, navn)
        }
    }

    private fun avreserverOppgave(oppgaveId: OppgaveId, ident: String) {
        dataSource.transaction { connection ->
            OppgaveRepository(connection).avreserverOppgave(oppgaveId, ident)
        }
    }

    private fun mineOppgaver(ident: String): List<Oppgave> {
        return dataSource.transaction { connection ->
            OppgaveRepository(connection).hentMineOppgaver(ident)
        }
    }

    private fun finnLedigeOppgaver(
        filter: Filter,
        paging: Paging? = null,
        sortBy: OppgaveSorteringFelt? = null,
        rekkefølge: OppgaveSorteringRekkefølge = OppgaveSorteringRekkefølge.ASC,
    ): OppgaveRepository.FinnOppgaverDto {
        return dataSource.transaction(readOnly = true) { connection ->
            OppgaveRepository(connection).finnOppgaver(
                filter,
                paging = paging,
                kunLedigeOppgaver = true,
                sortBy = sortBy,
                rekkefølge = rekkefølge,
                hastemarkeringerFørst = true
            )
        }
    }

    private fun finnAlleOppgaver(filter: Filter, paging: Paging? = null): OppgaveRepository.FinnOppgaverDto {
        return dataSource.transaction(readOnly = true) { connection ->
            OppgaveRepository(connection).finnOppgaver(
                filter,
                paging = paging,
                kunLedigeOppgaver = false,
                hastemarkeringerFørst = true
            )
        }
    }

    private fun finnAlleOppgaverMedSortering(
        filter: Filter,
        paging: Paging? = null,
        sortBy: OppgaveSorteringFelt,
        sortOrder: OppgaveSorteringRekkefølge
    ): OppgaveRepository.FinnOppgaverDto {
        return dataSource.transaction(readOnly = true) { connection ->
            OppgaveRepository(connection).finnOppgaver(
                filter,
                paging = paging,
                kunLedigeOppgaver = false,
                sortBy = sortBy,
                rekkefølge = sortOrder,
                hastemarkeringerFørst = true
            )
        }
    }

    private fun finnAlleOppgaverMedUtvidetFilter(
        filter: Filter,
        paging: Paging? = null,
        utvidetOppgavelisteFilter: UtvidetOppgavelisteFilter
    ): OppgaveRepository.FinnOppgaverDto {
        // Kombinerer filtre på samme måte som i OppgavelisteService
        val avklaringsbehovKoder = utledAvklaringsbehovKoderForUtvidetFilter(
            filter.avklaringsbehovKoder,
            utvidetOppgavelisteFilter.avklaringsbehovKoder
        )
        if (avklaringsbehovKoder.isEmpty() && utvidetOppgavelisteFilter.avklaringsbehovKoder.isNotEmpty() && filter.avklaringsbehovKoder.isNotEmpty()) {
            return OppgaveRepository.FinnOppgaverDto(
                oppgaver = emptyList(),
                antallGjenstaaende = 0,
                antallTotalt = 0
            )
        }
        val kombinertFilter = filter.copy(
            behandlingstyper = utvidetOppgavelisteFilter.behandlingstyper,
            avklaringsbehovKoder = avklaringsbehovKoder,
        )
        return dataSource.transaction(readOnly = true) { connection ->
            OppgaveRepository(connection).finnOppgaver(
                filter = kombinertFilter,
                paging = paging,
                kunLedigeOppgaver = false,
                utvidetFilter = utvidetOppgavelisteFilter,
                hastemarkeringerFørst = true
            )
        }
    }

    private fun finnOppgaverForSak(saksnummer: String): List<Oppgave> {
        return dataSource.transaction(readOnly = true) { connection ->
            OppgaveRepository(connection).finnOppgaverGittSaksnummer(saksnummer)
        }
    }

    private fun markerHasteOppgave(hasterBehandlingsref: UUID) {
        dataSource.transaction { connection ->
            val markeringRepository = MarkeringRepository(connection)
            markeringRepository.lagreMarkeringHendelse(
                hasterBehandlingsref,
                Markering(
                    MarkeringForBehandling.HASTER,
                    "haster",
                    opprettetAv = "me",
                    opprettetTidspunkt = LocalDateTime.now(),
                    hendelseType = MarkeringHendelseType.OPPRETTET
                )
            )
        }
    }

    private fun fjernHastemarkering(hasterBehandlingsref: UUID) {
        dataSource.transaction { connection ->
            val markeringRepository = MarkeringRepository(connection)
            markeringRepository.lagreMarkeringHendelse(
                hasterBehandlingsref,
                Markering(
                    MarkeringForBehandling.HASTER,
                    "haster",
                    opprettetAv = "me",
                    opprettetTidspunkt = LocalDateTime.now(),
                    hendelseType = MarkeringHendelseType.FJERNET
                )
            )
        }
    }

    private fun markerOppgave(behandlingRef: UUID, markeringType: MarkeringForBehandling) {
        dataSource.transaction { connection ->
            MarkeringRepository(connection).lagreMarkeringHendelse(
                behandlingRef,
                Markering(
                    markeringType,
                    "begrunnelse",
                    "test",
                    opprettetTidspunkt = LocalDateTime.now(),
                    hendelseType = MarkeringHendelseType.OPPRETTET
                )
            )
        }
    }

    private fun settUtløptVentefrist(oppgave: Oppgave, utløptVentefrist: LocalDate?) {
        return dataSource.transaction { connection ->
            OppgaveRepository(connection).oppdatereOppgave(
                oppgaveId = oppgave.oppgaveId(),
                endretAvIdent = "z123",
                utløptVentefrist = utløptVentefrist,
                personIdent = oppgave.personIdent,
                enhet = oppgave.enhet,
                oppfølgingsenhet = oppgave.oppfølgingsenhet,
                vurderingsbehov = oppgave.vurderingsbehov,
                harFortroligAdresse = oppgave.harFortroligAdresse,
                erSkjermet = oppgave.erSkjermet == true,
                harUlesteDokumenter = oppgave.harUlesteDokumenter == true,
                returInformasjon = null,
                påVentTil = null,
                påVentÅrsak = null,
                påVentBegrunnelse = null,
                veilederArbeid = null,
                veilederSykdom = null
            )
        }
    }

    private fun hentOppgave(oppgaveId: OppgaveId): Oppgave {
        return dataSource.transaction { connection ->
            OppgaveRepository(connection).hentOppgave(oppgaveId.id)
        }
    }

    private fun filter(
        avklaringsbehovKoder: Set<String> = emptySet(),
        behandlingstyper: Set<Behandlingstype> = emptySet(),
        enheter: Set<String> = emptySet(),
        veileder: String? = null,
        inkluderteMarkeringer: Set<MarkeringForBehandling> = emptySet(),
        ekskluderteMarkeringer: Set<MarkeringForBehandling> = emptySet(),
        type: FilterType = FilterType.GENERELL,
        kunMedGjenståendeSykedager: Boolean = false,
        behandlingOpprettetFom: LocalDate? = null,
        behandlingOpprettetTom: LocalDate? = null,
        kunKantIKant: Boolean = false,
        kravdatoFom: LocalDate? = null,
        kravdatoTom: LocalDate? = null,
    ): Filter {
        return Filter(
            id = 1,
            navn = "navn",
            beskrivelse = "beskrivelse",
            behandlingOpprettetFom = behandlingOpprettetFom,
            behandlingOpprettetTom = behandlingOpprettetTom,
            kunKantIKant = kunKantIKant,
            kravdatoFom = kravdatoFom,
            kravdatoTom = kravdatoTom,
            avklaringsbehovKoder = avklaringsbehovKoder,
            behandlingstyper = behandlingstyper,
            enheter = enheter,
            veileder = veileder,
            inkluderteMarkeringer = inkluderteMarkeringer,
            ekskluderteMarkeringer = ekskluderteMarkeringer,
            type = type,
            kunMedGjenståendeSykedager = kunMedGjenståendeSykedager,
            opprettetAv = "saksbehandler",
            opprettetTidspunkt = LocalDateTime.now().minusDays(10),
            endretAv = "saksbehandler",
            endretTidspunkt = LocalDateTime.now().minusDays(5)
        )
    }

    private fun opprettOppgaveMedDataSource(
        saksnummer: String = "123",
        behandlingRef: UUID = UUID.randomUUID(),
        status: Status = Status.OPPRETTET,
        avklaringsbehovKode: AvklaringsbehovKode = AvklaringsbehovKode("1000"),
        enhet: String = no.nav.aap.oppgave.ENHET_NAV_LØRENSKOG,
        oppfølgingsenhet: String? = null,
        veilederArbeid: String? = null,
        veilederSykdom: String? = null,
        behandlingOpprettet: LocalDateTime = LocalDateTime.now(),
        harUlesteDokumenter: Boolean = false,
        påVentTil: LocalDate? = null,
        påVentÅrsak: String? = null,
        venteBegrunnelse: String? = null,
        returInformasjon: ReturInfo? = null,
        behandlingstype: Behandlingstype = Behandlingstype.FØRSTEGANGSBEHANDLING
    ): OppgaveId = opprettOppgave(
        saksnummer = saksnummer,
        behandlingRef = behandlingRef,
        status = status,
        avklaringsbehovKode = avklaringsbehovKode,
        enhet = enhet,
        oppfølgingsenhet = oppfølgingsenhet,
        veilederArbeid = veilederArbeid,
        veilederSykdom = veilederSykdom,
        behandlingOpprettet = behandlingOpprettet,
        harUlesteDokumenter = harUlesteDokumenter,
        påVentTil = påVentTil,
        påVentÅrsak = påVentÅrsak,
        venteBegrunnelse = venteBegrunnelse,
        returInformasjon = returInformasjon,
        dataSource = dataSource,
        behandlingstype = behandlingstype
    )

}
