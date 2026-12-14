package no.nav.aap.oppgave.enhet

import no.nav.aap.behandlingsflyt.kontrakt.avklaringsbehov.Definisjon
import no.nav.aap.komponenter.httpklient.httpclient.tokenprovider.OidcToken
import no.nav.aap.oppgave.AVKLARINGSBEHOV_FOR_BESLUTTER
import no.nav.aap.oppgave.AVKLARINGSBEHOV_FOR_SAKSBEHANDLER
import no.nav.aap.oppgave.AVKLARINGSBEHOV_FOR_SAKSBEHANDLER_POSTMOTTAK
import no.nav.aap.oppgave.AvklaringsbehovKode
import no.nav.aap.oppgave.enhet.oppfølgingsenhet.OppfølgingsenhetService
import no.nav.aap.oppgave.klienter.msgraph.IMsGraphGateway
import no.nav.aap.oppgave.klienter.nom.skjerming.NomSkjermingGateway
import no.nav.aap.oppgave.klienter.nom.skjerming.SkjermingGateway
import no.nav.aap.oppgave.klienter.norg.Diskresjonskode
import no.nav.aap.oppgave.klienter.norg.INorgGateway
import no.nav.aap.oppgave.klienter.norg.UDEFINERT_ENHET
import no.nav.aap.oppgave.klienter.pdl.Adressebeskyttelseskode
import no.nav.aap.oppgave.klienter.pdl.GeografiskTilknytning
import no.nav.aap.oppgave.klienter.pdl.GeografiskTilknytningType
import no.nav.aap.oppgave.klienter.pdl.IPdlGateway
import no.nav.aap.oppgave.tilbakekreving.TilbakeKrevingAvklaringsbehovKoder
import no.nav.aap.oppgave.unntaksvurdering.Vurdering1112AvklaringsbehovKoder
import org.slf4j.LoggerFactory

data class EnhetForOppgave(
    val enhet: String,
    val oppfølgingsenhet: String?,
) {
    // Hvis oppfølgingsenhet finnes, skal den alltid overstyre enhet
    fun gjeldendeEnhet() = this.oppfølgingsenhet ?: this.enhet
}

data class TilknytningOgSkjerming(
    val geografiskTilknytning: GeografiskTilknytning?,
    val diskresjonskode: Diskresjonskode,
    val erNavAnsatt: Boolean
)

enum class FylkesenheterSomSkalBehandleKlager(val enhetsnummer: String) {
    NAV_VEST_VIKEN("0600"),
    NAV_NORDLAND("1800"),
    NAV_TRØNDELAG("5700")
}

interface IEnhetService {
    fun hentEnheterForIdent(ident: String, currentToken: OidcToken): List<String>
    fun utledEnhetForOppgave(
        avklaringsbehovKode: AvklaringsbehovKode,
        ident: String?,
        relevanteIdenter: List<String>,
        saksnummer: String? = null,
        skalOverstyresTilLokalkontor: Boolean? = false,
        erFørstegangsbehandling: Boolean
    ): EnhetForOppgave

    fun skalHaFortroligAdresse(ident: String?, relevanteIdenter: List<String>): Boolean
    fun erSkjermet(ident: String?): Boolean
}


/**
 * Husk å vedlikeholde tekstlig beskrivelse i sysdoc
 * https://aap-sysdoc.ansatt.nav.no/funksjonalitet/Oppgave/
 */
class EnhetService(
    private val msGraphClient: IMsGraphGateway,
    private val pdlGraphqlKlient: IPdlGateway,
    private val nomSkjermingGateway: SkjermingGateway = NomSkjermingGateway(),
    private val oppfølgingsenhetService: OppfølgingsenhetService,
    private val norgKlient: INorgGateway
) : IEnhetService {
    private val log = LoggerFactory.getLogger(this::class.java)

    override fun hentEnheterForIdent(ident: String, currentToken: OidcToken): List<String> {
        return msGraphClient.hentEnhetsgrupper(ident, currentToken).groups
            .map { it.name.removePrefix(ENHET_GROUP_PREFIX) }
    }

    override fun utledEnhetForOppgave(
        avklaringsbehovKode: AvklaringsbehovKode,
        ident: String?,
        relevanteIdenter: List<String>,
        saksnummer: String?,
        skalOverstyresTilLokalkontor: Boolean?,
        erFørstegangsbehandling: Boolean
    ): EnhetForOppgave {
        if (skalOverstyresTilLokalkontor == true) {
            log.info("Oppgave overstyres til Nav-kontor for avklaringsbehov ${avklaringsbehovKode.kode}. Saksnummer: $saksnummer")
            return finnEnhetstilknytningForPerson(ident, relevanteIdenter, saksnummer, erFørstegangsbehandling)
        }
        return if (avklaringsbehovKode in
            AVKLARINGSBEHOV_FOR_SAKSBEHANDLER
            + AVKLARINGSBEHOV_FOR_BESLUTTER
            + AVKLARINGSBEHOV_FOR_SAKSBEHANDLER_POSTMOTTAK
            + TilbakeKrevingAvklaringsbehovKoder.SAKSBEHANDLE_TILBAKEKREVING.tilAvklaringsbehovKode()
            + TilbakeKrevingAvklaringsbehovKoder.BESLUTTER_VEDTAK_TILBAKEKREVING.tilAvklaringsbehovKode()
            + Vurdering1112AvklaringsbehovKoder.BESLUTT_11_12.tilAvklaringsbehovKode()
        ) {
            requireNotNull(ident) { "Kan ikke utlede oppgavens enhet uten ident. Saksnummer $saksnummer" }
            finnNayEnhet(ident, relevanteIdenter)
        } else {
            when (avklaringsbehovKode.kode) {
                Definisjon.KVALITETSSIKRING.kode.name -> {
                    finnFylkesEnhet(ident, relevanteIdenter, saksnummer, erFørstegangsbehandling)
                }
                Definisjon.VURDER_KLAGE_KONTOR.kode.name -> {
                    finnEnhetForKlageoppgave(ident, relevanteIdenter, saksnummer)
                }
                else -> {
                    finnEnhetstilknytningForPerson(ident, relevanteIdenter, saksnummer, erFørstegangsbehandling)
                }
            }
        }
    }

    fun hentEnheterMedNavn(): Map<String, String> {
        return norgKlient.hentEnheter().entries.associate { (kode, norgNavn) ->
            kode to (Enhet.entries.find { it.kode == kode }?.visningsnavn ?: norgNavn)
        }
    }

    private fun finnEnhetForKlageoppgave(
        ident: String?,
        relevanteIdenter: List<String>,
        saksnummer: String?
    ): EnhetForOppgave {
        // Ruter klageoppgave til fylkeskontor for de fylkene som har bedt om det
        val fylkesenhetForOppgave =
            finnFylkesEnhet(ident, relevanteIdenter, saksnummer, erFørstegangsbehandling = false)
        if (fylkesenhetForOppgave.gjeldendeEnhet() in FylkesenheterSomSkalBehandleKlager.entries.map { it.enhetsnummer }) {
            log.info("Ruter klageoppgave til fylkesenhet. Saksnummer: $saksnummer")
            return fylkesenhetForOppgave
        }
        val lokalEnhet =
            finnEnhetstilknytningForPerson(ident, relevanteIdenter, saksnummer, erFørstegangsbehandling = false)
        if (lokalEnhet.gjeldendeEnhet() in ENHETER_REGION_SUNNFJORD.map { it.kode }) {
            log.info("Enhet for klageoppgave for lokalkontor utledet til ${lokalEnhet.gjeldendeEnhet()}, ruter oppgaven til Nav Sunnfjord (1476)")
            return EnhetForOppgave(
                enhet = Enhet.NAV_REGION_SUNNFJORD.kode,
                oppfølgingsenhet = null
            )
        }
        return finnEnhetstilknytningForPerson(ident, relevanteIdenter, saksnummer, erFørstegangsbehandling = false)
    }

    override fun skalHaFortroligAdresse(ident: String?, relevanteIdenter: List<String>): Boolean {
        val søkersGradering = finnTilknytningOgSkjerming(ident).diskresjonskode
        return finnStrengesteGradering(søkersGradering, relevanteIdenter) == Diskresjonskode.SPFO
    }

    fun kanSaksbehandleFortroligAdresse(
        ident: String,
        currentToken: OidcToken
    ): Boolean {
        return msGraphClient.hentFortroligAdresseGruppe(ident, currentToken).groups
            .any { it.name == FORTROLIG_ADRESSE_GROUP }
    }

    override fun erSkjermet(ident: String?): Boolean {
        return nomSkjermingGateway.erSkjermet(requireNotNull(ident) {
            "Kan ikke utlede skjerming for ident som er null."
        })
    }

    private fun finnFylkesEnhet(
        ident: String?,
        relevanteIdenter: List<String>,
        saksnummer: String?,
        erFørstegangsbehandling: Boolean
    ): EnhetForOppgave {
        val enhet = finnEnhetstilknytningForPerson(ident, relevanteIdenter, saksnummer, erFørstegangsbehandling)
        // Vikafossen + egen ansatt-enheter kvalitetssikrer egne saker
        if (enhet.enhet == Enhet.NAV_VIKAFOSSEN.kode || erSkjermet(ident)) {
            return enhet
        }

        // Hvis enheten eller oppfølgingsenheten er NAV-Utland, så skal også kvalitetssikrer være NAV-Utland
        // Dette er et unntak fra hovedregel om at vi skal bruke overordnet enhet fra NORG
        // og må derfor spesialhåndteres
        if (enhet.oppfølgingsenhet == Enhet.NAV_UTLAND.kode) {
            if (enhet.enhet == UDEFINERT_ENHET) {
                log.warn("Norg fant ingen enhet. Bruker Nav Utland fra oppfølgingsenheten til kvalitetssikring. Saksnummer: $saksnummer")
                return EnhetForOppgave(
                    enhet = Enhet.NAV_UTLAND.kode,
                    oppfølgingsenhet = Enhet.NAV_UTLAND.kode
                )
            }
            return EnhetForOppgave(
                enhet = getOverordnetEnhet(enhet.enhet),
                oppfølgingsenhet = Enhet.NAV_UTLAND.kode
            )
        } else if (enhet.enhet == Enhet.NAV_UTLAND.kode) {
            return EnhetForOppgave(
                enhet = Enhet.NAV_UTLAND.kode,
                oppfølgingsenhet = enhet.oppfølgingsenhet?.let { getOverordnetEnhet(it) }
            )
        }

        return EnhetForOppgave(
            enhet = getOverordnetEnhet(enhet.enhet),
            oppfølgingsenhet = enhet.oppfølgingsenhet?.let { getOverordnetEnhet(it) }
        )
    }

    private fun getOverordnetEnhet(enhetsnummer: String): String {
        val enheter = norgKlient.hentOverordnetFylkesenheter(enhetsnummer)
        val enheterMedSammeFørste2Siffer = enheter.filter { it.take(2) == enhetsnummer.take(2) }

        if (enheterMedSammeFørste2Siffer.isNotEmpty()) {
            return enheterMedSammeFørste2Siffer.first()
        }
        return enheter.first()
    }

    fun finnNayEnhet(ident: String, relevanteIdenter: List<String>): EnhetForOppgave {
        val tilknytningOgSkjerming = finnTilknytningOgSkjerming(ident)
        val strengesteGradering = finnStrengesteGradering(tilknytningOgSkjerming.diskresjonskode, relevanteIdenter)

        val erStrengtFortrolig = strengesteGradering == Diskresjonskode.SPSF
        val geografiskTilknytning = tilknytningOgSkjerming.geografiskTilknytning
        val erEgenAnsatt = tilknytningOgSkjerming.erNavAnsatt

        val enhet = if (erStrengtFortrolig) {
            Enhet.NAV_VIKAFOSSEN.kode
        } else if (erEgenAnsatt) {
            Enhet.NAY_EGNE_ANSATTE.kode
        } else if (skalTilNayUtland(ident, geografiskTilknytning?.gtType)) {
            Enhet.NAY_UTLAND.kode
        } else {
            Enhet.NAY.kode
        }

        return EnhetForOppgave(
            enhet,
            oppfølgingsenhet = null
        )
    }

    private fun finnEnhetstilknytningForPerson(
        ident: String?,
        relevanteIdenter: List<String>,
        saksnummer: String?,
        erFørstegangsbehandling: Boolean
    ): EnhetForOppgave {
        val tilknytningOgSkjerming = finnTilknytningOgSkjerming(ident)
        val strengesteGradering = finnStrengesteGradering(tilknytningOgSkjerming.diskresjonskode, relevanteIdenter)

        // Hvis personen er utenlandsk, så vil NORG returnere feil kontor (Den returnerer NAY-kontoret).
        // Vi må derfor hardkode inn dette som et unntak.
        val enhetFraNorg =
            if (strengesteGradering == Diskresjonskode.SPSF) {
                Enhet.NAV_VIKAFOSSEN.kode
            } else if (skalTilNavUtland(
                    tilknytningOgSkjerming.geografiskTilknytning,
                    tilknytningOgSkjerming.erNavAnsatt
                )
            ) {
                Enhet.NAV_UTLAND.kode
            } else {
                norgKlient.finnEnhet(
                    tilknytningOgSkjerming.geografiskTilknytning?.let { mapGeografiskTilknytningTilKode(it) },
                    tilknytningOgSkjerming.erNavAnsatt,
                    strengesteGradering,
                )
            }
        val enhetFraArena =
            if (strengesteGradering != Diskresjonskode.SPSF && !tilknytningOgSkjerming.erNavAnsatt) {
                finnOppfølgingsenhet(ident).takeIf { it != Enhet.NASJONAL_OPPFØLGINGSENHET.kode }
            } else {
                null
            }

        val enhetForKø = enhetFraArena ?: enhetFraNorg
        if (enhetForKø in ENHETER_REGION_SUNNFJORD.map { it.kode } && erFørstegangsbehandling) {
            log.info("Enhet for førstegangsbehandling ble utledet til $enhetForKø, overstyrer enhet til regionskontoret Nav Sunnfjord (1476).")
            return EnhetForOppgave(
                enhet = Enhet.NAV_REGION_SUNNFJORD.kode,
                oppfølgingsenhet = null
            )
        }

        log.info("Lokalkontor for sak $saksnummer utledet til ${enhetFraArena ?: enhetFraNorg}. Arena-enhet: $enhetFraArena, Norg-enhet: $enhetFraNorg")
        return EnhetForOppgave(enhetFraNorg, enhetFraArena)
    }

    private fun finnOppfølgingsenhet(ident: String?): String? {
        val enhetFraArena = if (ident != null) {
            oppfølgingsenhetService.hentOppfølgingsenhet(ident)
        } else {
            null
        }
        return enhetFraArena
    }

    private fun mapGeografiskTilknytningTilKode(geoTilknytning: GeografiskTilknytning) =
        when (geoTilknytning.gtType) {
            GeografiskTilknytningType.KOMMUNE ->
                geoTilknytning.gtKommune

            GeografiskTilknytningType.BYDEL ->
                geoTilknytning.gtBydel

            GeografiskTilknytningType.UTLAND ->
                geoTilknytning.gtLand

            GeografiskTilknytningType.UDEFINERT ->
                geoTilknytning.gtType.name
        }

    private fun finnTilknytningOgSkjerming(ident: String?): TilknytningOgSkjerming {
        if (ident != null) {
            val pdlData = pdlGraphqlKlient.hentAdressebeskyttelseOgGeolokasjon(ident)
            val geografiskTilknytning = pdlData.hentGeografiskTilknytning

            val diskresjonskode = mapDiskresjonskode(pdlData.hentPerson?.adressebeskyttelse?.map { it.gradering })
            val erSkjermet = nomSkjermingGateway.erSkjermet(ident)
            return TilknytningOgSkjerming(
                geografiskTilknytning,
                diskresjonskode,
                erSkjermet
            )
        } else {
            return TilknytningOgSkjerming(
                GeografiskTilknytning(GeografiskTilknytningType.UDEFINERT),
                Diskresjonskode.ANY,
                false
            )
        }
    }

    private fun mapDiskresjonskode(adressebeskyttelsekoder: List<Adressebeskyttelseskode>?) =
        adressebeskyttelsekoder?.firstOrNull().let {
            when (it) {
                Adressebeskyttelseskode.FORTROLIG ->
                    Diskresjonskode.SPFO

                Adressebeskyttelseskode.STRENGT_FORTROLIG, Adressebeskyttelseskode.STRENGT_FORTROLIG_UTLAND ->
                    Diskresjonskode.SPSF

                else -> Diskresjonskode.ANY
            }
        }

    private fun finnStrengesteGradering(
        søkersGradering: Diskresjonskode,
        relevanteIdenter: List<String> = emptyList()
    ): Diskresjonskode {
        val graderingerForRelevanteIdenter = if (relevanteIdenter.isEmpty()) {
            emptyList()
        } else {
            pdlGraphqlKlient.hentAdressebeskyttelseForIdenter(relevanteIdenter).hentPersonBolk?.flatMap {
                it.person?.adressebeskyttelse.orEmpty()
            }.orEmpty().map { it.gradering.tilDiskresjonskode() }
        }
        val alleGraderinger = graderingerForRelevanteIdenter.plus(søkersGradering)
        return alleGraderinger.max()
    }

    private fun skalTilNayUtland(ident: String, geografiskTilknytningType: GeografiskTilknytningType?): Boolean {
        val utlandTilknytning = geografiskTilknytningType == GeografiskTilknytningType.UTLAND
        // Hvis bruker har norsk adresse, men saken allikevel bør håndteres av utlands-enhetene,
        // settes oppfølgingsenhet til NUFO. Da skal saken videre til NAY Utland
        val utlandOppfølgingsenhet = finnOppfølgingsenhet(ident) == Enhet.NAV_UTLAND.kode
        return utlandTilknytning || utlandOppfølgingsenhet
    }

    private fun skalTilNavUtland(geoTilknytning: GeografiskTilknytning?, erSkjermet: Boolean) =
    // Skal ikke kunne gå til Nav Utland dersom egen ansatt
        // Hvis PDL returnerer ukjent kommune (9999), eller geotilknytning ikke finnes, eller geotilknytning er utland -> Nav Utland
        !erSkjermet && (geoTilknytning == null || geoTilknytning.gtType == GeografiskTilknytningType.UTLAND || mapGeografiskTilknytningTilKode(
            geoTilknytning
        ) == "9999")

    companion object {
        private const val ENHET_GROUP_PREFIX = "0000-GA-ENHET_"
        private const val FORTROLIG_ADRESSE_GROUP = "0000-GA-Fortrolig_Adresse"
    }

}
