package no.nav.aap.oppgave.nysaketteropphor

import java.time.LocalDate

data class NySakEtterOpphørArena(
    val erKantIKant: Boolean,
    val maksdato: LocalDate,
    val kravdato: LocalDate,
)
