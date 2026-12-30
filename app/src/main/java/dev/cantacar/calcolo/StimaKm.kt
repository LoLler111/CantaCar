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
            return StimaKm(ultima, (media(letture, ultima) ?: dichiarata)?.takeIf { it > 0 })
        }

        /**
         * Media degli ultimi 12 mesi prima dell'ultima lettura. Se non bastano (meno di 30 giorni) si
         * parte dalla lettura precedente più vicina, che dice comunque più dei km annui dichiarati.
         */
        private fun media(letture: List<Lettura>, ultima: Lettura): Double? {
            val utili = letture.filter { ChronoUnit.DAYS.between(it.data, ultima.data) >= GIORNI_MINIMI }
            val inizio = ultima.data.minusMonths(12)
            val prima = utili.firstOrNull { it.data >= inizio } ?: utili.lastOrNull() ?: return null
            // Km calati: quadro sostituito o errore, la media non vuol dire niente.
            if (prima.km > ultima.km) return null
            return (ultima.km - prima.km).toDouble() / ChronoUnit.DAYS.between(prima.data, ultima.data)
        }
    }
}
