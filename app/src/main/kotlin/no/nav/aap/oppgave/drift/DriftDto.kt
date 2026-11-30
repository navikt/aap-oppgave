package no.nav.aap.oppgave.drift

import com.papsign.ktor.openapigen.annotations.parameters.QueryParam
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID
import no.nav.aap.oppgave.filter.FilterTypeDto
import no.nav.aap.oppgave.filter.Filtermodus
import no.nav.aap.oppgave.verdityper.Behandlingstype
import no.nav.aap.oppgave.verdityper.MarkeringForBehandling
import no.nav.aap.oppgave.verdityper.Status

internal data class OppgaverIkkeEndretRequest(
    @param:QueryParam("Antall uker uten endring. Defaultverdi er 5.")
    val antallUker: Int? = DEFAULT_ANTALL_UKER,
    @param:QueryParam("Bare ureserverte oppgaver. Defaultverdi er true.")
    val kunUreserverte: Boolean? = DEFAULT_KUN_URESERVERTE,
) {
    companion object {
        const val DEFAULT_ANTALL_UKER = 5
        const val DEFAULT_KUN_URESERVERTE = true
    }
}

internal data class OppgaveIkkeEndretDto(
    val oppgaveId: Long,
    val behandlingRef: UUID,
    val saksnummer: String?,
    val avklaringsbehovKode: String,
    val enhetForKø: String,
    val opprettetTidspunkt: LocalDateTime,
    val endretTidspunkt: LocalDateTime?,
)


internal data class OppgaveDriftsinfoDTO(
    val oppgaveId: Long,
    val behandlingRef: UUID,
    val status: Status,
    val enhet: String,
    val oppfølgingsenhet: String?,
    val reservertAv: String?,
    val veilederArbeid: String?,
    val veilederSykdom: String?,
    val opprettetTidspunkt: LocalDateTime,
    val endretTidspunkt: LocalDateTime?,
    val avklaringsbehovKode: String,
    val historikk: List<OppgaveHistorikkDto>,
)

data class DriftFilterResponsDTO(
    val filtre: List<FilterDriftResponse>,
    val avklaringsbehovUtenFilter: List<AvklaringsbehovDto>,
)

data class FilterDriftResponse(
    val id: Long,
    val navn: String,
    val beskrivelse: String,
    val type: FilterTypeDto,
    val avklaringsbehov: Set<AvklaringsbehovDto>,
    val behandlingstyper: Set<Behandlingstype>,
    val inkluderteEnheter: List<String>,
    val ekskluderteEnheter: List<String>,
    val inkluderteMarkeringer: List<MarkeringForBehandling>,
    val ekskluderteMarkeringer: List<MarkeringForBehandling>,
    val behandlingOpprettetFom: LocalDate?,
    val behandlingOpprettetTom: LocalDate?,
    val kunKantIKant: Boolean,
    val kravdatoFom: LocalDate?,
    val kravdatoTom: LocalDate?,
    val opprettetAv: String,
    val opprettetTidspunkt: LocalDateTime,
    val endretAv: String?,
    val endretTidspunkt: LocalDateTime?,
)

data class FilterDriftRequest(
    val id: Long? = null,
    val navn: String,
    val beskrivelse: String,
    val type: FilterTypeDto = FilterTypeDto.GENERELL,
    val avklaringsbehovKoder: Set<String> = emptySet(),
    val behandlingstyper: Set<Behandlingstype> = emptySet(),
    val enheter: List<EnhetDriftRequest> = emptyList(),
    val markeringer: List<MarkeringDriftRequest> = emptyList(),
    val behandlingOpprettetFom: LocalDate? = null,
    val behandlingOpprettetTom: LocalDate? = null,
    val kunKantIKant: Boolean = false,
    val kravdatoFom: LocalDate? = null,
    val kravdatoTom: LocalDate? = null,
)

data class EnhetDriftRequest(
    val enhet: String,
    val filtermodus: Filtermodus,
)

data class MarkeringDriftRequest(
    val type: MarkeringForBehandling,
    val filtermodus: Filtermodus,
)

data class AvklaringsbehovDto(val kode: String, val navn: String)

data class SlettFilterRequest(
    val id: Long,
)

internal data class OppgaveHistorikkDto(
    val status: Status,
    val reservertAv: String?,
    val reservertTidspunkt: LocalDateTime?,
    val endretAv: String?,
    val endretTidspunkt: LocalDateTime?,
    val enhet: String,
    val oppfølgingsenhet: String?
)
