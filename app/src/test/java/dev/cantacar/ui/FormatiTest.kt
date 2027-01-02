package dev.cantacar.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.VisualTransformation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FormatiTest {

    private val oggi = LocalDate.of(2026, 12, 30)

    @Test
    fun giorniConLArticoloGiusto() {
        fun giorno(testo: String) = Formati.ilGiorno(LocalDate.parse(testo), oggi)
        assertEquals("il 20 gennaio", giorno("2027-01-20"))
        assertEquals("il 28 dicembre", giorno("2026-12-28"))
        assertEquals("il 31 maggio 2027", giorno("2027-05-31"))
        assertEquals("l'8 marzo 2027", giorno("2027-03-08"))
        assertEquals("l'11 agosto", giorno("2026-08-11"))
        assertEquals("il 1º gennaio", giorno("2027-01-01"))
        assertEquals("il 18 marzo 2025", giorno("2025-03-18"))
    }

    @Test
    fun mesiDelleStime() {
        fun mese(testo: String) = Formati.nelMese(LocalDate.parse(testo), oggi)
        assertEquals("a marzo", mese("2027-03-02"))
        assertEquals("ad aprile", mese("2027-04-30"))
        assertEquals("ad agosto 2028", mese("2028-08-01"))
        assertEquals("a dicembre 2027", mese("2027-12-15"))
        assertEquals("questo mese", mese("2026-12-31"))
    }

    @Test
    fun kmConIPunti() {
        assertEquals("0\u00A0km", Formati.km(0))
        assertEquals("71.400\u00A0km", Formati.km(71_400))
        assertEquals("1.234.567\u00A0km", Formati.km(1_234_567))
    }

    private fun VisualTransformation.testo(s: String) = filter(AnnotatedString(s)).text.text

    @Test
    fun separatoriMentreSiScrive() {
        assertEquals(listOf("", "1", "14", "14/0", "14/05", "14/05/2", "14/05/2019"), listOf("", "1", "14", "140", "1405", "14052", "14052019").map { BarreData.testo(it) })
        assertEquals(listOf("", "714", "7.140", "71.400", "714.000", "7.140.000"), listOf("", "714", "7140", "71400", "714000", "7140000").map { PuntiMigliaia.testo(it) })
    }

    @Test
    fun ilCursoreRestaSempreDentroIlTesto() {
        for (separatori in listOf(BarreData, PuntiMigliaia)) for (n in 0..8) {
            val risultato = separatori.filter(AnnotatedString("1".repeat(n)))
            val lungo = risultato.text.length
            val mappa = risultato.offsetMapping
            assertEquals(lungo, mappa.originalToTransformed(n))
            var prima = 0
            for (i in 0..n) {
                val t = mappa.originalToTransformed(i)
                assertTrue(t in 0..lungo)
                assertEquals(i, mappa.transformedToOriginal(t))
            }
            for (t in 0..lungo) {
                val i = mappa.transformedToOriginal(t)
                assertTrue(i in prima..n)
                prima = i
            }
        }
    }
}
