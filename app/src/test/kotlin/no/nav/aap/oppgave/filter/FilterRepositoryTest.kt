package no.nav.aap.oppgave.filter

import no.nav.aap.behandlingsflyt.kontrakt.avklaringsbehov.Definisjon
import no.nav.aap.komponenter.dbconnect.transaction
import no.nav.aap.komponenter.dbtest.TestDataSource
import no.nav.aap.oppgave.verdityper.Behandlingstype
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import java.time.LocalDate
import java.time.LocalDateTime

@Execution(ExecutionMode.SAME_THREAD)
internal class FilterRepositoryTest {

    companion object {
        private lateinit var dataSource: TestDataSource

        @BeforeAll
        @JvmStatic
        fun setup() {
            dataSource = TestDataSource()
        }

        @AfterAll
        @JvmStatic
        fun tearDown() = dataSource.close()
    }

    @AfterEach
    fun afterEach() {
        @Suppress("SqlWithoutWhere")
        dataSource.transaction {
            it.execute("DELETE FROM FILTER_AVKLARINGSBEHOVTYPE")
            it.execute("DELETE FROM FILTER_BEHANDLINGSTYPE")
            it.execute("DELETE FROM FILTER_ENHET")
            it.execute("DELETE FROM FILTER")
        }
    }

    @Test
    fun `Opprett enkelt filter og hent det ut igjen`() {
        dataSource.transaction { connection ->
            val filterRepo = FilterRepository(connection)
            val nyttFilter = OpprettFilter(
                navn = "Basic filter",
                beskrivelse = "Basic filter",
                opprettetAv = "test",
                opprettetTidspunkt = LocalDateTime.now()
            )
            val antallFilterFørTest = filterRepo.hentAlle().size
            val filterId = filterRepo.opprett(nyttFilter)

            val filter = filterRepo.hent(filterId)
            assertThat(filter).isNotNull()
            assertThat(filter!!.navn).isEqualTo("Basic filter")

            val alleFilter = filterRepo.hentAlle()
            assertThat(alleFilter).hasSize(antallFilterFørTest + 1)
        }
    }

    @Test
    fun `Kan opprette enhetsspesifikt filter`() {
        dataSource.transaction { connection ->
            val filterRepo = FilterRepository(connection)
            val nyttFilter = OpprettFilter(
                navn = "Filter for enhet",
                beskrivelse = "Filter for enhet",
                opprettetAv = "test",
                opprettetTidspunkt = LocalDateTime.now(),
                enhetFilter = listOf(EnhetFilter("1234", Filtermodus.INKLUDER))
            )
            val antallFilterFørTest = filterRepo.hentAlle().size
            val filterId = filterRepo.opprett(nyttFilter)

            val ekskludertFilter = OpprettFilter(
                navn = "Ikke 1234",
                beskrivelse = "Filter som ikke 1234 har tilgang til",
                opprettetAv = "test",
                opprettetTidspunkt = LocalDateTime.now(),
                enhetFilter = listOf(
                    EnhetFilter("ALLE", Filtermodus.INKLUDER),
                    EnhetFilter("1234", Filtermodus.EKSKLUDER)
                )
            )
            filterRepo.opprett(ekskludertFilter)

            val filtre = filterRepo.hentForEnheter(listOf("1234"))
            assertThat(filtre).hasSize(antallFilterFørTest + 1)
            assertThat(filtre.first().navn).isEqualTo("Filter for enhet")
            assertThat(filtre.first().id).isEqualTo(filterId)
        }
    }

    @Test
    fun `Opprett filter med avklaringsbehov`() {
        dataSource.transaction { connection ->
            val filterRepo = FilterRepository(connection)
            val nyttFilter = OpprettFilter(
                navn = "Filter for avklar sykdom oppgave",
                beskrivelse = "Filter for avklar sykdom oppgave",
                opprettetAv = "test",
                opprettetTidspunkt = LocalDateTime.now(),
                avklaringsbehovKoder = setOf(Definisjon.AVKLAR_SYKDOM.kode.name)
            )
            val opprettetFilterId = filterRepo.opprett(nyttFilter)

            val opprettetFilter = filterRepo.hent(opprettetFilterId)!!
            assertThat(opprettetFilter.navn).isEqualTo("Filter for avklar sykdom oppgave")
            assertThat(opprettetFilter.behandlingstyper).hasSize(0)
            assertThat(opprettetFilter.avklaringsbehovKoder).hasSize(1)
            assertThat(opprettetFilter.avklaringsbehovKoder.contains(Definisjon.AVKLAR_SYKDOM.kode.name)).isTrue()
        }
    }

    @Test
    fun `Opprett filter med behandlingstype'`() {
        dataSource.transaction { connection ->
            val filterRepo = FilterRepository(connection)
            val nyttFilter = OpprettFilter(
                navn = "Filter for førstegangsbehandling",
                beskrivelse = "Filter for førstegangsbehandling",
                opprettetAv = "test",
                opprettetTidspunkt = LocalDateTime.now(),
                behandlingstyper = setOf(Behandlingstype.FØRSTEGANGSBEHANDLING)
            )
            val antallFilterFørTest = filterRepo.hentAlle().size
            filterRepo.opprett(nyttFilter)

            val alleFilter = filterRepo.hentAlle()
            assertThat(alleFilter).hasSize(antallFilterFørTest + 1)
            assertThat(alleFilter.first().navn).isEqualTo("Filter for førstegangsbehandling")
            assertThat(alleFilter.first().avklaringsbehovKoder).hasSize(0)
            assertThat(alleFilter.first().behandlingstyper).hasSize(1)
            assertThat(alleFilter.first().behandlingstyper.contains(Behandlingstype.FØRSTEGANGSBEHANDLING)).isTrue()
        }
    }

    @Test
    fun `Oppdater filter med behandlingstype, avklaringsbehov og enhet`() {
        dataSource.transaction { connection ->
            val filterRepo = FilterRepository(connection)
            val nyttFilter = OpprettFilter(
                navn = "Filter for avklar sykdom oppgave og førstegangsbehandling",
                beskrivelse = "Filter for avklar sykdom oppgave og førstegangsbehandling",
                opprettetAv = "test1",
                opprettetTidspunkt = LocalDateTime.now(),
                behandlingstyper = setOf(Behandlingstype.FØRSTEGANGSBEHANDLING),
                avklaringsbehovKoder = setOf(Definisjon.AVKLAR_SYKDOM.kode.name),
                enhetFilter = listOf(EnhetFilter("4491", Filtermodus.INKLUDER))
            )

            val antallFilterFørTest = filterRepo.hentAlle().size
            val filterId = filterRepo.opprett(nyttFilter)

            var alleFilter = filterRepo.hentAlle()
            assertThat(alleFilter).hasSize(antallFilterFørTest + 1)
            var hentetFilter = alleFilter.first{it.id == filterId}
            assertThat(hentetFilter.navn).isEqualTo("Filter for avklar sykdom oppgave og førstegangsbehandling")
            assertThat(hentetFilter.behandlingstyper).hasSize(1)
            assertThat(hentetFilter.behandlingstyper.contains(Behandlingstype.FØRSTEGANGSBEHANDLING)).isTrue()
            assertThat(hentetFilter.avklaringsbehovKoder).hasSize(1)
            assertThat(hentetFilter.avklaringsbehovKoder.contains(Definisjon.AVKLAR_SYKDOM.kode.name)).isTrue()

            var alleEnheter = filterRepo.hentAlleFilterEnheter()
            assertThat(alleEnheter[filterId]).hasSize(1)
            assertThat(alleEnheter[filterId]!!.first().enhetNr).isEqualTo("4491")
            assertThat(alleEnheter[filterId]!!.first().filtermodus).isEqualTo(Filtermodus.INKLUDER)

            val oppdaterFilter = OppdaterFilter(
                id = filterId,
                navn = "Filter for avklar barnetillegg og revurdering",
                beskrivelse = "Filter for avklar barnetillegg og revurdering",
                behandlingstyper = setOf(Behandlingstype.REVURDERING),
                avklaringsbehovKoder = setOf(Definisjon.AVKLAR_BARNETILLEGG.kode.name),
                enhetFilter = listOf(
                    EnhetFilter("ALLE", Filtermodus.INKLUDER),
                    EnhetFilter("4402", Filtermodus.EKSKLUDER),
                ),
                endretAv = "test2",
                endretTidspunkt = LocalDateTime.now()
            )
            filterRepo.oppdater(oppdaterFilter)

            alleFilter = filterRepo.hentAlle()
            assertThat(alleFilter).hasSize(1)
            assertThat(filterRepo.hentAlle()).hasSize(antallFilterFørTest + 1)
            hentetFilter = requireNotNull(filterRepo.hent(filterId))
            assertThat(hentetFilter.navn).isEqualTo("Filter for avklar barnetillegg og revurdering")
            assertThat(hentetFilter.behandlingstyper).hasSize(1)
            assertThat(hentetFilter.behandlingstyper.contains(Behandlingstype.REVURDERING)).isTrue()
            assertThat(hentetFilter.avklaringsbehovKoder).hasSize(1)
            assertThat(hentetFilter.avklaringsbehovKoder.contains(Definisjon.AVKLAR_BARNETILLEGG.kode.name)).isTrue()
            alleEnheter = filterRepo.hentAlleFilterEnheter()
            assertThat(alleEnheter[filterId]).hasSize(2)
            assertThat(alleEnheter[filterId]!!.any { it.enhetNr == "ALLE" && it.filtermodus == Filtermodus.INKLUDER }).isTrue()
            assertThat(alleEnheter[filterId]!!.any { it.enhetNr == "4402" && it.filtermodus == Filtermodus.EKSKLUDER }).isTrue()
            assertThat(alleEnheter[filterId]!!.none { it.enhetNr == "4491" }).isTrue()
        }
    }

    @Test
    fun `Opprett filter har type GENERELL som standard`() {
        dataSource.transaction { connection ->
            val filterRepo = FilterRepository(connection)
            val nyttFilter = OpprettFilter(
                navn = "Generelt filter",
                beskrivelse = "Generelt filter",
                opprettetAv = "test",
                opprettetTidspunkt = LocalDateTime.now()
            )
            val filterId = filterRepo.opprett(nyttFilter)

            val filter = filterRepo.hent(filterId)
            assertThat(filter).isNotNull()
            assertThat(filter!!.type).isEqualTo(FilterType.GENERELL)
        }
    }

    @Test
    fun `Opprett filter for sykepenger og hent det ut igjen`() {
        dataSource.transaction { connection ->
            val filterRepo = FilterRepository(connection)
            val filterId = filterRepo.opprett(
                OpprettFilter(
                    navn = "Sykepenger",
                    beskrivelse = "Sykepenger",
                    kunMedGjenståendeSykedager = true,
                    opprettetAv = "test",
                    opprettetTidspunkt = LocalDateTime.now()
                )
            )
            val vanligFilterId = filterRepo.opprett(
                OpprettFilter(
                    navn = "Vanlig",
                    beskrivelse = "Vanlig",
                    opprettetAv = "test",
                    opprettetTidspunkt = LocalDateTime.now()
                )
            )

            assertThat(filterRepo.hent(filterId)!!.kunMedGjenståendeSykedager).isTrue()
            assertThat(filterRepo.hent(vanligFilterId)!!.kunMedGjenståendeSykedager).isFalse()
            assertThat(filterRepo.hentForEnheter(null).first { it.id == filterId }.kunMedGjenståendeSykedager).isTrue()
        }
    }

    @Test
    fun `Lagrer og oppdaterer kant i kant og kravdato på filter`() {
        dataSource.transaction { connection ->
            val filterRepo = FilterRepository(connection)
            val filterId = filterRepo.opprett(
                OpprettFilter(
                    navn = "Ny sak etter opphør",
                    beskrivelse = "Ny sak etter opphør",
                    opprettetAv = "test",
                    opprettetTidspunkt = LocalDateTime.now(),
                    kunKantIKant = true,
                    kravdatoFom = LocalDate.of(2026, 1, 1),
                    kravdatoTom = LocalDate.of(2026, 1, 31),
                )
            )
            val vanligFilterId = filterRepo.opprett(
                OpprettFilter(
                    navn = "Vanlig",
                    beskrivelse = "Vanlig",
                    opprettetAv = "test",
                    opprettetTidspunkt = LocalDateTime.now()
                )
            )

            val opprettet = filterRepo.hent(filterId)!!
            assertThat(opprettet.kunKantIKant).isTrue()
            assertThat(opprettet.kravdatoFom).isEqualTo(LocalDate.of(2026, 1, 1))
            assertThat(opprettet.kravdatoTom).isEqualTo(LocalDate.of(2026, 1, 31))
            assertThat(filterRepo.hentForEnheter(null).single { it.id == filterId }.kunKantIKant).isTrue()
            val vanlig = filterRepo.hent(vanligFilterId)!!
            assertThat(vanlig.kunKantIKant).isFalse()
            assertThat(vanlig.kravdatoFom).isNull()
            assertThat(vanlig.kravdatoTom).isNull()

            filterRepo.oppdater(
                OppdaterFilter(
                    id = filterId,
                    navn = "Ny sak etter opphør",
                    beskrivelse = "Ny sak etter opphør",
                    kunKantIKant = false,
                    kravdatoFom = null,
                    kravdatoTom = LocalDate.of(2026, 2, 1),
                )
            )

            val oppdatert = filterRepo.hent(filterId)!!
            assertThat(oppdatert.kunKantIKant).isFalse()
            assertThat(oppdatert.kravdatoFom).isNull()
            assertThat(oppdatert.kravdatoTom).isEqualTo(LocalDate.of(2026, 2, 1))
        }
    }

    @Test
    fun `Opprett filter med type KVALITETSSIKRING og hent det ut igjen`() {
        dataSource.transaction { connection ->
            val filterRepo = FilterRepository(connection)
            val nyttFilter = OpprettFilter(
                navn = "Kvalitetssikringsfilter",
                beskrivelse = "Kvalitetssikringsfilter",
                opprettetAv = "test",
                opprettetTidspunkt = LocalDateTime.now(),
                type = FilterTypeDto.KVALITETSSIKRING
            )
            val filterId = filterRepo.opprett(nyttFilter)

            val filter = filterRepo.hent(filterId)
            assertThat(filter).isNotNull()
            assertThat(filter!!.type).isEqualTo(FilterType.KVALITETSSIKRING)
        }
    }

    @Test
    fun `Lagrer og oppdaterer behandling opprettet fom og tom på filter`() {
        dataSource.transaction { connection ->
            val filterRepo = FilterRepository(connection)
            val filterId = filterRepo.opprett(
                OpprettFilter(
                    navn = "Periodefilter",
                    beskrivelse = "Periodefilter",
                    opprettetAv = "test",
                    opprettetTidspunkt = LocalDateTime.now(),
                    behandlingOpprettetFom = LocalDate.of(2025, 1, 10),
                    behandlingOpprettetTom = LocalDate.of(2025, 1, 20),
                )
            )

            val opprettet = filterRepo.hent(filterId)!!
            assertThat(opprettet.behandlingOpprettetFom).isEqualTo(LocalDate.of(2025, 1, 10))
            assertThat(opprettet.behandlingOpprettetTom).isEqualTo(LocalDate.of(2025, 1, 20))
            assertThat(filterRepo.hentForEnheter(null).single { it.id == filterId }.behandlingOpprettetFom)
                .isEqualTo(LocalDate.of(2025, 1, 10))

            filterRepo.oppdater(
                OppdaterFilter(
                    id = filterId,
                    navn = "Periodefilter",
                    beskrivelse = "Periodefilter",
                    behandlingOpprettetFom = null,
                    behandlingOpprettetTom = LocalDate.of(2025, 2, 1),
                )
            )

            val oppdatert = filterRepo.hent(filterId)!!
            assertThat(oppdatert.behandlingOpprettetFom).isNull()
            assertThat(oppdatert.behandlingOpprettetTom).isEqualTo(LocalDate.of(2025, 2, 1))
        }
    }

    @Test
    fun `Filter uten periode har null for behandling opprettet fom og tom`() {
        dataSource.transaction { connection ->
            val filterRepo = FilterRepository(connection)
            val filterId = filterRepo.opprett(
                OpprettFilter(
                    navn = "Uten periode",
                    beskrivelse = "Uten periode",
                    opprettetAv = "test",
                    opprettetTidspunkt = LocalDateTime.now(),
                )
            )

            val filter = filterRepo.hent(filterId)!!
            assertThat(filter.behandlingOpprettetFom).isNull()
            assertThat(filter.behandlingOpprettetTom).isNull()
        }
    }

    @Test
    fun `Logisk sletting av filter`() {
        dataSource.transaction { connection ->
            val filterRepo = FilterRepository(connection)
            val nyttFilter = OpprettFilter(
                navn = "Test filter",
                beskrivelse = "Test filter",
                opprettetAv = "test",
                opprettetTidspunkt = LocalDateTime.now()
            )
            val filterId = filterRepo.opprett(nyttFilter)

            var alleFilter = filterRepo.hentAlle()
            assertThat(alleFilter).hasSize(1)

            filterRepo.slettFilter(filterId)

            alleFilter = filterRepo.hentAlle()
            assertThat(alleFilter).hasSize(0)
        }
    }

}