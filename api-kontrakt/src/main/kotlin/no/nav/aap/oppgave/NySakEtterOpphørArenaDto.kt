package no.nav.aap.oppgave

import java.time.LocalDate

data class NySakEtterOpphørArenaDto(
    val erKantIKant: Boolean,
    val maksdato: LocalDate,
    val kravFradato: LocalDate?,
)
