package no.nav.aap.oppgave.oppdater

import io.getunleash.FakeUnleash
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID
import no.nav.aap.behandlingsflyt.kontrakt.avklaringsbehov.Definisjon
import no.nav.aap.behandlingsflyt.kontrakt.behandling.BehandlingReferanse
import no.nav.aap.behandlingsflyt.kontrakt.behandling.TypeBehandling
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.AvklaringsbehovHendelseDto
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.BehandlingFlytStoppetHendelse
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.EndringDTO
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.InnsendingId
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.InnsendingReferanse
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.InnsendingType
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.MottattDokumentDto
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.NySakEtterOpphørArenaDto
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.ÅrsakTilRetur
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.ÅrsakTilReturKode
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.ÅrsakTilSettPåVent
import no.nav.aap.behandlingsflyt.kontrakt.sak.Saksnummer
import no.nav.aap.komponenter.dbconnect.transaction
import no.nav.aap.komponenter.dbtest.TestDataSource
import no.nav.aap.komponenter.httpklient.httpclient.tokenprovider.OidcToken
import no.nav.aap.motor.FlytJobbRepository
import no.nav.aap.motor.JobbType
import no.nav.aap.oppgave.AvklaringsbehovKode
import no.nav.aap.oppgave.ENHET_NAV_LØRENSKOG
import no.nav.aap.oppgave.Oppgave
import no.nav.aap.oppgave.OppgaveId
import no.nav.aap.oppgave.OppgaveRepository
import no.nav.aap.oppgave.ReturInfo
import no.nav.aap.oppgave.enhet.Enhet
import no.nav.aap.oppgave.enhet.EnhetForOppgave
import no.nav.aap.oppgave.enhet.IEnhetService
import no.nav.aap.oppgave.fakes.Fakes
import no.nav.aap.oppgave.fakes.STRENGT_FORTROLIG_IDENT
import no.nav.aap.oppgave.klienter.nom.ansattinfo.NomApiGateway
import no.nav.aap.oppgave.klienter.oppfolging.ISykefravarsoppfolgingGateway
import no.nav.aap.oppgave.klienter.oppfolging.IVeilarbarboppfolgingGateway
import no.nav.aap.oppgave.markering.Markering
import no.nav.aap.oppgave.markering.MarkeringRepository
import no.nav.aap.oppgave.mottattdokument.MottattDokumentRepository
import no.nav.aap.oppgave.oppdater.hendelse.tilOppgaveOppdatering
import no.nav.aap.oppgave.opprettOppgave
import no.nav.aap.oppgave.prosessering.StatistikkHendelseJobb
import no.nav.aap.oppgave.prosessering.bufretStatistikk
import no.nav.aap.oppgave.statistikk.HendelseType
import no.nav.aap.oppgave.tilbakekreving.TilbakekrevingRepository
import no.nav.aap.oppgave.beslutter.IkkeBeslutterRepository
import no.nav.aap.oppgave.oppdater.hendelse.OppgaveOppdatering
import no.nav.aap.oppgave.gjenståendesykedager.GjenståendeSykedagerRepository
import no.nav.aap.oppgave.nysaketteropphor.NySakEtterOpphørArena
import no.nav.aap.oppgave.nysaketteropphor.NySakEtterOpphørArenaRepository
import no.nav.aap.oppgave.uføreVedtak.UføreVedtakRepository
import no.nav.aap.oppgave.unntaksvurdering.Vurdering1112AvklaringsbehovKoder
import no.nav.aap.oppgave.unntaksvurdering.Vurdering1112OppdatertHendelse
import no.nav.aap.oppgave.unntaksvurdering.Vurdering1112Retur
import no.nav.aap.oppgave.unntaksvurdering.Vurdering1112Status
import no.nav.aap.oppgave.verdityper.Behandlingstype
import no.nav.aap.oppgave.unleash.UnleashService
import no.nav.aap.oppgave.unleash.UnleashServiceProvider
import no.nav.aap.oppgave.verdityper.MarkeringForBehandling
import no.nav.aap.oppgave.verdityper.MarkeringHendelseType
import no.nav.aap.oppgave.verdityper.ReturStatus
import no.nav.aap.oppgave.verdityper.Status
import no.nav.aap.postmottak.kontrakt.hendelse.DokumentflytStoppetHendelse
import no.nav.aap.postmottak.kontrakt.journalpost.JournalpostId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import no.nav.aap.behandlingsflyt.kontrakt.avklaringsbehov.Status as AvklaringsbehovStatus
import no.nav.aap.behandlingsflyt.kontrakt.hendelse.BehandlingMetadata as BehandlingsflytMetadata


@ExtendWith(Fakes::class)
class OppdaterOppgaveServiceTest {

    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            // Unleash
            UnleashServiceProvider.setUnleashService(
                UnleashService(FakeUnleash().apply {
                    enableAll()
                })
            )
            // Registrerer statistikk-jobbtypen slik at hentJobberForSak/hentJobberForBehandling
            // klarer å parse jobb-rader tilbake i testene
            JobbType.leggTil(StatistikkHendelseJobb)
        }
    }

    private lateinit var dataSource: TestDataSource
    private val TEST_SAKSNUMMER = Saksnummer("123456789")
    private val TEST_BEHANDLINGREF = UUID.randomUUID().let(::BehandlingReferanse)

    @BeforeEach
    fun setup() {
        dataSource = TestDataSource()
    }

    @AfterEach
    fun tearDown() = dataSource.close()

    private fun opprettOppgaveWrapper(
        personIdent: String = "12345678901",
        saksnummer: String = TEST_SAKSNUMMER.toString(),
        behandlingRef: UUID = TEST_BEHANDLINGREF.referanse,
        status: Status = Status.OPPRETTET,
        avklaringsbehovKode: AvklaringsbehovKode = AvklaringsbehovKode("1000"),
        enhet: String = ENHET_NAV_LØRENSKOG,
        oppfølgingsenhet: String? = null,
        veilederArbeid: String? = null,
        veilederSykdom: String? = null,
        behandlingOpprettet: LocalDateTime = LocalDateTime.now(),
        harUlesteDokumenter: Boolean = false,
        påVentTil: LocalDate? = null,
        påVentÅrsak: String? = null,
        venteBegrunnelse: String? = null,
        returInformasjon: ReturInfo? = null,
    ): OppgaveId = opprettOppgave(
        personIdent = personIdent,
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
    )

    @Test
    fun `Ved flere åpne avklaringsbehov skal det opprettes oppgave på behovet som er tidligst i flyten`() {
        val sykdomOppgaveId = opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.AVKLAR_SYKDOM.kode.name),
        )
        val fastsettBeregningstidspunktOppgaveId = opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.FASTSETT_BEREGNINGSTIDSPUNKT.kode.name),
        )

        val nå = LocalDateTime.now()

        val nyHendelse = behandlingFlytHendelse(saksnummer = TEST_SAKSNUMMER, referanse = TEST_BEHANDLINGREF, aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Saksbehandler", nå.minusHours(9))
                endring(
                    AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER, "Beslutter", nå.minusHours(6),
                    begrunnelse = "Fordi det er en feil",
                    årsakTilRetur = listOf(ÅrsakTilRetur(ÅrsakTilReturKode.MANGLENDE_UTREDNING))
                )
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(6))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Saksbehandler", nå.minusHours(5))
                endring(
                    AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER, "Kvalitetssikrer", nå.minusHours(4),
                    begrunnelse = "Fordi det er en feil",
                    årsakTilRetur = listOf(ÅrsakTilRetur(ÅrsakTilReturKode.MANGLENDE_UTREDNING))
                )
            }
            avklaringsbehov(
                Definisjon.FASTSETT_BEREGNINGSTIDSPUNKT,
                AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER
            ) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(12))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Saksbehandler", nå.minusHours(7))
                endring(
                    AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER, "Kvalitetssikrer", nå.minusHours(4),
                    begrunnelse = "Fordi det er en feil",
                    årsakTilRetur = listOf(ÅrsakTilRetur(ÅrsakTilReturKode.MANGLENDE_UTREDNING))
                )
            }
        }

        sendBehandlingFlytStoppetHendelse(nyHendelse)

        val sykdomOppgave = hentOppgave(sykdomOppgaveId)
        assertThat(sykdomOppgave.status).isEqualTo(Status.OPPRETTET)
        val fastsettBeregningstidspunktOppgave = hentOppgave(fastsettBeregningstidspunktOppgaveId)
        assertThat(fastsettBeregningstidspunktOppgave.status).isEqualTo(Status.AVSLUTTET)
    }

    @Test
    fun `Hvis aktivtAvklaringsbehov finnes på hendelsen skal den overstyre åpent behov tidligere i flyten`() {
        val nå = LocalDateTime.now()
        val hendelseMedBeregningstidspunktSomAktivtAvklaringsbehov = behandlingFlytHendelse(
            saksnummer = TEST_SAKSNUMMER,
            referanse = TEST_BEHANDLINGREF,
            aktivtAvklaringsbehov = Definisjon.FASTSETT_BEREGNINGSTIDSPUNKT
        ) {
            avklaringsbehov(
                Definisjon.ETABLERING_EGEN_VIRKSOMHET,
                status = AvklaringsbehovStatus.OPPRETTET,
            ) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(13))
            }
            avklaringsbehov(
                Definisjon.FASTSETT_BEREGNINGSTIDSPUNKT,
                AvklaringsbehovStatus.OPPRETTET
            ) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(12))
            }
        }

        sendBehandlingFlytStoppetHendelse(hendelseMedBeregningstidspunktSomAktivtAvklaringsbehov)

        val åpneOppgaver =
            hentOppgaverForBehandling(behandlingsref = TEST_BEHANDLINGREF).filter { it.status == Status.OPPRETTET }
        assertThat(åpneOppgaver).hasSize(1)
        assertThat(åpneOppgaver.first().avklaringsbehovKode).isEqualTo(Definisjon.FASTSETT_BEREGNINGSTIDSPUNKT.kode.name)
    }

    @Test
    fun `oppgaver fra postmottak lukkes etter at saksnummer er satt`() {
        val nå = LocalDateTime.now()

        val hendelse = DokumentflytStoppetHendelse(
            journalpostId = JournalpostId(123),
            ident = "personIdent",
            referanse = TEST_BEHANDLINGREF.referanse,
            behandlingType = no.nav.aap.postmottak.kontrakt.behandling.TypeBehandling.Journalføring,
            status = no.nav.aap.postmottak.kontrakt.behandling.Status.OPPRETTET,
            avklaringsbehov = listOf(
                no.nav.aap.postmottak.kontrakt.hendelse.AvklaringsbehovHendelseDto(
                    avklaringsbehovDefinisjon = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.AVKLAR_SAK,
                    status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.OPPRETTET,
                    endringer = listOf(
                        no.nav.aap.postmottak.kontrakt.hendelse.EndringDTO(
                            status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.OPPRETTET,
                            endretAv = "Saksbehandler",
                            tidsstempel = nå.minusHours(1)
                        ),
                    )
                )
            ),
            aktivtAvklaringsbehov = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.AVKLAR_SAK,
            opprettetTidspunkt = nå.minusHours(1),
            hendelsesTidspunkt = nå.minusHours(1),
        )
        sendDokumentFlytStoppetHendelse(hendelse)

        val oppgaverPåBehandling = hentOppgaverForBehandling(behandlingsref = TEST_BEHANDLINGREF)
        assertThat(oppgaverPåBehandling).hasSize(1)
        assertThat(oppgaverPåBehandling.first().status).isEqualTo(Status.OPPRETTET)
        assertThat(oppgaverPåBehandling.first().avklaringsbehovKode).isEqualTo("1340")

        val hendelse2 = DokumentflytStoppetHendelse(
            journalpostId = JournalpostId(123),
            ident = "personIdent",
            referanse = TEST_BEHANDLINGREF.referanse,
            behandlingType = no.nav.aap.postmottak.kontrakt.behandling.TypeBehandling.Journalføring,
            status = no.nav.aap.postmottak.kontrakt.behandling.Status.AVSLUTTET,
            avklaringsbehov = listOf(
                no.nav.aap.postmottak.kontrakt.hendelse.AvklaringsbehovHendelseDto(
                    avklaringsbehovDefinisjon = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.AVKLAR_SAK,
                    status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.AVSLUTTET,
                    endringer = listOf(
                        no.nav.aap.postmottak.kontrakt.hendelse.EndringDTO(
                            status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.AVSLUTTET,
                            endretAv = "Saksbehandler",
                            tidsstempel = nå
                        ),
                    )
                )
            ),
            opprettetTidspunkt = nå,
            hendelsesTidspunkt = nå,
        )
        sendDokumentFlytStoppetHendelse(hendelse2)

        val oppgaverPåBehandling2 = hentOppgaverForBehandling(TEST_BEHANDLINGREF)
        assertThat(oppgaverPåBehandling2).hasSize(1)
        assertThat(oppgaverPåBehandling2.first().status).isEqualTo(Status.AVSLUTTET)
        assertThat(oppgaverPåBehandling2.first().avklaringsbehovKode).isEqualTo("1340")
    }

    @Test
    fun `venteinformasjon fra postmottak-oppgave skal kunne utledes`() {
        val behandlingsref = UUID.randomUUID().let(::BehandlingReferanse)
        val nå = LocalDateTime.now()

        val hendelse = DokumentflytStoppetHendelse(
            journalpostId = JournalpostId(123),
            ident = "personIdent",
            referanse = behandlingsref.referanse,
            behandlingType = no.nav.aap.postmottak.kontrakt.behandling.TypeBehandling.Journalføring,
            status = no.nav.aap.postmottak.kontrakt.behandling.Status.OPPRETTET,
            avklaringsbehov = listOf(
                no.nav.aap.postmottak.kontrakt.hendelse.AvklaringsbehovHendelseDto(
                    avklaringsbehovDefinisjon = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.DIGITALISER_DOKUMENT,
                    status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.OPPRETTET,
                    endringer = listOf(
                        no.nav.aap.postmottak.kontrakt.hendelse.EndringDTO(
                            status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.OPPRETTET,
                            endretAv = "Saksbehandler",
                            tidsstempel = nå.minusHours(2)
                        ),
                    )
                )
            ),
            aktivtAvklaringsbehov = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.DIGITALISER_DOKUMENT,
            opprettetTidspunkt = nå.minusHours(2),
            hendelsesTidspunkt = nå.minusHours(2),
        )

        sendDokumentFlytStoppetHendelse(hendelse)

        val åpneOppgaver = hentOppgaverForBehandling(behandlingsref)
        assertThat(åpneOppgaver).hasSize(1)

        val venteFrist = LocalDate.now().plusDays(1)

        val hendelse2 = hendelse.copy(
            avklaringsbehov = hendelse.avklaringsbehov + no.nav.aap.postmottak.kontrakt.hendelse.AvklaringsbehovHendelseDto(
                avklaringsbehovDefinisjon = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.MANUELT_SATT_PÅ_VENT,
                status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.OPPRETTET,
                endringer = listOf(
                    no.nav.aap.postmottak.kontrakt.hendelse.EndringDTO(
                        status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.OPPRETTET,
                        endretAv = "Saksbehandler",
                        tidsstempel = nå.minusHours(1),
                        frist = venteFrist,
                        årsakTilSattPåVent = no.nav.aap.postmottak.kontrakt.hendelse.ÅrsakTilSettPåVent.VENTER_PÅ_OPPLYSNINGER
                    )
                )
            )
        )

        sendDokumentFlytStoppetHendelse(hendelse2)

        val oppgaver = hentOppgaverForBehandling(behandlingsref)
        assertThat(oppgaver).hasSize(1).first()
            .extracting(Oppgave::påVentÅrsak, Oppgave::påVentTil)
            .containsExactly(
                no.nav.aap.postmottak.kontrakt.hendelse.ÅrsakTilSettPåVent.VENTER_PÅ_OPPLYSNINGER.toString(),
                venteFrist
            )

        // Ventebehovet avsluttes
        val hendelse3 = hendelse2.copy(
            avklaringsbehov = hendelse2.avklaringsbehov.map {
                if (it.avklaringsbehovDefinisjon == no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.MANUELT_SATT_PÅ_VENT) {
                    it.copy(
                        endringer = it.endringer + no.nav.aap.postmottak.kontrakt.hendelse.EndringDTO(
                            status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.AVSLUTTET,
                            endretAv = "Saksbehandler",
                            tidsstempel = nå,
                            frist = null,
                            årsakTilSattPåVent = null,
                        )
                    )
                } else it
            })

        sendDokumentFlytStoppetHendelse(hendelse3)
        val oppgaver2 = hentOppgaverForBehandling(behandlingsref)

        assertThat(oppgaver2).hasSize(1).first().extracting(Oppgave::påVentÅrsak, Oppgave::påVentTil)
            .containsExactly(null, null)
    }

    @Test
    fun `Adressebeskyttelse utledes riktig fra relevante identer på en oppgaveoppdatering`() {
        val behandlingsref = UUID.randomUUID()
        val oppgaveId = opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            behandlingRef = behandlingsref,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.AVKLAR_SYKDOM.kode.name),
        )
        val nå = LocalDateTime.now()

        val hendelseMedKode6RelatertIdent = behandlingFlytHendelse(
            saksnummer = TEST_SAKSNUMMER,
            referanse = BehandlingReferanse(behandlingsref),
            relevanteIdenterPåBehandling = listOf(STRENGT_FORTROLIG_IDENT),
            aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM
        ) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
            }
            avklaringsbehov(Definisjon.VENT_PÅ_OPPFØLGING, status = AvklaringsbehovStatus.OPPRETTET) {
                endring(
                    AvklaringsbehovStatus.OPPRETTET,
                    "Kelvin",
                    tidsstempel = nå.minusHours(10),
                    frist = nå.plusDays(2).toLocalDate(),
                    årsakTilSettPåVent = ÅrsakTilSettPåVent.VENTER_PÅ_OPPLYSNINGER
                )
            }
        }

        sendBehandlingFlytStoppetHendelse(hendelseMedKode6RelatertIdent)

        // Oppgaven skal få oppdatert enhet pga. ny relevant ident med kode 6
        val oppgave = hentOppgave(oppgaveId)
        assertThat(oppgave.enhet).isEqualTo(Enhet.NAV_VIKAFOSSEN.kode)

        val behandlingsref2 = UUID.randomUUID()
        val saksnummer2 = "saksnummer2"
        val oppgaveId2 = opprettOppgaveWrapper(
            saksnummer = saksnummer2,
            status = Status.AVSLUTTET,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.AVKLAR_SAMORDNING_GRADERING.kode.name),
            behandlingRef = behandlingsref2,
        )

        val hendelseMedKode7RelatertIdent = behandlingFlytHendelse(
            saksnummer = Saksnummer(saksnummer2),
            referanse = BehandlingReferanse(behandlingsref2),
            relevanteIdenterPåBehandling = listOf(FORTROLIG_ADRESSE_IDENT),
            aktivtAvklaringsbehov = Definisjon.AVKLAR_SAMORDNING_GRADERING
        ) {
            avklaringsbehov(Definisjon.AVKLAR_SAMORDNING_GRADERING, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
            }
        }

        sendBehandlingFlytStoppetHendelse(hendelseMedKode7RelatertIdent)

        // Oppgaven skal ha fortrolig adresse pga. ny relevant ident med kode 7
        val fortroligAdresseOppgave = hentOppgave(oppgaveId2)
        assertThat(fortroligAdresseOppgave.enhet).isEqualTo(ENHET_NAV_LØRENSKOG)
        assertThat(fortroligAdresseOppgave.harFortroligAdresse).isTrue()

    }

    @Test
    fun `ved ventebehov skal åpne oppgaver markeres med venteårsaker`() {
        val behandlingsref = UUID.randomUUID().let(::BehandlingReferanse)
        val saksnummer = "123".let(::Saksnummer)

        val nå = LocalDateTime.now()

        val hendelse = behandlingFlytHendelse(
            saksnummer = saksnummer,
            referanse = behandlingsref,
            aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM
        ) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
            }
        }

        sendBehandlingFlytStoppetHendelse(hendelse)

        val åpneOppgaver = hentOppgaverForBehandling(behandlingsref)
        assertThat(åpneOppgaver).hasSize(1)

        val venteFrist = LocalDate.now().plusDays(1)

        val hendelse2 = hendelse.copy(
            erPåVent = true, avklaringsbehov = hendelse.avklaringsbehov + AvklaringsbehovHendelseDto(
                avklaringsbehovDefinisjon = Definisjon.MANUELT_SATT_PÅ_VENT,
                status = AvklaringsbehovStatus.OPPRETTET,
                endringer = listOf(
                    EndringDTO(
                        status = AvklaringsbehovStatus.OPPRETTET,
                        endretAv = "Saksbehandler",
                        tidsstempel = nå.minusHours(5),
                        frist = venteFrist,
                        årsakTilSattPåVent = ÅrsakTilSettPåVent.VENTER_PÅ_UTENLANDSK_VIDEREFORING_AVKLARING
                    ),
                ),
            )
        )

        sendBehandlingFlytStoppetHendelse(hendelse2)

        val oppgaver = hentOppgaverForBehandling(behandlingsref)

        assertThat(oppgaver).hasSize(1).first().extracting(Oppgave::påVentÅrsak, Oppgave::påVentTil)
            .containsExactly(ÅrsakTilSettPåVent.VENTER_PÅ_UTENLANDSK_VIDEREFORING_AVKLARING.toString(), venteFrist)

        // Ventebehovet avsluttes
        val hendelse3 = hendelse2.copy(
            erPåVent = false, avklaringsbehov = hendelse2.avklaringsbehov.map {
                if (it.avklaringsbehovDefinisjon == Definisjon.MANUELT_SATT_PÅ_VENT) {
                    it.copy(
                        endringer = it.endringer + EndringDTO(
                            status = AvklaringsbehovStatus.AVSLUTTET,
                            endretAv = "Saksbehandler",
                            tidsstempel = nå.minusHours(4),
                            frist = null,
                            årsakTilSattPåVent = null,
                        ),
                    )
                } else it
            })

        sendBehandlingFlytStoppetHendelse(hendelse3)

        val oppgaver2 = hentOppgaverForBehandling(behandlingsref)

        assertThat(oppgaver2).hasSize(1).first().extracting(Oppgave::påVentÅrsak, Oppgave::påVentTil)
            .containsExactly(null, null)
    }

    @Test
    fun `Oppgave skal reserveres til beslutter som sendte saken i retur når saksbehandler har rettet og sendt tilbake`() {
        val behandlingsref = UUID.randomUUID().let(::BehandlingReferanse)
        val oppgaveId = opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            behandlingRef = behandlingsref.referanse,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.FATTE_VEDTAK.kode.name),
        )

        val nå = LocalDateTime.now()
        val beslutter = "Beslutter"

        val tilbakeTilBeslutter = behandlingFlytHendelse(
            saksnummer = TEST_SAKSNUMMER,
            referanse = behandlingsref,
            aktivtAvklaringsbehov = Definisjon.FATTE_VEDTAK
        ) {
            avklaringsbehov(Definisjon.AVKLAR_OPPHOLDSKRAV, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(3))
                endring(AvklaringsbehovStatus.AVSLUTTET, "saksbehandler", nå.minusHours(2))
                endring(
                    AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER, beslutter, nå.minusHours(1),
                    begrunnelse = "oppholdskrav ikke oppfylt 1",
                    årsakTilRetur = listOf(ÅrsakTilRetur(ÅrsakTilReturKode.FEIL_LOVANVENDELSE))
                )
                endring(AvklaringsbehovStatus.AVSLUTTET, "Saksbehandler", nå.minusMinutes(10))
            }
            avklaringsbehov(Definisjon.FORESLÅ_VEDTAK, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(4))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Saksbehandler", nå.minusHours(3))
            }
            avklaringsbehov(Definisjon.FATTE_VEDTAK, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusMinutes(30))
                endring(AvklaringsbehovStatus.AVSLUTTET, beslutter, nå.minusMinutes(10))
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusMinutes(5))
            }
        }

        sendBehandlingFlytStoppetHendelse(tilbakeTilBeslutter)

        val oppgave = hentOppgave(oppgaveId)
        assertThat(oppgave.status).isEqualTo(Status.OPPRETTET)
        assertThat(oppgave.reservertAv).isEqualTo(beslutter)

        avreserverOppgave(oppgave.oppgaveId(), beslutter)
        sendBehandlingFlytStoppetHendelse(tilbakeTilBeslutter)
        val frigittOppgave = hentOppgave(oppgaveId)
        assertThat(frigittOppgave.status).isEqualTo(Status.OPPRETTET)
        assertThat(frigittOppgave.reservertAv).isNull()

        val nyBeslutter = "NyBeslutter"
        dataSource.transaction { connection ->
            OppgaveRepository(connection).reserverOppgave(
                frigittOppgave.oppgaveId(),
                endretAvIdent = nyBeslutter,
                reservertAvIdent = nyBeslutter,
                reservertAvNavn = "Ny beslutter",
            )
        }
        sendBehandlingFlytStoppetHendelse(tilbakeTilBeslutter)
        val tildeltOppgave = hentOppgave(oppgaveId)
        assertThat(tildeltOppgave.status).isEqualTo(Status.OPPRETTET)
        assertThat(tildeltOppgave.reservertAv).isEqualTo(nyBeslutter)
        assertThat(tildeltOppgave.reservertAvNavn).isEqualTo("Ny beslutter")
    }

    @Test
    fun `sender kun én statistikk-hendelse per oppgave selv om den både reserveres og oppdateres i samme transaksjon`() {
        // Samme scenario som testen over: oppgaven blir både automatisk reservert til beslutter
        // (RESERVERT) og oppdatert (OPPDATERT) i løpet av samme kall til håndterNyOppgaveOppdatering.
        // Vi forventer at kun én JOBB-rad legges til for oppgaven, ikke én per hendelse.
        val behandlingsref = UUID.randomUUID().let(::BehandlingReferanse)
        val oppgaveId = opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            behandlingRef = behandlingsref.referanse,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.FATTE_VEDTAK.kode.name),
        )

        val nå = LocalDateTime.now()
        val beslutter = "Beslutter"

        val tilbakeTilBeslutter = behandlingFlytHendelse(
            saksnummer = TEST_SAKSNUMMER,
            referanse = behandlingsref,
            aktivtAvklaringsbehov = Definisjon.FATTE_VEDTAK
        ) {
            avklaringsbehov(Definisjon.AVKLAR_OPPHOLDSKRAV, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(3))
                endring(AvklaringsbehovStatus.AVSLUTTET, "saksbehandler", nå.minusHours(2))
                endring(
                    AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER, beslutter, nå.minusHours(1),
                    begrunnelse = "oppholdskrav ikke oppfylt 1",
                    årsakTilRetur = listOf(ÅrsakTilRetur(ÅrsakTilReturKode.FEIL_LOVANVENDELSE))
                )
                endring(AvklaringsbehovStatus.AVSLUTTET, "Saksbehandler", nå.minusMinutes(10))
            }
            avklaringsbehov(Definisjon.FORESLÅ_VEDTAK, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(4))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Saksbehandler", nå.minusHours(3))
            }
            avklaringsbehov(Definisjon.FATTE_VEDTAK, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusMinutes(30))
                endring(AvklaringsbehovStatus.AVSLUTTET, beslutter, nå.minusMinutes(10))
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusMinutes(5))
            }
        }

        sendBehandlingFlytStoppetHendelse(tilbakeTilBeslutter)

        val jobber = dataSource.transaction { connection ->
            FlytJobbRepository(connection).hentJobberForSak(oppgaveId.id)
        }
        assertThat(jobber).hasSize(1)
        assertThat(jobber.first().parameter("hendelsesType")).isEqualTo(HendelseType.OPPDATERT.name)
    }

    @Test
    fun `Oppgave skal IKKE reserveres første gang sak sendes til beslutter`() {
        val behandlingsref = UUID.randomUUID().let(::BehandlingReferanse)
        opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            behandlingRef = behandlingsref.referanse,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.FORESLÅ_VEDTAK.kode.name),
        )

        val nå = LocalDateTime.now()

        // Ingen AVSLUTTET-endring på FATTE_VEDTAK → erReturTilToTrinn == false
        val førsteTilBeslutter = behandlingFlytHendelse(
            saksnummer = TEST_SAKSNUMMER,
            referanse = behandlingsref,
            aktivtAvklaringsbehov = Definisjon.FATTE_VEDTAK
        ) {
            avklaringsbehov(Definisjon.FORESLÅ_VEDTAK, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(2))
                endring(AvklaringsbehovStatus.AVSLUTTET, "saksbehandler", nå.minusHours(1))
            }
            avklaringsbehov(Definisjon.FATTE_VEDTAK, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusMinutes(5))
            }
        }
        sendBehandlingFlytStoppetHendelse(førsteTilBeslutter)

        val åpneOppgaver = hentOppgaverForBehandling(behandlingsref).filter { it.status == Status.OPPRETTET }
        assertThat(åpneOppgaver).hasSize(1)
        assertThat(åpneOppgaver.first().reservertAv).isNull()
    }

    @Test
    fun `Oppgave reserveres til siste beslutter ved flere retur fra beslutter`() {
        val behandlingsref = UUID.randomUUID().let(::BehandlingReferanse)
        val oppgaveId = opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            behandlingRef = behandlingsref.referanse,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.FATTE_VEDTAK.kode.name),
        )

        val nå = LocalDateTime.now()
        val førsteBeslutter = "FørsteBeslutter"
        val andreBeslutter = "AndreBeslutter"

        val tilbakeTilBeslutterAndreGang = behandlingFlytHendelse(
            saksnummer = TEST_SAKSNUMMER,
            referanse = behandlingsref,
            aktivtAvklaringsbehov = Definisjon.FATTE_VEDTAK
        ) {
            avklaringsbehov(Definisjon.AVKLAR_OPPHOLDSKRAV, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(6))
                endring(AvklaringsbehovStatus.AVSLUTTET, "saksbehandler", nå.minusHours(5))
                endring(
                    AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER, førsteBeslutter, nå.minusHours(4),
                    begrunnelse = "Første retur",
                    årsakTilRetur = listOf(ÅrsakTilRetur(ÅrsakTilReturKode.FEIL_LOVANVENDELSE))
                )
                endring(
                    AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER, andreBeslutter, nå.minusHours(1),
                    begrunnelse = "Andre retur",
                    årsakTilRetur = listOf(ÅrsakTilRetur(ÅrsakTilReturKode.MANGELFULL_BEGRUNNELSE))
                )
                endring(AvklaringsbehovStatus.AVSLUTTET, "Saksbehandler", nå.minusMinutes(10))
            }
            avklaringsbehov(Definisjon.FORESLÅ_VEDTAK, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(4))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Saksbehandler", nå.minusHours(3))
            }
            avklaringsbehov(Definisjon.FATTE_VEDTAK, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusMinutes(30))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Saksbehandler", nå.minusMinutes(10))
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusMinutes(5))
            }
        }
        sendBehandlingFlytStoppetHendelse(tilbakeTilBeslutterAndreGang)

        val oppgave = hentOppgave(oppgaveId)
        assertThat(oppgave.reservertAv).isEqualTo(andreBeslutter)
    }

    @Test
    fun `Oppgave skal ikke reserveres til Kelvin selv om Kelvin har SENDT_TILBAKE_FRA_BESLUTTER`() {
        val behandlingsref = UUID.randomUUID().let(::BehandlingReferanse)
        val oppgaveId = opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            behandlingRef = behandlingsref.referanse,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.FATTE_VEDTAK.kode.name),
        )

        val nå = LocalDateTime.now()

        val tilbakeTilBeslutter = behandlingFlytHendelse(
            saksnummer = TEST_SAKSNUMMER,
            referanse = behandlingsref
        ) {
            avklaringsbehov(Definisjon.AVKLAR_OPPHOLDSKRAV, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(3))
                endring(AvklaringsbehovStatus.AVSLUTTET, "saksbehandler", nå.minusHours(2))
                endring(
                    AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER, "Kelvin", nå.minusHours(1),
                    begrunnelse = "endret av Kelvin",
                    årsakTilRetur = listOf(ÅrsakTilRetur(ÅrsakTilReturKode.FEIL_LOVANVENDELSE))
                )
                endring(AvklaringsbehovStatus.AVSLUTTET, "Saksbehandler", nå.minusMinutes(10))
            }
            avklaringsbehov(Definisjon.FORESLÅ_VEDTAK, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(4))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Saksbehandler", nå.minusHours(3))
            }
            avklaringsbehov(Definisjon.FATTE_VEDTAK, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusMinutes(30))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Saksbehandler", nå.minusMinutes(10))
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusMinutes(5))
            }
        }
        sendBehandlingFlytStoppetHendelse(tilbakeTilBeslutter)

        val oppgave = hentOppgave(oppgaveId)
        assertThat(oppgave.reservertAv).isNull()
    }

    @Test
    fun `Oppgave skal ikke reserveres dersom ingen SENDT_TILBAKE_FRA_BESLUTTER finnes`() {
        val behandlingsref = UUID.randomUUID().let(::BehandlingReferanse)
        val oppgaveId = opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            behandlingRef = behandlingsref.referanse,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.FATTE_VEDTAK.kode.name),
        )

        val nå = LocalDateTime.now()

        // FATTE_VEDTAK har AVSLUTTET (erReturTilToTrinn == true), men ingen SENDT_TILBAKE_FRA_BESLUTTER
        val hendelse = behandlingFlytHendelse(
            saksnummer = TEST_SAKSNUMMER,
            referanse = behandlingsref
        ) {
            avklaringsbehov(Definisjon.FATTE_VEDTAK, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(2))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Beslutter", nå.minusHours(1))
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusMinutes(5))
            }
            avklaringsbehov(Definisjon.FORESLÅ_VEDTAK, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(4))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Saksbehandler", nå.minusHours(3))
            }
            avklaringsbehov(Definisjon.FATTE_VEDTAK, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusMinutes(30))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Saksbehandler", nå.minusMinutes(10))
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusMinutes(5))
            }
        }
        sendBehandlingFlytStoppetHendelse(hendelse)

        val oppgave = hentOppgave(oppgaveId)
        assertThat(oppgave.reservertAv).isNull()
    }

    private fun hentOppgaverForBehandling(
        behandlingsref: BehandlingReferanse
    ): List<Oppgave> = dataSource.transaction { connection ->
        OppgaveRepository(connection).hentOppgaver(
            referanse = behandlingsref.referanse,
        )
    }

    private fun avreserverOppgave(
        oppgaveId: OppgaveId, ident: String
    ) {
        dataSource.transaction { connection ->
            OppgaveRepository(connection).avreserverOppgave(oppgaveId, ident)
        }
    }


    @Test
    fun `Ved gjenåpning skal oppgaven bli reservert på personen som løste avklaringsbehovet`() {
        val behandlingsref = UUID.randomUUID().let(::BehandlingReferanse)
        opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            behandlingRef = behandlingsref.referanse,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.AVKLAR_SYKDOM.kode.name),
        )

        val nå = LocalDateTime.now()

        val tilKvalitetssikrer = behandlingFlytHendelse(
            TEST_SAKSNUMMER,
            behandlingsref,
            aktivtAvklaringsbehov = Definisjon.KVALITETSSIKRING
        ) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Veileder", nå.minusHours(9))
            }
            avklaringsbehov(Definisjon.KVALITETSSIKRING, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(9))
            }
        }

        //Utfør
        sendBehandlingFlytStoppetHendelse(tilKvalitetssikrer)

        val returFraKvalitetssikrer = behandlingFlytHendelse(
            TEST_SAKSNUMMER, behandlingsref, aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM
        ) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.SENDT_TILBAKE_FRA_KVALITETSSIKRER) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Veileder", nå.minusHours(9))
                endring(
                    AvklaringsbehovStatus.SENDT_TILBAKE_FRA_KVALITETSSIKRER,
                    "Kvalitetssikrer",
                    nå.minusHours(8),
                    årsakTilRetur = listOf(
                        ÅrsakTilRetur(ÅrsakTilReturKode.MANGELFULL_BEGRUNNELSE)
                    ),
                    begrunnelse = "Fordi det er en feil"
                )
            }
            avklaringsbehov(Definisjon.KVALITETSSIKRING, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(9))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Kvalitetssikrer", nå.minusHours(8))
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(8))
            }
        }

        //Utfør
        sendBehandlingFlytStoppetHendelse(returFraKvalitetssikrer)

        val åpneoppgaver = hentOppgaverForBehandling(behandlingsref).filter { it.status == Status.OPPRETTET }
        assertThat(åpneoppgaver.size).isEqualTo(1)
        assertThat(åpneoppgaver.first().reservertAv).isEqualTo("Veileder")
        assertThat(åpneoppgaver.first().avklaringsbehovKode).isEqualTo(Definisjon.AVKLAR_SYKDOM.kode.name)
    }

    @Test
    fun `Skal kunne fange opp venteinformasjon også etter retur fra kvalitetssikrer`() {
        val oppgaveId = opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.AVKLAR_SYKDOM.kode.name),
        )

        val nå = LocalDateTime.now()

        val tilKvalitetssikrer = behandlingFlytHendelse(
            TEST_SAKSNUMMER,
            TEST_BEHANDLINGREF,
            aktivtAvklaringsbehov = Definisjon.KVALITETSSIKRING
        ) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Veileder", nå.minusHours(9))
            }
            avklaringsbehov(Definisjon.KVALITETSSIKRING, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(9))
            }
        }

        //Utfør
        sendBehandlingFlytStoppetHendelse(tilKvalitetssikrer)

        val returFraKvalitetssikrer = behandlingFlytHendelse(
            TEST_SAKSNUMMER, TEST_BEHANDLINGREF, aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM
        ) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.SENDT_TILBAKE_FRA_KVALITETSSIKRER) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Veileder", nå.minusHours(9))
                endring(
                    AvklaringsbehovStatus.SENDT_TILBAKE_FRA_KVALITETSSIKRER,
                    "Kvalitetssikrer",
                    nå.minusHours(8),
                    årsakTilRetur = listOf(
                        ÅrsakTilRetur(ÅrsakTilReturKode.MANGELFULL_BEGRUNNELSE)
                    ),
                    begrunnelse = "Fordi det er en feil"
                )
            }
            avklaringsbehov(Definisjon.KVALITETSSIKRING, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(9))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Kvalitetssikrer", nå.minusHours(8))
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(8))
            }
        }

        //Utfør
        sendBehandlingFlytStoppetHendelse(returFraKvalitetssikrer)

        val settPåVentHendelse = returFraKvalitetssikrer.copy(
            erPåVent = true,
            avklaringsbehov = returFraKvalitetssikrer.avklaringsbehov + AvklaringsbehovHendelseDto(
                avklaringsbehovDefinisjon = Definisjon.MANUELT_SATT_PÅ_VENT,
                status = AvklaringsbehovStatus.OPPRETTET,
                endringer = listOf(
                    EndringDTO(
                        status = AvklaringsbehovStatus.OPPRETTET,
                        endretAv = "Saksbehandler",
                        tidsstempel = nå,
                        frist = nå.plusDays(8).toLocalDate(),
                        årsakTilSattPåVent = ÅrsakTilSettPåVent.VENTER_PÅ_OPPLYSNINGER
                    ),
                ),
            )
        )

        sendBehandlingFlytStoppetHendelse(settPåVentHendelse)

        val oppgave = hentOppgave(oppgaveId)
        assertThat(oppgave.reservertAv).isEqualTo("Veileder")

        val åpneoppgaver = hentOppgaverForBehandling(TEST_BEHANDLINGREF).filter { it.status == Status.OPPRETTET }
        assertThat(åpneoppgaver.size).isEqualTo(1)
        assertThat(åpneoppgaver.first().påVentTil).isEqualTo(nå.plusDays(8).toLocalDate())
        assertThat(åpneoppgaver.first().avklaringsbehovKode).isEqualTo("5003")
        assertThat(åpneoppgaver.first().returInformasjon?.status).isEqualTo(ReturStatus.RETUR_FRA_KVALITETSSIKRER)
    }

    @Test
    fun `Oppgaver skal ikke reserveres til Kelvin selv om Kelvin setter dem på vent`() {
        val oppgaveId = opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.AVKLAR_SYKDOM.kode.name),
        )

        val nå = LocalDateTime.now()

        val hendelse = behandlingFlytHendelse(TEST_SAKSNUMMER, TEST_BEHANDLINGREF) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Veileder", nå.minusHours(9))
            }
        }
        sendBehandlingFlytStoppetHendelse(hendelse)

        // ny hendelse gjenåpner oppgave og setter den på vent
        val hendelse2 =
            behandlingFlytHendelse(
                TEST_SAKSNUMMER, TEST_BEHANDLINGREF, erPåVent = true
            ) {
                avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                    endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
                    endring(AvklaringsbehovStatus.AVSLUTTET, "Veileder", nå.minusHours(9))
                    endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(8))
                }
                avklaringsbehov(Definisjon.VENT_PÅ_OPPFØLGING, AvklaringsbehovStatus.OPPRETTET) {
                    endring(
                        AvklaringsbehovStatus.OPPRETTET,
                        "Kelvin",
                        nå.minusHours(8),
                        frist = nå.plusDays(2).toLocalDate(),
                        årsakTilSettPåVent = ÅrsakTilSettPåVent.VENTER_PÅ_OPPLYSNINGER
                    )
                }
            }

        sendBehandlingFlytStoppetHendelse(hendelse2)

        // skal ikke reserveres til Kelvin
        val oppgave = hentOppgave(oppgaveId)
        assertThat(oppgave.reservertAv).isNull()
    }

    @Test
    fun `Oppgaver på vent skal ikke reserveres på nytt etter avreservering`() {
        opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.AVKLAR_SYKDOM.kode.name),
        )

        val saksbehandler = "saksbehandlerident"

        val nå = LocalDateTime.now()

        // saksbehandler setter sak på vent i sykdomssteget
        val hendelse = behandlingFlytHendelse(TEST_SAKSNUMMER, TEST_BEHANDLINGREF, erPåVent = true, aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                endring(
                    AvklaringsbehovStatus.OPPRETTET,
                    "Kelvin",
                    nå.minusHours(8),
                )
            }
            avklaringsbehov(Definisjon.VENT_PÅ_OPPFØLGING, AvklaringsbehovStatus.OPPRETTET) {
                endring(
                    AvklaringsbehovStatus.OPPRETTET,
                    saksbehandler,
                    nå.minusHours(8),
                    frist = nå.plusDays(2).toLocalDate(),
                    årsakTilSettPåVent = ÅrsakTilSettPåVent.VENTER_PÅ_OPPLYSNINGER
                )
            }
        }
        sendBehandlingFlytStoppetHendelse(hendelse)

        val oppgavePåVent = hentOppgaverForBehandling(TEST_BEHANDLINGREF).first()
        assertThat(oppgavePåVent.reservertAv).isEqualTo(saksbehandler)
        assertThat(oppgavePåVent.påVentTil).isNotNull()

        // saksbehandler avreserverer
        avreserverOppgave(oppgavePåVent.oppgaveId(), saksbehandler)

        // ny hendelse
        val nyttMottattDokument = hendelse.copy(
            mottattDokumenter = listOf(
                MottattDokumentDto(
                    type = InnsendingType.LEGEERKLÆRING,
                    referanse = InnsendingReferanse(id = InnsendingId(UUID.randomUUID())),
                    mottattTidspunkt = LocalDateTime.now(),
                )
            )
        )
        sendBehandlingFlytStoppetHendelse(nyttMottattDokument)

        val oppgaveMedMottattDokument = hentOppgaverForBehandling(TEST_BEHANDLINGREF).first()
        assertThat(oppgaveMedMottattDokument.harUlesteDokumenter).isTrue()

        // Oppgave skal ikke reserveres til saksbehandler igjen
        assertThat(oppgaveMedMottattDokument.påVentTil).isNotNull()
        assertThat(oppgaveMedMottattDokument.reservertAv).isNull()

    }

    @Test
    fun `Oppgaver skal markeres som retur fra veileder når kvalitetssikringsoppgave gjenåpnes`() {
        val nå = LocalDateTime.now()

        val oppgaveId = opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.AVKLAR_SYKDOM.kode.name),
        )

        // Kvalitetssikrer til veileder til kvalitetssikrer
        val tilKvalitetssikrer = behandlingFlytHendelse(
            TEST_SAKSNUMMER,
            TEST_BEHANDLINGREF,
            aktivtAvklaringsbehov = Definisjon.KVALITETSSIKRING

        ) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Veileder", nå.minusHours(9))
            }
            avklaringsbehov(Definisjon.KVALITETSSIKRING, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(9))
            }
        }
        sendBehandlingFlytStoppetHendelse(tilKvalitetssikrer)
        val kvalitetssikringsOppgave =
            hentOppgaverForBehandling(TEST_BEHANDLINGREF).first { it.status == Status.OPPRETTET }
        assertThat(kvalitetssikringsOppgave.avklaringsbehovKode).isEqualTo(Definisjon.KVALITETSSIKRING.kode.name)


        val returFraKvalitetssikrer = behandlingFlytHendelse(
            TEST_SAKSNUMMER, TEST_BEHANDLINGREF,
            aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM
        ) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.SENDT_TILBAKE_FRA_KVALITETSSIKRER) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Veileder", nå.minusHours(9))
                endring(
                    AvklaringsbehovStatus.SENDT_TILBAKE_FRA_KVALITETSSIKRER,
                    "Kvalitetssikrer",
                    nå.minusHours(8),
                    årsakTilRetur = listOf(
                        ÅrsakTilRetur(ÅrsakTilReturKode.MANGELFULL_BEGRUNNELSE)
                    ),
                    begrunnelse = "Fordi det er en feil"
                )
            }
            avklaringsbehov(Definisjon.KVALITETSSIKRING, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(9))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Kvalitetssikrer", nå.minusHours(8))
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(8))
            }
        }
        sendBehandlingFlytStoppetHendelse(returFraKvalitetssikrer)

        val returOppgave = hentOppgave(oppgaveId)

        assertThat(returOppgave.returInformasjon?.status).isEqualTo(ReturStatus.RETUR_FRA_KVALITETSSIKRER)
        assertThat(returOppgave.avklaringsbehovKode).isEqualTo(Definisjon.AVKLAR_SYKDOM.kode.name)
        assertThat(returOppgave.returInformasjon?.endretAv).isEqualTo("Kvalitetssikrer")

        val returTilKvalitetssikrer = behandlingFlytHendelse(
            TEST_SAKSNUMMER, TEST_BEHANDLINGREF,
            aktivtAvklaringsbehov = Definisjon.KVALITETSSIKRING
        ) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Veileder", nå.minusHours(9))
                endring(
                    AvklaringsbehovStatus.SENDT_TILBAKE_FRA_KVALITETSSIKRER,
                    "Kvalitetssikrer",
                    nå.minusHours(8),
                    årsakTilRetur = listOf(
                        ÅrsakTilRetur(ÅrsakTilReturKode.MANGELFULL_BEGRUNNELSE)
                    ),
                    begrunnelse = "Fordi det er en feil"
                )
                endring(AvklaringsbehovStatus.AVSLUTTET, "Veileder", nå.minusHours(7))
            }
            avklaringsbehov(Definisjon.KVALITETSSIKRING, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(9))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Kvalitetssikrer", nå.minusHours(8))
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(8))
            }
        }
        sendBehandlingFlytStoppetHendelse(returTilKvalitetssikrer)

        val returTilToTrinn = hentOppgaverForBehandling(TEST_BEHANDLINGREF).first { it.status == Status.OPPRETTET }
        assertThat(returTilToTrinn.returInformasjon?.status).isEqualTo(ReturStatus.RETUR_FRA_VEILEDER)
        assertThat(returTilToTrinn.returInformasjon?.endretAv).isEqualTo("Veileder")
        assertThat(returTilToTrinn.avklaringsbehovKode).isEqualTo(Definisjon.KVALITETSSIKRING.kode.name)
    }

    @Test
    fun `Oppgaver skal markeres som retur fra saksbehandler når beslutteroppgave gjenåpnes`() {
        val nå = LocalDateTime.now()

        val oppgaveId = opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.FASTSETT_BEREGNINGSTIDSPUNKT.kode.name),
        )

        // Beslutter til veileder til beslutter
        val tilBeslutter = behandlingFlytHendelse(TEST_SAKSNUMMER, TEST_BEHANDLINGREF, aktivtAvklaringsbehov = Definisjon.FATTE_VEDTAK) {
            avklaringsbehov(Definisjon.FASTSETT_BEREGNINGSTIDSPUNKT, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Saksbehandler", nå.minusHours(9))
            }
            avklaringsbehov(Definisjon.FATTE_VEDTAK, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(5))
            }
        }
        sendBehandlingFlytStoppetHendelse(tilBeslutter)
        val kvalitetssikringsOppgave =
            hentOppgaverForBehandling(TEST_BEHANDLINGREF).first { it.status == Status.OPPRETTET }
        assertThat(kvalitetssikringsOppgave.avklaringsbehovKode).isEqualTo(Definisjon.FATTE_VEDTAK.kode.name)


        val returFraBeslutter = behandlingFlytHendelse(TEST_SAKSNUMMER, TEST_BEHANDLINGREF, aktivtAvklaringsbehov = Definisjon.FASTSETT_BEREGNINGSTIDSPUNKT) {
            avklaringsbehov(
                Definisjon.FASTSETT_BEREGNINGSTIDSPUNKT,
                AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER
            ) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Saksbehandler", nå.minusHours(9))
                endring(
                    AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER, "Beslutter", nå.minusHours(6),
                    begrunnelse = "Fordi det er en feil",
                    årsakTilRetur = listOf(ÅrsakTilRetur(ÅrsakTilReturKode.MANGLENDE_UTREDNING))
                )
            }
            avklaringsbehov(Definisjon.FATTE_VEDTAK, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(5))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Beslutter", nå.minusHours(5))
            }
        }
        sendBehandlingFlytStoppetHendelse(returFraBeslutter)

        val returOppgave = hentOppgave(oppgaveId)

        assertThat(returOppgave.returInformasjon?.status).isEqualTo(ReturStatus.RETUR_FRA_BESLUTTER)
        assertThat(returOppgave.avklaringsbehovKode).isEqualTo(Definisjon.FASTSETT_BEREGNINGSTIDSPUNKT.kode.name)
        assertThat(returOppgave.returInformasjon?.endretAv).isEqualTo("Beslutter")

        val returTilBeslutter = behandlingFlytHendelse(TEST_SAKSNUMMER, TEST_BEHANDLINGREF, aktivtAvklaringsbehov = Definisjon.FATTE_VEDTAK) {
            avklaringsbehov(Definisjon.FASTSETT_BEREGNINGSTIDSPUNKT, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Veileder", nå.minusHours(9))
                endring(
                    AvklaringsbehovStatus.SENDT_TILBAKE_FRA_BESLUTTER, "Beslutter", nå.minusHours(6),
                    begrunnelse = "Fordi det er en feil",
                    årsakTilRetur = listOf(ÅrsakTilRetur(ÅrsakTilReturKode.MANGLENDE_UTREDNING))
                )
                endring(AvklaringsbehovStatus.AVSLUTTET, "Saksbehandler", nå.minusHours(5))
            }
            avklaringsbehov(Definisjon.FATTE_VEDTAK, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(5))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Beslutter", nå.minusHours(5))
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(4))
            }
        }
        sendBehandlingFlytStoppetHendelse(returTilBeslutter)

        val returTilToTrinn = hentOppgaverForBehandling(TEST_BEHANDLINGREF).first { it.status == Status.OPPRETTET }
        assertThat(returTilToTrinn.returInformasjon?.status).isEqualTo(ReturStatus.RETUR_FRA_SAKSBEHANDLER)
        assertThat(returTilToTrinn.returInformasjon?.endretAv).isEqualTo("Saksbehandler")
        assertThat(returTilToTrinn.avklaringsbehovKode).isEqualTo(Definisjon.FATTE_VEDTAK.kode.name)
    }

    @Test
    fun `Lagrer utløpt ventefrist på oppgave når behandling tas av vent`() {
        opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.AVKLAR_SYKDOM.kode.name),
        )

        val nå = LocalDateTime.now()

        val hendelsePåVent = behandlingFlytHendelse(TEST_SAKSNUMMER, TEST_BEHANDLINGREF, erPåVent = true, aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(2))
            }
            avklaringsbehov(Definisjon.BESTILL_LEGEERKLÆRING, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(1), frist = LocalDate.now())
            }
        }

        sendBehandlingFlytStoppetHendelse(hendelsePåVent)

        val oppgavePåVent = hentOppgaverForBehandling(TEST_BEHANDLINGREF).first { it.status == Status.OPPRETTET }
        assertThat(oppgavePåVent.erPåVent).isTrue()
        assertThat(oppgavePåVent.påVentTil).isEqualTo(LocalDate.now())

        val hendelseTattAvVent = behandlingFlytHendelse(TEST_SAKSNUMMER, TEST_BEHANDLINGREF, aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(2))
            }
            avklaringsbehov(Definisjon.BESTILL_LEGEERKLÆRING, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(1), frist = LocalDate.now())
                endring(AvklaringsbehovStatus.AVSLUTTET, "Kelvin", nå)
            }
        }

        sendBehandlingFlytStoppetHendelse(hendelseTattAvVent)

        val oppgaveTattAvVent = hentOppgaverForBehandling(TEST_BEHANDLINGREF).first { it.status == Status.OPPRETTET }
        assertThat(oppgaveTattAvVent.erPåVent).isFalse
        assertThat(oppgaveTattAvVent.påVentTil).isNull()
        assertThat(oppgaveTattAvVent.utløptVentefrist).isEqualTo(LocalDate.now())

        // sender oppdatering på oppgave, tidligere utløptVentefrist skal videreføres

        val hendelseOppdatering = behandlingFlytHendelse(TEST_SAKSNUMMER, TEST_BEHANDLINGREF, aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(2))
            }
            avklaringsbehov(Definisjon.BESTILL_LEGEERKLÆRING, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(1), frist = LocalDate.now())
                endring(AvklaringsbehovStatus.AVSLUTTET, "Kelvin", nå)
            }
        }

        sendBehandlingFlytStoppetHendelse(hendelseOppdatering)
        val oppgaveEtterOppdatering =
            hentOppgaverForBehandling(TEST_BEHANDLINGREF).first { it.status == Status.OPPRETTET }
        assertThat(oppgaveEtterOppdatering.utløptVentefrist).isEqualTo(LocalDate.now())

        // setter på vent på nytt, utløptVentefrist skal da bli borte
        val hendelseSettPåVentIgjen = behandlingFlytHendelse(TEST_SAKSNUMMER, TEST_BEHANDLINGREF, erPåVent = true, aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(2))
            }
            avklaringsbehov(Definisjon.BESTILL_LEGEERKLÆRING, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(1), frist = LocalDate.now())
                endring(AvklaringsbehovStatus.AVSLUTTET, "Kelvin", nå)
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.plusHours(1), frist = LocalDate.now().plusDays(1))
            }
        }

        sendBehandlingFlytStoppetHendelse(hendelseSettPåVentIgjen)
        val settPåVentIgjen = hentOppgaverForBehandling(TEST_BEHANDLINGREF).first { it.status == Status.OPPRETTET }
        assertThat(settPåVentIgjen.utløptVentefrist).isNull()

    }

    @Test
    fun `Lagrer ikke utløpt ventefrist hvis saksbehandler tok behandling av vent`() {
        opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.AVKLAR_SYKDOM.kode.name),
        )

        val nå = LocalDateTime.now()

        val hendelsePåVent = behandlingFlytHendelse(TEST_SAKSNUMMER, TEST_BEHANDLINGREF, erPåVent = true, aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(2))
            }
            avklaringsbehov(Definisjon.BESTILL_LEGEERKLÆRING, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(1), frist = LocalDate.now())
            }
        }

        sendBehandlingFlytStoppetHendelse(hendelsePåVent)

        val oppgavePåVent = hentOppgaverForBehandling(TEST_BEHANDLINGREF).first { it.status == Status.OPPRETTET }
        assertThat(oppgavePåVent.erPåVent).isTrue()
        assertThat(oppgavePåVent.påVentTil).isEqualTo(LocalDate.now())

        val hendelseTattAvVent = behandlingFlytHendelse(TEST_SAKSNUMMER, TEST_BEHANDLINGREF, aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(2))
            }
            avklaringsbehov(Definisjon.BESTILL_LEGEERKLÆRING, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(1), frist = LocalDate.now())
                endring(
                    // siste endring med status avsluttet på siste avsluttede ventebehov er endret av saksbehandler
                    AvklaringsbehovStatus.AVSLUTTET, "saksbehandler", nå
                )
            }
        }

        sendBehandlingFlytStoppetHendelse(hendelseTattAvVent)

        val oppgaveTattAvVent = hentOppgaverForBehandling(TEST_BEHANDLINGREF).first { it.status == Status.OPPRETTET }
        assertThat(oppgaveTattAvVent.erPåVent).isFalse()
        assertThat(oppgaveTattAvVent.påVentTil).isNull()
        assertThat(oppgaveTattAvVent.utløptVentefrist).isNull()
    }

    @Test
    fun `Lagrer utløpt ventefrist på postmottak-oppgaver`() {
        opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            avklaringsbehovKode = AvklaringsbehovKode(no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.AVKLAR_SAK.kode.name),
        )

        val nå = LocalDateTime.now()
        val settPåVentHendelse = DokumentflytStoppetHendelse(
            journalpostId = JournalpostId(123L),
            ident = "1234",
            referanse = TEST_BEHANDLINGREF.referanse,
            behandlingType = no.nav.aap.postmottak.kontrakt.behandling.TypeBehandling.Journalføring,
            status = no.nav.aap.postmottak.kontrakt.behandling.Status.OPPRETTET,
            aktivtAvklaringsbehov = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.AVKLAR_SAK,
            avklaringsbehov = listOf(
                no.nav.aap.postmottak.kontrakt.hendelse.AvklaringsbehovHendelseDto(
                    avklaringsbehovDefinisjon = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.AVKLAR_SAK,
                    status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.OPPRETTET,
                    endringer = listOf(
                        no.nav.aap.postmottak.kontrakt.hendelse.EndringDTO(
                            status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.OPPRETTET,
                            endretAv = "Kelvin",
                            tidsstempel = nå.minusDays(2)
                        )
                    ),
                ),
                no.nav.aap.postmottak.kontrakt.hendelse.AvklaringsbehovHendelseDto(
                    avklaringsbehovDefinisjon = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.MANUELT_SATT_PÅ_VENT,
                    status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.OPPRETTET,
                    endringer = listOf(
                        no.nav.aap.postmottak.kontrakt.hendelse.EndringDTO(
                            status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.OPPRETTET,
                            endretAv = "Saksbehandler",
                            frist = LocalDate.now(),
                        )
                    ),
                ),
            ),
            opprettetTidspunkt = nå.minusDays(2),
            hendelsesTidspunkt = nå.minusHours(5),
        )

        sendDokumentFlytStoppetHendelse(settPåVentHendelse)

        val oppgavePåVent = hentOppgaverForBehandling(TEST_BEHANDLINGREF).first { it.status == Status.OPPRETTET }
        assertThat(oppgavePåVent.erPåVent).isTrue()
        assertThat(oppgavePåVent.avklaringsbehovKode).isEqualTo(no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.AVKLAR_SAK.kode.name)
        assertThat(oppgavePåVent.påVentTil).isEqualTo(LocalDate.now())

        val hendelseTattAvVent = DokumentflytStoppetHendelse(
            journalpostId = JournalpostId(123L),
            ident = "1234",
            referanse = TEST_BEHANDLINGREF.referanse,
            behandlingType = no.nav.aap.postmottak.kontrakt.behandling.TypeBehandling.Journalføring,
            status = no.nav.aap.postmottak.kontrakt.behandling.Status.OPPRETTET,
            aktivtAvklaringsbehov = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.AVKLAR_SAK,
            avklaringsbehov = listOf(
                no.nav.aap.postmottak.kontrakt.hendelse.AvklaringsbehovHendelseDto(
                    avklaringsbehovDefinisjon = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.AVKLAR_SAK,
                    status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.OPPRETTET,
                    endringer = listOf(
                        no.nav.aap.postmottak.kontrakt.hendelse.EndringDTO(
                            status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.OPPRETTET,
                            endretAv = "Kelvin",
                            tidsstempel = nå.minusDays(2)
                        )
                    ),
                ),
                no.nav.aap.postmottak.kontrakt.hendelse.AvklaringsbehovHendelseDto(
                    avklaringsbehovDefinisjon = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.MANUELT_SATT_PÅ_VENT,
                    status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.AVSLUTTET,
                    endringer = listOf(
                        no.nav.aap.postmottak.kontrakt.hendelse.EndringDTO(
                            status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.OPPRETTET,
                            endretAv = "Saksbehandler",
                            tidsstempel = nå.minusDays(1),
                            frist = LocalDate.now(),
                        ),
                        no.nav.aap.postmottak.kontrakt.hendelse.EndringDTO(
                            status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.AVSLUTTET,
                            endretAv = "Kelvin",
                            tidsstempel = nå
                        )
                    ),
                ),
            ),
            opprettetTidspunkt = nå.minusDays(2),
            hendelsesTidspunkt = nå.minusHours(5)
        )
        sendDokumentFlytStoppetHendelse(hendelseTattAvVent)

        val oppgaveTattAvVent = hentOppgaverForBehandling(TEST_BEHANDLINGREF).first { it.status == Status.OPPRETTET }
        assertThat(oppgaveTattAvVent.erPåVent).isFalse()
        assertThat(oppgaveTattAvVent.påVentTil).isNull()
        assertThat(oppgaveTattAvVent.utløptVentefrist).isEqualTo(LocalDate.now())
    }

    @Test
    fun `Trekk søknad-oppgaver rutes til Nav-kontor dersom de lå hos Nav-kontor fra før av`() {
        opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.AVKLAR_SYKDOM.kode.name),
        )
        val nå = LocalDateTime.now()

        // sak på sykdomssteget
        val tilSykdom = behandlingFlytHendelse(TEST_SAKSNUMMER, TEST_BEHANDLINGREF, aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(2))
            }
        }
        sendBehandlingFlytStoppetHendelse(tilSykdom)

        val oppgaveSykdom = hentOppgaverForBehandling(TEST_BEHANDLINGREF).first()
        assertThat(oppgaveSykdom.avklaringsbehovKode).isEqualTo(Definisjon.AVKLAR_SYKDOM.kode.name)

        // søknad trekkes fra sykdomssteget
        val trekkSøknad = behandlingFlytHendelse(
            TEST_SAKSNUMMER, TEST_BEHANDLINGREF,
            aktivtAvklaringsbehov = Definisjon.VURDER_TREKK_AV_SØKNAD,
            vurderingsbehov = listOf("SØKNAD", "SØKNAD_TRUKKET")
        ) {
            avklaringsbehov(Definisjon.VURDER_TREKK_AV_SØKNAD, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(1))
            }
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(2))
            }
        }
        sendBehandlingFlytStoppetHendelse(trekkSøknad)

        val oppgaveSøknadTrukket = hentOppgaverForBehandling(TEST_BEHANDLINGREF).first { it.status != Status.AVSLUTTET }
        assertThat(oppgaveSøknadTrukket.avklaringsbehovKode).isEqualTo(Definisjon.VURDER_TREKK_AV_SØKNAD.kode.name)
        assertThat(oppgaveSøknadTrukket.enhet).isEqualTo(ENHET_NAV_ASKER)
    }

    @Test
    fun `Hvis postmottak-hendelse ikke har saksnummer, utled saksnummeret fra oppgavehistorikk på bruker`() {
        val saksnummer = Saksnummer("112233")
        val behandlingsref = BehandlingReferanse(UUID.randomUUID())
        val nå = LocalDateTime.now()

        val opprett115Hendelse = behandlingFlytHendelse(
            saksnummer, behandlingsref, aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM
        ) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(2))
            }
        }
        sendBehandlingFlytStoppetHendelse(opprett115Hendelse)

        // sjekker at det finnes oppgave med saksnummer
        val oppgaveSykdom = hentOppgaverForBehandling(behandlingsref).first()
        assertThat(oppgaveSykdom.saksnummer).isEqualTo(saksnummer.toString())

        val behandlingsRefPostmottak = BehandlingReferanse(UUID.randomUUID())

        val dokumentflytHendelseUtenSaksnummer = DokumentflytStoppetHendelse(
            journalpostId = JournalpostId(123L),
            ident = "12345678901",
            referanse = behandlingsRefPostmottak.referanse,
            behandlingType = no.nav.aap.postmottak.kontrakt.behandling.TypeBehandling.Journalføring,
            status = no.nav.aap.postmottak.kontrakt.behandling.Status.OPPRETTET,
            avklaringsbehov = listOf(
                no.nav.aap.postmottak.kontrakt.hendelse.AvklaringsbehovHendelseDto(
                    avklaringsbehovDefinisjon = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.AVKLAR_SAK,
                    status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.OPPRETTET,
                    endringer = listOf(
                        no.nav.aap.postmottak.kontrakt.hendelse.EndringDTO(
                            status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.OPPRETTET,
                            endretAv = "Kelvin",
                            tidsstempel = nå.minusDays(2)
                        )
                    ),
                ),
            ),
            aktivtAvklaringsbehov = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.AVKLAR_SAK,
            opprettetTidspunkt = nå.minusDays(2),
            hendelsesTidspunkt = nå.minusHours(5),
        )

        sendDokumentFlytStoppetHendelse(dokumentflytHendelseUtenSaksnummer)

        // postmottak-oppgaven skal ha samme saksnummer som behandlingsflyt sendte med tidligere
        val oppgavePostmottak = hentOppgaverForBehandling(behandlingsRefPostmottak).first()
        assertThat(oppgavePostmottak.saksnummer).isEqualTo(saksnummer.toString())
    }

    @Test
    fun `Postmottak skal ikke få saksnummer fra 11-12-oppgave på samme person`() {
        val nå = LocalDateTime.now()

        sendOppgaveOppdatering(vurdering1112Hendelse(UUID.randomUUID(), Vurdering1112Status.ÅPEN).tilOppgaveOppdatering())

        val behandlingsRefPostmottak = BehandlingReferanse(UUID.randomUUID())
        sendDokumentFlytStoppetHendelse(
            DokumentflytStoppetHendelse(
                journalpostId = JournalpostId(124L),
                ident = "12345678901",
                referanse = behandlingsRefPostmottak.referanse,
                behandlingType = no.nav.aap.postmottak.kontrakt.behandling.TypeBehandling.Journalføring,
                status = no.nav.aap.postmottak.kontrakt.behandling.Status.OPPRETTET,
                avklaringsbehov = listOf(
                    no.nav.aap.postmottak.kontrakt.hendelse.AvklaringsbehovHendelseDto(
                        avklaringsbehovDefinisjon = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.AVKLAR_SAK,
                        status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.OPPRETTET,
                        endringer = listOf(
                            no.nav.aap.postmottak.kontrakt.hendelse.EndringDTO(
                                status = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Status.OPPRETTET,
                                endretAv = "Kelvin",
                                tidsstempel = nå.minusDays(2)
                            )
                        ),
                    ),
                ),
                aktivtAvklaringsbehov = no.nav.aap.postmottak.kontrakt.avklaringsbehov.Definisjon.AVKLAR_SAK,
                opprettetTidspunkt = nå.minusDays(2),
                hendelsesTidspunkt = nå.minusHours(5),
            )
        )

        val oppgavePostmottak = hentOppgaverForBehandling(behandlingsRefPostmottak).first()
        assertThat(oppgavePostmottak.saksnummer).isNull()
    }

    @Test
    fun `11-12-vurdering fra Arena går gjennom vurdering, retur og beslutning`() {
        val referanse = UUID.randomUUID()
        val behandlingsref = BehandlingReferanse(referanse)
        val retur = Vurdering1112Retur("B123456", "Mangler dokumentasjon", LocalDateTime.now().minusHours(1))

        // Opprettet: veilederoppgave
        sendOppgaveOppdatering(vurdering1112Hendelse(referanse, Vurdering1112Status.ÅPEN).tilOppgaveOppdatering())
        val vurderingsoppgave = hentOppgaverForBehandling(behandlingsref).single()
        assertThat(vurderingsoppgave.avklaringsbehovKode).isEqualTo(Vurdering1112AvklaringsbehovKoder.VURDER_11_12.kode)
        assertThat(vurderingsoppgave.behandlingstype).isEqualTo(Behandlingstype.ARENA_UNNTAK_11_12)
        assertThat(vurderingsoppgave.saksnummer).isEqualTo("2024-123")
        assertThat(vurderingsoppgave.status).isEqualTo(Status.OPPRETTET)

        // Til beslutning: veilederoppgaven lukkes, beslutteroppgave opprettes
        sendOppgaveOppdatering(
            vurdering1112Hendelse(
                referanse,
                Vurdering1112Status.TIL_BESLUTNING,
                sendtTilBeslutningAv = "V123456",
                vurdertAv = listOf("V123456"),
            ).tilOppgaveOppdatering()
        )
        assertThat(hentOppgaverForBehandling(behandlingsref).filter { it.status == Status.OPPRETTET }.map { it.avklaringsbehovKode })
            .containsExactly(Vurdering1112AvklaringsbehovKoder.BESLUTT_11_12.kode)
        assertThat(hentIkkeBesluttere(behandlingsref)).containsExactly("V123456")

        // Sendt tilbake: veilederoppgaven gjenåpnes med retur og reserveres til veilederen
        sendOppgaveOppdatering(
            vurdering1112Hendelse(
                referanse,
                Vurdering1112Status.SENDT_TILBAKE,
                sendtTilBeslutningAv = "V123456",
                retur = retur,
                vurdertAv = listOf("V123456"),
            ).tilOppgaveOppdatering()
        )
        val returOppgave = hentOppgaverForBehandling(behandlingsref).single { it.status == Status.OPPRETTET }
        assertThat(returOppgave.avklaringsbehovKode).isEqualTo(Vurdering1112AvklaringsbehovKoder.VURDER_11_12.kode)
        assertThat(returOppgave.returInformasjon?.status).isEqualTo(ReturStatus.RETUR_FRA_BESLUTTER)
        assertThat(returOppgave.returInformasjon?.begrunnelse).isEqualTo("Mangler dokumentasjon")
        assertThat(returOppgave.returInformasjon?.endretAv).isEqualTo("B123456")
        assertThat(returOppgave.reservertAv).isEqualTo("V123456")

        // Til beslutning igjen
        sendOppgaveOppdatering(
            vurdering1112Hendelse(
                referanse,
                Vurdering1112Status.TIL_BESLUTNING,
                sendtTilBeslutningAv = "V123456",
                vurdertAv = listOf("V123456"),
            ).tilOppgaveOppdatering()
        )
        assertThat(hentOppgaverForBehandling(behandlingsref).filter { it.status == Status.OPPRETTET }.map { it.avklaringsbehovKode })
            .containsExactly(Vurdering1112AvklaringsbehovKoder.BESLUTT_11_12.kode)

        // Besluttet: alle oppgaver lukkes
        sendOppgaveOppdatering(
            vurdering1112Hendelse(referanse, Vurdering1112Status.BESLUTTET, vurdertAv = listOf("V123456"))
                .tilOppgaveOppdatering()
        )
        val avsluttet = hentOppgaverForBehandling(behandlingsref)
        assertThat(avsluttet).hasSize(2)
        assertThat(avsluttet).allMatch { it.status == Status.AVSLUTTET }
    }

    @Test
    fun `11-12-vurdering som avsluttes fra åpen lukker vurderingsoppgaven uten beslutteroppgave`() {
        val referanse = UUID.randomUUID()
        val behandlingsref = BehandlingReferanse(referanse)

        sendOppgaveOppdatering(vurdering1112Hendelse(referanse, Vurdering1112Status.ÅPEN).tilOppgaveOppdatering())
        assertThat(hentOppgaverForBehandling(behandlingsref).single().status).isEqualTo(Status.OPPRETTET)

        sendOppgaveOppdatering(vurdering1112Hendelse(referanse, Vurdering1112Status.AVSLUTTET).tilOppgaveOppdatering())

        val oppgaver = hentOppgaverForBehandling(behandlingsref)
        assertThat(oppgaver).hasSize(1)
        assertThat(oppgaver.single().avklaringsbehovKode).isEqualTo(Vurdering1112AvklaringsbehovKoder.VURDER_11_12.kode)
        assertThat(oppgaver.single().status).isEqualTo(Status.AVSLUTTET)
    }

    @Test
    fun `11-12-vurdering som avsluttes etter retur lukker alle oppgaver`() {
        val referanse = UUID.randomUUID()
        val behandlingsref = BehandlingReferanse(referanse)

        sendOppgaveOppdatering(vurdering1112Hendelse(referanse, Vurdering1112Status.ÅPEN).tilOppgaveOppdatering())
        sendOppgaveOppdatering(
            vurdering1112Hendelse(referanse, Vurdering1112Status.TIL_BESLUTNING, sendtTilBeslutningAv = "V123456")
                .tilOppgaveOppdatering()
        )
        sendOppgaveOppdatering(
            vurdering1112Hendelse(
                referanse,
                Vurdering1112Status.SENDT_TILBAKE,
                sendtTilBeslutningAv = "V123456",
                retur = Vurdering1112Retur("B123456", "Ikke relevant", LocalDateTime.now().minusHours(1)),
            ).tilOppgaveOppdatering()
        )
        assertThat(hentOppgaverForBehandling(behandlingsref).single { it.status == Status.OPPRETTET }.avklaringsbehovKode)
            .isEqualTo(Vurdering1112AvklaringsbehovKoder.VURDER_11_12.kode)

        sendOppgaveOppdatering(vurdering1112Hendelse(referanse, Vurdering1112Status.AVSLUTTET).tilOppgaveOppdatering())

        val oppgaver = hentOppgaverForBehandling(behandlingsref)
        assertThat(oppgaver.map { it.avklaringsbehovKode }).containsExactlyInAnyOrder(
            Vurdering1112AvklaringsbehovKoder.VURDER_11_12.kode,
            Vurdering1112AvklaringsbehovKoder.BESLUTT_11_12.kode,
        )
        assertThat(oppgaver).allMatch { it.status == Status.AVSLUTTET }
    }

    @Test
    fun `ny 11-12-vurdering på samme Arena-sak etter avsluttet vurdering får egen oppgave`() {
        val førsteReferanse = UUID.randomUUID()
        val andreReferanse = UUID.randomUUID()

        sendOppgaveOppdatering(vurdering1112Hendelse(førsteReferanse, Vurdering1112Status.ÅPEN).tilOppgaveOppdatering())
        sendOppgaveOppdatering(vurdering1112Hendelse(førsteReferanse, Vurdering1112Status.AVSLUTTET).tilOppgaveOppdatering())
        sendOppgaveOppdatering(vurdering1112Hendelse(andreReferanse, Vurdering1112Status.ÅPEN).tilOppgaveOppdatering())

        val første = hentOppgaverForBehandling(BehandlingReferanse(førsteReferanse)).single()
        val andre = hentOppgaverForBehandling(BehandlingReferanse(andreReferanse)).single()
        assertThat(første.status).isEqualTo(Status.AVSLUTTET)
        assertThat(andre.status).isEqualTo(Status.OPPRETTET)
        assertThat(andre.saksnummer).isEqualTo(første.saksnummer)
    }

    @Test
    fun `hendelse uten vurdertAv beholder lagrede ikke-besluttere`() {
        val referanse = UUID.randomUUID()
        val behandlingsref = BehandlingReferanse(referanse)

        sendOppgaveOppdatering(
            vurdering1112Hendelse(
                referanse, Vurdering1112Status.TIL_BESLUTNING, sendtTilBeslutningAv = "V123456", vurdertAv = listOf("V123456")
            ).tilOppgaveOppdatering()
        )
        sendOppgaveOppdatering(
            vurdering1112Hendelse(referanse, Vurdering1112Status.TIL_BESLUTNING, sendtTilBeslutningAv = "V123456")
                .tilOppgaveOppdatering()
        )

        assertThat(hentIkkeBesluttere(behandlingsref)).containsExactly("V123456")
    }

    private fun vurdering1112Hendelse(
        referanse: UUID,
        status: Vurdering1112Status,
        sendtTilBeslutningAv: String? = null,
        retur: Vurdering1112Retur? = null,
        vurdertAv: List<String>? = null,
    ) = Vurdering1112OppdatertHendelse(
        referanse = referanse,
        arenasaksnummer = "2024-123",
        personIdent = "12345678901",
        opprettetTidspunkt = LocalDateTime.now().minusDays(1),
        status = status,
        sendtTilBeslutningAv = sendtTilBeslutningAv,
        sendtTilBeslutningTidspunkt = sendtTilBeslutningAv?.let { LocalDateTime.now().minusHours(2) },
        retur = retur,
        vurdertAv = vurdertAv,
    )

    @Test
    fun `soning i revurdering oppretter og fjerner automatisk hastemarkering`() {
        val behandlingsref = BehandlingReferanse(UUID.randomUUID())
        val saksnummer = Saksnummer("123")
        val nå = LocalDateTime.now()
        val soningHendelse = behandlingFlytHendelse(
            saksnummer = saksnummer,
            referanse = behandlingsref,
            behandlingType = TypeBehandling.Revurdering,
            hendelsesTidspunkt = nå.minusHours(1),
            opprettetTidspunkt = nå.minusDays(3),
            vurderingsbehov = listOf("INSTITUSJONSOPPHOLD"),
            aktivtAvklaringsbehov = Definisjon.AVKLAR_SONINGSFORRHOLD
        ) {
            avklaringsbehov(Definisjon.AVKLAR_SONINGSFORRHOLD, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(2))
            }
        }
        sendBehandlingFlytStoppetHendelse(soningHendelse)

        val hasterMarkeringEtterSoning =
            hentGjeldendeMarkeringerForBehandling(behandlingsref).single { it.markeringType == MarkeringForBehandling.HASTER }
        assertThat(hasterMarkeringEtterSoning.begrunnelse).isEqualTo("Ny soning, mulig stans")
        assertThat(hasterMarkeringEtterSoning.opprettetAv).isEqualTo("Kelvin")

        val utenSoning = behandlingFlytHendelse(
            saksnummer = saksnummer,
            referanse = behandlingsref,
            behandlingType = TypeBehandling.Revurdering,
            hendelsesTidspunkt = nå,
            opprettetTidspunkt = nå.minusDays(3),
            vurderingsbehov = emptyList(),
            aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM
        ) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusMinutes(20))
            }
        }
        sendBehandlingFlytStoppetHendelse(utenSoning)

        val gjeldendeMarkeringer = hentGjeldendeMarkeringerForBehandling(behandlingsref)
        val gjeldendeHastemarkeringer = gjeldendeMarkeringer.filter {
            it.markeringType == MarkeringForBehandling.HASTER
        }
        assertThat(gjeldendeHastemarkeringer).isEmpty()
    }

    @Test
    fun `soning i førstegangsbehandling oppretter ikke automatisk hastemarkering`() {
        val behandlingsref = BehandlingReferanse(UUID.randomUUID())
        val nå = LocalDateTime.now()
        val hendelse = behandlingFlytHendelse(
            saksnummer = Saksnummer("123"),
            referanse = behandlingsref,
            behandlingType = TypeBehandling.Førstegangsbehandling,
            vurderingsbehov = listOf("INSTITUSJONSOPPHOLD"),
            aktivtAvklaringsbehov = Definisjon.AVKLAR_SONINGSFORRHOLD
        )
        {
            avklaringsbehov(Definisjon.AVKLAR_SONINGSFORRHOLD, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(2))
            }
        }
        sendBehandlingFlytStoppetHendelse(hendelse)
        assertThat(
            hentGjeldendeMarkeringerForBehandling(behandlingsref).any { it.markeringType == MarkeringForBehandling.HASTER }).isFalse()
    }

    @Test
    fun `overgang til kvalitetssikring fjerner KLAR_TIL_BEHANDLING markering`() {
        val behandlingsref = BehandlingReferanse(UUID.randomUUID())
        val saksnummer = Saksnummer("123")
        val nå = LocalDateTime.now()

        val hendelseSykdom = behandlingFlytHendelse(
            saksnummer = saksnummer,
            referanse = behandlingsref,
            behandlingType = TypeBehandling.Førstegangsbehandling,
            aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM
        ) {
            avklaringsbehov(definisjon = Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(2))
            }
        }

        val hendelseKvalitetssikrer = behandlingFlytHendelse(
            saksnummer = saksnummer,
            referanse = behandlingsref,
            behandlingType = TypeBehandling.Førstegangsbehandling,
            aktivtAvklaringsbehov = Definisjon.KVALITETSSIKRING
        ) {
            avklaringsbehov(definisjon = Definisjon.KVALITETSSIKRING, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(1))
            }
        }

        sendBehandlingFlytStoppetHendelse(hendelseSykdom)

        dataSource.transaction { connection ->
            MarkeringRepository(connection).lagreMarkeringHendelse(
                referanse = behandlingsref.referanse,
                markering = Markering(
                    markeringType = MarkeringForBehandling.KLAR_TIL_BEHANDLING,
                    opprettetAv = "saksbehandler",
                    opprettetTidspunkt = LocalDateTime.now().minusSeconds(1),
                    hendelseType = MarkeringHendelseType.OPPRETTET
                )
            )
        }

        assertThat(
            hentGjeldendeMarkeringerForBehandling(behandlingsref)
                .map { it.markeringType }
        ).contains(MarkeringForBehandling.KLAR_TIL_BEHANDLING)


        sendBehandlingFlytStoppetHendelse(hendelseKvalitetssikrer)

        assertThat(
            hentGjeldendeMarkeringerForBehandling(behandlingsref)
                .map { it.markeringType }
        ).doesNotContain(MarkeringForBehandling.KLAR_TIL_BEHANDLING)
    }

    @Test
    fun `markering fra kvalitetssikring fjerner ikke KLAR_TIL_BEHANDLING markering`() {
        val behandlingsref = BehandlingReferanse(UUID.randomUUID())
        val saksnummer = Saksnummer("123")
        val nå = LocalDateTime.now()

        val forsteKsHendelse = behandlingFlytHendelse(
            saksnummer = saksnummer,
            referanse = behandlingsref,
            behandlingType = TypeBehandling.Førstegangsbehandling,
            aktivtAvklaringsbehov = Definisjon.KVALITETSSIKRING
        ) {
            avklaringsbehov(definisjon = Definisjon.KVALITETSSIKRING, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(2))
            }
        }

        val andreKsHendelse = forsteKsHendelse.copy(hendelsesTidspunkt = nå.minusHours(1))

        sendBehandlingFlytStoppetHendelse(forsteKsHendelse)

        dataSource.transaction { connection ->
            MarkeringRepository(connection).lagreMarkeringHendelse(
                referanse = behandlingsref.referanse,
                markering = Markering(
                    markeringType = MarkeringForBehandling.KLAR_TIL_BEHANDLING,
                    opprettetAv = "saksbehandler",
                    opprettetTidspunkt = LocalDateTime.now().minusSeconds(1),
                    hendelseType = MarkeringHendelseType.OPPRETTET
                )
            )
        }

        assertThat(
            hentGjeldendeMarkeringerForBehandling(behandlingsref)
                .map { it.markeringType }
        ).contains(MarkeringForBehandling.KLAR_TIL_BEHANDLING)


        sendBehandlingFlytStoppetHendelse(andreKsHendelse)

        assertThat(
            hentGjeldendeMarkeringerForBehandling(behandlingsref)
                .map { it.markeringType }
        ).contains(MarkeringForBehandling.KLAR_TIL_BEHANDLING)
    }

    @Test
    fun `AVSLAG_11_5-markering opprettes og fjernes basert på behandlingsmetadata`() {
        val behandlingsref = BehandlingReferanse(UUID.randomUUID())
        val saksnummer = Saksnummer("123")
        val nå = LocalDateTime.now()

        val hendelseMedAvslag115 = behandlingFlytHendelse(
            saksnummer = saksnummer,
            referanse = behandlingsref,
            behandlingMetadata = BehandlingsflytMetadata.AVSLAG_11_5_FØRSTEGANGSBEHANDLING,
            hendelsesTidspunkt = nå.minusHours(2),
            aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM
        ) {
            avklaringsbehov(definisjon = Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(2))
            }
        }

        sendBehandlingFlytStoppetHendelse(hendelseMedAvslag115)

        assertThat(
            hentGjeldendeMarkeringerForBehandling(behandlingsref).any { it.markeringType == MarkeringForBehandling.AVSLAG_11_5 }
        ).isTrue()

        // Send oppdatert hendelse uten AVSLAG_11_5-metadata — markeringen skal fjernes
        val hendelseUtenAvslag115 = hendelseMedAvslag115.copy(
            hendelsesTidspunkt = nå,
            behandlingMetadata = null,
        )
        sendBehandlingFlytStoppetHendelse(hendelseUtenAvslag115)

        val gjeldendeAvslag115 = hentGjeldendeMarkeringerForBehandling(behandlingsref)
            .firstOrNull { it.markeringType == MarkeringForBehandling.AVSLAG_11_5 }
        assertThat(gjeldendeAvslag115?.hendelseType).isEqualTo(null)
    }

    @Test
    fun `ny sak etter opphør i Arena lagres per behandling og oppdateres når kant i kant endres`() {
        val behandlingsref = BehandlingReferanse(UUID.randomUUID())
        val nå = LocalDateTime.now()
        val kantIKant = NySakEtterOpphørArenaDto(
            erKantIKant = true,
            maksdato = LocalDate.of(2026, 1, 2),
            kravFradato = LocalDate.of(2026, 1, 5)
        )

        val hendelse = behandlingFlytHendelse(
            referanse = behandlingsref,
            hendelsesTidspunkt = nå.minusHours(2),
            aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM,
            nySakEtterOpphørArena = kantIKant
        ) {
            avklaringsbehov(definisjon = Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(2))
            }
        }
        sendBehandlingFlytStoppetHendelse(hendelse)

        assertThat(hentNySakEtterOpphørArena(behandlingsref)).isEqualTo(
            NySakEtterOpphørArena(erKantIKant = true, maksdato = LocalDate.of(2026, 1, 2), kravFradato = LocalDate.of(2026, 1, 5))
        )

        sendBehandlingFlytStoppetHendelse(
            hendelse.copy(hendelsesTidspunkt = nå, nySakEtterOpphørArena = kantIKant.copy(erKantIKant = false))
        )

        assertThat(hentNySakEtterOpphørArena(behandlingsref)?.erKantIKant).isFalse()
    }

    @Test
    fun `lagrer ikke ny sak etter opphør i Arena når hendelsen mangler feltet`() {
        val behandlingsref = BehandlingReferanse(UUID.randomUUID())
        val nå = LocalDateTime.now()

        sendBehandlingFlytStoppetHendelse(
            behandlingFlytHendelse(
                referanse = behandlingsref,
                aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM
            ) {
                avklaringsbehov(definisjon = Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                    endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå)
                }
            }
        )

        assertThat(hentNySakEtterOpphørArena(behandlingsref)).isNull()
    }

    private fun hentNySakEtterOpphørArena(behandlingsref: BehandlingReferanse): NySakEtterOpphørArena? =
        dataSource.transaction(readOnly = true) { connection ->
            NySakEtterOpphørArenaRepository(connection).hent(behandlingsref.referanse)
        }

    @Test
    fun `Skal lagre ned hvem som gjorde forrige kvalitetssikring når KS-oppgave gjenåpnes`() {
        val nå = LocalDateTime.now()

        val behandlingsref = UUID.randomUUID().let(::BehandlingReferanse)
        val oppgaveId = opprettOppgaveWrapper(
            status = Status.AVSLUTTET,
            behandlingRef = behandlingsref.referanse,
            avklaringsbehovKode = AvklaringsbehovKode(Definisjon.AVKLAR_SYKDOM.kode.name),
        )

        // Kvalitetssikrer til veileder til kvalitetssikrer
        val tilKvalitetssikrer = behandlingFlytHendelse(
            TEST_SAKSNUMMER,
            behandlingsref,
            aktivtAvklaringsbehov = Definisjon.KVALITETSSIKRING
        ) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Veileder", nå.minusHours(9))
            }
            avklaringsbehov(Definisjon.KVALITETSSIKRING, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(9))
            }
        }

        sendBehandlingFlytStoppetHendelse(tilKvalitetssikrer)
        val kvalitetssikringsOppgave = hentOppgaverForBehandling(behandlingsref).first { it.status == Status.OPPRETTET }
        assertThat(kvalitetssikringsOppgave.avklaringsbehovKode).isEqualTo(Definisjon.KVALITETSSIKRING.kode.name)
        assertThat(kvalitetssikringsOppgave.forrigeKvalitetssikrerInfo?.forrigeKvalitetssikrerIdent).isNull()


        val returFraKvalitetssikrer = behandlingFlytHendelse(
            TEST_SAKSNUMMER, behandlingsref,
            aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM
        ) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.SENDT_TILBAKE_FRA_KVALITETSSIKRER) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Veileder", nå.minusHours(9))
                endring(
                    AvklaringsbehovStatus.SENDT_TILBAKE_FRA_KVALITETSSIKRER,
                    "Kvalitetssikrer",
                    nå.minusHours(8),
                    årsakTilRetur = listOf(
                        ÅrsakTilRetur(ÅrsakTilReturKode.MANGELFULL_BEGRUNNELSE)
                    ),
                    begrunnelse = "Fordi det er en feil"
                )
            }
            avklaringsbehov(Definisjon.KVALITETSSIKRING, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(9))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Kvalitetssikrer", nå.minusHours(8))
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(8))
            }
        }
        sendBehandlingFlytStoppetHendelse(returFraKvalitetssikrer)

        val returOppgave = hentOppgave(oppgaveId)

        assertThat(returOppgave.returInformasjon?.status).isEqualTo(ReturStatus.RETUR_FRA_KVALITETSSIKRER)
        assertThat(returOppgave.avklaringsbehovKode).isEqualTo(Definisjon.AVKLAR_SYKDOM.kode.name)
        assertThat(returOppgave.forrigeKvalitetssikrerInfo?.forrigeKvalitetssikrerIdent).isNull()

        val returTilKvalitetssikrer = behandlingFlytHendelse(
            TEST_SAKSNUMMER, behandlingsref,
            aktivtAvklaringsbehov = Definisjon.KVALITETSSIKRING
        ) {
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Veileder", nå.minusHours(9))
                endring(
                    AvklaringsbehovStatus.SENDT_TILBAKE_FRA_KVALITETSSIKRER,
                    "Kvalitetssikrer",
                    nå.minusHours(8),
                    årsakTilRetur = listOf(
                        ÅrsakTilRetur(ÅrsakTilReturKode.MANGELFULL_BEGRUNNELSE)
                    ),
                    begrunnelse = "Fordi det er en feil"
                )
                endring(AvklaringsbehovStatus.AVSLUTTET, "Veileder", nå.minusHours(7))
            }
            avklaringsbehov(Definisjon.KVALITETSSIKRING, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(9))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Kvalitetssikrer", nå.minusHours(8))
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(8))
            }
        }
        sendBehandlingFlytStoppetHendelse(returTilKvalitetssikrer)

        val returTilToTrinn = hentOppgaverForBehandling(behandlingsref).first { it.status == Status.OPPRETTET }
        assertThat(returTilToTrinn.returInformasjon?.status).isEqualTo(ReturStatus.RETUR_FRA_VEILEDER)
        assertThat(returTilToTrinn.returInformasjon?.endretAv).isEqualTo("Veileder")
        assertThat(returTilToTrinn.avklaringsbehovKode).isEqualTo(Definisjon.KVALITETSSIKRING.kode.name)
        assertThat(returTilToTrinn.forrigeKvalitetssikrerInfo?.forrigeKvalitetssikrerIdent).isEqualTo("Kvalitetssikrer")
    }

    @Test
    fun `Ved reservasjon fra behandlingsflyt skal bare riktig oppgave reserveres`() {
        val behandlingsref = BehandlingReferanse(UUID.randomUUID())
        val saksnummer = Saksnummer("123")
        val nå = LocalDateTime.now()

        val hendelseTrekkSøknad = behandlingFlytHendelse(
            saksnummer = saksnummer,
            referanse = behandlingsref,
            reserverTilPerAvklaringsbehov = mapOf(Definisjon.VURDER_TREKK_AV_SØKNAD.kode.name to "Veileder1"),
            aktivtAvklaringsbehov = Definisjon.VURDER_TREKK_AV_SØKNAD
        ) {
            avklaringsbehov(Definisjon.VURDER_TREKK_AV_SØKNAD, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Veileder1", nå.minusHours(9))
            }
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
            }
        }

        sendBehandlingFlytStoppetHendelse(hendelseTrekkSøknad)
        val trukketSøknadOppgave =
            hentOppgaverForBehandling(behandlingsref).first { it.status == Status.OPPRETTET }
        assertThat(trukketSøknadOppgave.status).isEqualTo(Status.OPPRETTET)
        assertThat(trukketSøknadOppgave.reservertAv).isEqualTo("Veileder1")

        val hendelseSykdom = behandlingFlytHendelse(
            saksnummer = saksnummer,
            referanse = behandlingsref,
            reserverTilPerAvklaringsbehov = mapOf(Definisjon.VURDER_TREKK_AV_SØKNAD.kode.name to "Veileder1"),
            aktivtAvklaringsbehov = Definisjon.AVKLAR_BISTANDSBEHOV
        ) {
            avklaringsbehov(Definisjon.VURDER_TREKK_AV_SØKNAD, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Veileder1", nå.minusHours(9))
                endring(AvklaringsbehovStatus.AVSLUTTET, "Veileder1", nå.minusHours(8))
            }
            avklaringsbehov(Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.AVSLUTTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(10))
                endring(AvklaringsbehovStatus.AVSLUTTET, endretAv = "Veileder2", nå.minusHours(7))
            }
            avklaringsbehov(Definisjon.AVKLAR_BISTANDSBEHOV, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå.minusHours(7))
            }
        }
        sendBehandlingFlytStoppetHendelse(hendelseSykdom)
        val bistandOppgave = hentOppgaverForBehandling(behandlingsref).first { it.status == Status.OPPRETTET }
        assertThat(bistandOppgave.avklaringsbehovKode).isEqualTo(Definisjon.AVKLAR_BISTANDSBEHOV.kode.name)
        assertThat(bistandOppgave.reservertAv).isEqualTo("Veileder2")
    }

    @Test
    fun `lagrer identer som ikke kan beslutte fra hendelsen, og null overskriver ikke tidligere verdi`() {
        val behandlingsref = BehandlingReferanse(UUID.randomUUID())
        val nå = LocalDateTime.now()
        fun hendelse(identer: List<String>?) = behandlingFlytHendelse(
            saksnummer = Saksnummer("123"),
            referanse = behandlingsref,
            hendelsesTidspunkt = nå,
            aktivtAvklaringsbehov = Definisjon.AVKLAR_SYKDOM,
            saksbehandlereSomIkkeKanBeslutte = identer,
        ) {
            avklaringsbehov(definisjon = Definisjon.AVKLAR_SYKDOM, AvklaringsbehovStatus.OPPRETTET) {
                endring(AvklaringsbehovStatus.OPPRETTET, "Kelvin", nå)
            }
        }

        sendBehandlingFlytStoppetHendelse(hendelse(listOf("Z123456", "Z654321")))
        assertThat(hentIkkeBesluttere(behandlingsref)).containsExactlyInAnyOrder("Z123456", "Z654321")

        sendBehandlingFlytStoppetHendelse(hendelse(null))
        assertThat(hentIkkeBesluttere(behandlingsref)).containsExactlyInAnyOrder("Z123456", "Z654321")

        sendBehandlingFlytStoppetHendelse(hendelse(emptyList()))
        assertThat(hentIkkeBesluttere(behandlingsref)).isEmpty()
    }

    private fun hentIkkeBesluttere(behandlingsref: BehandlingReferanse): List<String>? =
        dataSource.transaction(readOnly = true) { connection ->
            IkkeBeslutterRepository(connection).hentForBehandlinger(listOf(behandlingsref.referanse))[behandlingsref.referanse]
        }

    private fun sendBehandlingFlytStoppetHendelse(
        hendelse: BehandlingFlytStoppetHendelse
    ) {
        sendOppgaveOppdatering(hendelse.tilOppgaveOppdatering())
    }

    private fun sendOppgaveOppdatering(
        oppgaveOppdatering: OppgaveOppdatering
    ) {
        val unleash = UnleashService(FakeUnleash().apply {
            enableAll()
        })
        dataSource.transaction { connection ->
            bufretStatistikk(connection) { flytJobbRepository ->
                OppdaterOppgaveService(
                    unleash,
                    veilarbarboppfolgingGateway,
                    sykefravarsoppfolgingGateway,
                    enhetService,
                    OppgaveRepository(connection),
                    flytJobbRepository,
                    TilbakekrevingRepository(connection),
                    MottattDokumentRepository(connection),
                    MarkeringService(
                        MarkeringRepository(connection)
                    ),
                    UføreVedtakRepository(connection),
                    GjenståendeSykedagerRepository(connection),
                    IkkeBeslutterRepository(connection),
                    NomApiGateway.withClientCredentialsRestClient(),
                    NySakEtterOpphørArenaRepository(connection),
                ).håndterNyOppgaveOppdatering(oppgaveOppdatering)
            }
        }
    }

    private fun sendDokumentFlytStoppetHendelse(hendelse: DokumentflytStoppetHendelse) {
        dataSource.transaction { connection ->
            val unleash = UnleashService(FakeUnleash().apply {
                enableAll()
            })
            bufretStatistikk(connection) { flytJobbRepository ->
                OppdaterOppgaveService(
                    unleash,
                    veilarbarboppfolgingGateway,
                    sykefravarsoppfolgingGateway,
                    enhetService,
                    OppgaveRepository(connection),
                    flytJobbRepository,
                    TilbakekrevingRepository(connection),
                    MottattDokumentRepository(connection),
                    MarkeringService(MarkeringRepository(connection)),
                    UføreVedtakRepository(connection),
                    GjenståendeSykedagerRepository(connection),
                    IkkeBeslutterRepository(connection),
                    NomApiGateway.withClientCredentialsRestClient(),
                    NySakEtterOpphørArenaRepository(connection),
                    ).håndterNyOppgaveOppdatering(hendelse.tilOppgaveOppdatering())
            }
        }
    }

    private fun hentOppgave(oppgaveId: OppgaveId): Oppgave {
        return dataSource.transaction { connection ->
            OppgaveRepository(connection).hentOppgave(oppgaveId.id)
        }
    }

    private fun hentGjeldendeMarkeringerForBehandling(behandlingsref: BehandlingReferanse): List<Markering> {
        return dataSource.transaction { connection ->
            MarkeringRepository(connection).hentGjeldendeMarkeringerForBehandling(behandlingsref.referanse)
        }
    }

    val veilarbarboppfolgingGateway = object : IVeilarbarboppfolgingGateway {
        override fun hentVeileder(personIdent: String) = null
    }

    val sykefravarsoppfolgingGateway = object : ISykefravarsoppfolgingGateway {
        override fun hentVeileder(personIdent: String) = null
    }

    private val FORTROLIG_ADRESSE_IDENT = "11111000000"
    private val EGEN_ANSATT_IDENT = "2222222222"
    private val ENHET_NAV_ASKER = "0220"
    val enhetService = object : IEnhetService {

        override fun hentEnheterForIdent(ident: String, currentToken: OidcToken): List<String> {
            TODO("Not yet implemented")
        }

        override fun erSkjermet(ident: String?): Boolean {
            return ident == EGEN_ANSATT_IDENT
        }

        override fun utledEnhetForOppgave(
            avklaringsbehovKode: AvklaringsbehovKode,
            ident: String?,
            relevanteIdenter: List<String>,
            saksnummer: String?,
            skalOverstyresTilLokalkontor: Boolean?,
            erFørstegangsbehandling: Boolean
        ): EnhetForOppgave {
            if ((relevanteIdenter + ident).contains(STRENGT_FORTROLIG_IDENT)) {
                return EnhetForOppgave(Enhet.NAV_VIKAFOSSEN.kode, null)
            } else if (skalOverstyresTilLokalkontor == true) {
                return EnhetForOppgave(ENHET_NAV_ASKER, null)
            }
            return EnhetForOppgave(ENHET_NAV_LØRENSKOG, null)
        }

        override fun skalHaFortroligAdresse(ident: String?, relevanteIdenter: List<String>): Boolean {
            return ident == FORTROLIG_ADRESSE_IDENT || relevanteIdenter.any { it == FORTROLIG_ADRESSE_IDENT }
        }
    }
}
