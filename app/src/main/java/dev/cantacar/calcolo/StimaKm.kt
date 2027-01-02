package dev.cantacar.calcolo

import dev.cantacar.data.Garage
import dev.cantacar.data.Lettura
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil

/** Km di oggi e date future, a partire dall'ultima lettura vera. Sono sempre stime: "circa". */
class StimaKm(
    val ultima: Lettura,
    /** `null` se non si sa: allora non si stima niente. */
    val kmAlGiorno: Double?,
) {
    fun kmAl(giorno: LocalDate): Int {
        val giorni = ChronoUnit.DAYS.between(ultima.data, giorno).coerceAtLeast(0)
        return (ultima.km + giorni * (kmAlGiorno ?: 0.0)).toInt()
    }

    /** I km di [giorno] da mostrare con "circa", arrotondati. `null` se non dicono più dell'ultima lettura. */
    fun circa(giorno: LocalDate): Int? = (kmAl(giorno) / 50 * 50).takeIf { it > ultima.km }

    /** Quando si arriva a [km], anche nel passato. `null` senza una media o oltre un secolo. */
    fun dataPer(km: Int): LocalDate? {
        val giorni = ceil((km - ultima.km) / (kmAlGiorno ?: return null))
        return if (giorni in -MAX_GIORNI..MAX_GIORNI) ultima.data.plusDays(giorni.toLong()) else null
    }

    companion object {
        private const val MAX_GIORNI = 36_500.0
        private const val GIORNI_MINIMI = 30L

        /** `null` senza nemmeno una lettura. */
        fun di(garage: Garage, autoId: String): StimaKm? {
            val letture = garage.lettureDi(autoId)
            val ultima = letture.lastOrNull() ?: return null
            val dichiarata = garage.auto.firstOrNull { it.id == autoId }?.kmAnnui?.let { it / 365.0 }
            val inizio = ultima.data.minusMonths(12)
            val (recenti, vecchie) = letture
                .filter { ChronoUnit.DAYS.between(it.data, ultima.data) >= GIORNI_MINIMI }
                .partition { it.data >= inizio }
            // Una lettura più vecchia di un anno si usa solo se non c'è altro.
            val media = media(recenti.firstOrNull(), ultima) ?: dichiarata ?: media(vecchie.lastOrNull(), ultima)
            return StimaKm(ultima, media?.takeIf { it > 0 })
        }

        private fun media(prima: Lettura?, ultima: Lettura): Double? {
            // Km calati: quadro sostituito o errore, la media non vuol dire niente.
            if (prima == null || prima.km > ultima.km) return null
            return (ultima.km - prima.km).toDouble() / ChronoUnit.DAYS.between(prima.data, ultima.data)
        }
    }
}
