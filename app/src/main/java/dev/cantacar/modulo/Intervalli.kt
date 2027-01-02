package dev.cantacar.modulo

import dev.cantacar.calcolo.Lavoro
import dev.cantacar.calcolo.scadenze
import dev.cantacar.data.Fonte
import dev.cantacar.data.Garage
import dev.cantacar.data.OrigineIntervallo
import dev.cantacar.data.Voce
import java.time.LocalDate

/**
 * Gli intervalli da rivedere, uno per lavoro seguito: la voce è quella che conta nel calcolo (candele con il
 * GPL: la più corta). L'ordine è fisso, così una riga confermata non si sposta sotto il dito.
 */
fun Garage.intervalli(autoId: String, oggi: LocalDate): List<Voce> = scadenze(autoId, oggi)
    .map { it.voce }
    .filter { ModuloVoce.chiedeFonte(it.tipoLavoro) }
    .sortedWith(compareBy(nullsLast<Int>()) { voce: Voce -> Lavoro.di(voce.tipoLavoro)?.ordinal }.thenBy { it.tipoLavoro })

/** Ancora un valore generico, oppure nessun valore: nessuno ha detto che va bene per quest'auto. */
val Voce.daConfermare: Boolean get() = origine == OrigineIntervallo.GENERICO

/**
 * «Va bene»: il valore resta uguale ma diventa dell'utente, e nessun piano futuro lo sostituisce. Si conferma
 * solo ciò che si è visto: se intanto la sincronizzazione l'ha cambiato, non succede niente.
 */
fun Garage.confermaIntervallo(vista: Voce, adesso: Long): Garage {
    val voce = voci.firstOrNull { it.id == vista.id } ?: return this
    val uguale = voce.ogniKm == vista.ogniKm && voce.ogniMesi == vista.ogniMesi
    if (!voce.daConfermare || !uguale || (voce.ogniKm == null && voce.ogniMesi == null)) return this
    return con(voce.copy(origine = OrigineIntervallo.UTENTE, fonte = Fonte.IO, updatedAt = adesso))
}
