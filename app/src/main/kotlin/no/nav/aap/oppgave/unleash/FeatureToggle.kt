package no.nav.aap.oppgave.unleash

interface FeatureToggle {
    fun key(): String
}

enum class FeatureToggles(private val toggleKey: String) : FeatureToggle {
    VarsleOmOppgaverEldreEnn7Dager("VarsleOmOppgaverEldreEnn7Dager"),
    OppgavekoNySakEtterOpphor("OppgavekoNySakEtterOpphor"),
    FjerneAnsatteSomHarSluttetJobb("FjerneAnsatteSomHarSluttetJobb");

    override fun key(): String = toggleKey
}
