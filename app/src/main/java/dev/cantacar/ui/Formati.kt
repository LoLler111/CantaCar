package dev.cantacar.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/**
 * Numeri e date all'italiana, qualunque sia la lingua del telefono. Kotlin puro: qui c'è solo la
 * grammatica (l'8, 1º, ad aprile), le frasi stanno in `strings.xml`.
 */
object Formati {
    /** "71.400 km", con uno spazio che non va a capo. */
    fun km(km: Int): String = String.format(Locale.ITALIAN, "%,d\u00A0km", km)

    /** "1.250,90 €" */
    fun euro(centesimi: Long): String = String.format(Locale.ITALIAN, "%,d,%02d\u00A0€", centesimi / 100, centesimi % 100)

    /** "20/01/2026" */
    fun breve(data: LocalDate): String =
        String.format(Locale.ROOT, "%02d/%02d/%04d", data.dayOfMonth, data.monthValue, data.year)

    /** "il 20 gennaio", "l'8 marzo 2028". L'anno si omette quando è ovvio. */
    fun ilGiorno(data: LocalDate, oggi: LocalDate): String {
        val giorno = if (data.dayOfMonth == 1) "1º" else data.dayOfMonth.toString()
        val articolo = if (data.dayOfMonth == 8 || data.dayOfMonth == 11) "l'" else "il "
        val ovvio = data.year == oggi.year || abs(ChronoUnit.DAYS.between(oggi, data)) < 60
        return articolo + giorno + " " + mese(data) + if (ovvio) "" else " ${data.year}"
    }

    /** Per le stime: "questo mese", "a marzo", "ad aprile 2028". */
    fun nelMese(data: LocalDate, oggi: LocalDate): String {
        if (data.year == oggi.year && data.month == oggi.month) return "questo mese"
        val nome = mese(data)
        val anno = if (data < oggi.plusMonths(11)) "" else " ${data.year}"
        return (if (nome.startsWith("a")) "ad " else "a ") + nome + anno
    }

    private fun mese(data: LocalDate) = data.month.getDisplayName(TextStyle.FULL, Locale.ITALIAN)
}

/** Mostra le barre della data mentre il campo contiene solo cifre: 14052019 → 14/05/2019. */
object BarreData : Separatori('/', { listOf(2, 4) })

/** Mostra i punti delle migliaia: 71400 → 71.400. */
object PuntiMigliaia : Separatori('.', { n -> (n - 1 downTo 1).filter { (n - it) % 3 == 0 }.reversed() })

/** Aggiunge [separatore] solo a video, prima delle posizioni date da [dove] per un testo lungo n. */
abstract class Separatori(private val separatore: Char, private val dove: (Int) -> List<Int>) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val lunghezza = text.length
        val posizioni = dove(lunghezza).filter { it < lunghezza }
        val risultato = buildString {
            text.text.forEachIndexed { i, c ->
                if (i in posizioni) append(separatore)
                append(c)
            }
        }
        return TransformedText(
            AnnotatedString(risultato),
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int) = offset + posizioni.count { it < offset }
                override fun transformedToOriginal(offset: Int): Int =
                    offset - posizioni.withIndex().count { (i, p) -> p + i < offset }
            },
        )
    }
}
