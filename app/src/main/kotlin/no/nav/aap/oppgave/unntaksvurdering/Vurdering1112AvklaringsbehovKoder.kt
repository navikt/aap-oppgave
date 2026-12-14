package no.nav.aap.oppgave.unntaksvurdering

import no.nav.aap.oppgave.AvklaringsbehovKode

enum class Vurdering1112AvklaringsbehovKoder(val kode: String) {
    VURDER_11_12("9101"),
    BESLUTT_11_12("9102");

    fun tilAvklaringsbehovKode(): AvklaringsbehovKode {
        return AvklaringsbehovKode(kode)
    }

    companion object {
        fun fraKode(kode: String): Vurdering1112AvklaringsbehovKoder {
            return entries.first { it.kode == kode }
        }
    }
}
