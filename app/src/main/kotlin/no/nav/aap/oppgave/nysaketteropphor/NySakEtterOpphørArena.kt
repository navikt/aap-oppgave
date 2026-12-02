package no.nav.aap.oppgave.nysaketteropphor

import no.nav.aap.oppgave.NySakEtterOpphørArenaDto
import java.time.LocalDate

data class NySakEtterOpphørArena(
    val erKantIKant: Boolean,
    val maksdato: LocalDate,
    val kravFradato: LocalDate?,
) {
    fun tilDto(): NySakEtterOpphørArenaDto = NySakEtterOpphørArenaDto(
        erKantIKant = erKantIKant,
        maksdato = maksdato,
        kravFradato = kravFradato,
    )
}
