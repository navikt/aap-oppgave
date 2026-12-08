package no.nav.aap.oppgave.unleash

interface FeatureToggle {
    fun key(): String
}

enum class FeatureToggles(private val toggleKey: String) : FeatureToggle {
    VarsleOmOppgaverEldreEnn7Dager("VarsleOmOppgaverEldreEnn7Dager"),
    OppgavekoSykepenger("OppgavekoSykepenger"),
    OppgavekoNySakEtterOpphor("OppgavekoNySakEtterOpphor"),
    OppgavekoSykepenger("OppgavekoSykepenger"),
    FjerneAnsatteSomHarSluttetJobb("FjerneAnsatteSomHarSluttetJobb");

    override fun key(): String = toggleKey
}
