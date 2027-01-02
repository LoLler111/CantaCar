package dev.cantacar.ocr

/**
 * Come guardare un'immagine del quadro. Tesseract sbaglia a seconda della grandezza: cambiandola a ogni immagine i
 * contachilometri a rulli si leggono quasi il doppio delle volte. [blocco]: righe una sotto l'altra, non numeri sparsi.
 */
enum class Vista(val larghezza: Int, val blocco: Boolean) {
    MEDIA(450, false), PICCOLA(350, true), GRANDE(900, false);

    val prossima: Vista get() = entries[(ordinal + 1) % entries.size]
}

/**
 * I km possibili tra i numeri letti su un quadro strumenti. Un quadro ne ha molti: qui si tolgono solo quelli che
 * di sicuro non sono i km (decimali, scala della velocità, temperatura, ora), poi sceglie l'utente. Kotlin puro.
 *
 * [ultima] è l'ultima lettura dell'auto, [stima] i km che dovrebbe avere oggi.
 */
class Quadro(private val ultima: Int?, stima: Int? = null) {
    private val massimo = if (ultima == null) MASSIMO else maxOf(ultima, stima ?: 0) + OLTRE
    private val minimo = if (ultima != null && ultima < 1_000) ultima.coerceAtLeast(1) else 1_000
    private val volte = HashMap<Int, Int>()

    /** Le proposte, ognuna sempre al suo posto: un pulsante che si sposta farebbe toccare quello sbagliato. */
    var proposte: List<Int> = emptyList()
        private set

    /** Ci può stare: non meno dell'ultima lettura e non troppo di più. */
    fun credibile(km: Int): Boolean = km in (ultima ?: minimo)..massimo

    /** I numeri di un'immagine. Un numero si propone se torna: una lettura sbagliata di solito cambia ogni volta. */
    fun aggiungi(righe: List<String>, segmenti: List<Int>): List<Int> {
        // Su un display a segmenti Tesseract scambia le cifre: se il lettore apposta ha trovato i km vale solo lui.
        val letti = segmenti.filter { it >= minimo } + if (segmenti.any(::credibile)) emptyList() else righe.flatMap(::numeri)
        for (n in letti.toSet()) {
            val quante = (volte[n] ?: 0) + 1
            volte[n] = quante
            if (n in proposte || quante < servono(n)) continue
            if (proposte.size < POSTI) {
                proposte += n
            } else if (credibile(n)) {
                val posto = proposte.indexOfLast { !credibile(it) }
                if (posto >= 0) proposte = proposte.toMutableList().also { it[posto] = n }
            }
        }
        return proposte
    }

    /** Un numero strano non si nasconde, perché può essere sbagliata l'ultima lettura, ma deve insistere. */
    private fun servono(km: Int): Int = when {
        credibile(km) -> VOLTE
        proposte.none(::credibile) -> VOLTE_STRANO
        else -> VOLTE_STRANO * 2
    }

    private fun numeri(riga: String): List<Int> {
        val parole = riga.trim().split(SPAZI)
        // "42 322": lo spazio delle migliaia, solo se così torna e se sono soli. "80 100 120" è la scala della velocità.
        val uniti = if (parole.size == 2 && parole[0].length <= 3 && parole[1].length == 3) parole.joinToString("").toIntOrNull() else null
        return if (uniti != null && credibile(uniti)) listOf(uniti) else parole.mapNotNull(::km)
    }

    private fun km(testo: String): Int? {
        val pulito = testo.trim('.', ',')
        if (!INTERO.matches(pulito) && !MIGLIAIA.matches(pulito)) return null
        val cifre = pulito.filter { it.isDigit() }
        val intero = cifre.toIntOrNull()
        if (intero != null && cifre.length <= 7 && credibile(intero)) return intero
        // Sui rulli il bordo del riquadro sembra una cifra in più, davanti: vale solo se così torna.
        cifre.takeLast(6).toInt().takeIf { cifre.length in 7..8 && credibile(it) }?.let { return it }
        return intero?.takeIf { it in minimo..MASSIMO }
    }

    companion object {
        const val POSTI = 4
        private const val VOLTE = 2
        private const val VOLTE_STRANO = 5
        private const val MASSIMO = 999_999
        private const val OLTRE = 50_000
        private val SPAZI = Regex("\\s+")
        private val INTERO = Regex("\\d{1,8}")
        private val MIGLIAIA = Regex("\\d{1,3}([.,]\\d{3}){1,2}")
    }
}
