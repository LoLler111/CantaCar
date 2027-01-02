package dev.cantacar.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class QuadroTest {
    private fun Quadro.dopo(volte: Int, vararg righe: String, segmenti: List<Int> = emptyList()): List<Int> {
        repeat(volte) { aggiungi(righe.toList(), segmenti) }
        return proposte
    }

    @Test
    fun `restano i km e si tolgono scala, temperatura, ora e parziale`() {
        val q = Quadro(ultima = 42_000, stima = 42_300)
        assertEquals(listOf(42_322), q.dopo(5, "27,5", "80 120 140", "437", "10.45", "42.322", "0750", "382,6"))
        assertTrue(q.credibile(42_322))
    }

    @Test
    fun `punto, virgola e spazio delle migliaia`() {
        for (testo in listOf("42.322", "42,322", "42 322", "042322", "42322.")) assertEquals(testo, listOf(42_322), Quadro(42_000).dopo(2, testo))
        assertEquals(listOf(1_042_322), Quadro(1_040_000).dopo(2, "1.042.322"))
    }

    @Test
    fun `un numero visto una volta sola non si propone`() {
        val q = Quadro(42_000)
        assertTrue(q.aggiungi(listOf("42.322"), emptyList()).isEmpty())
        assertTrue(q.aggiungi(listOf("42.822"), emptyList()).isEmpty())
        assertEquals(listOf(42_322), q.aggiungi(listOf("42.322"), emptyList()))
    }

    @Test
    fun `due letture della stessa immagine valgono una volta`() {
        val q = Quadro(42_000)
        assertTrue(q.aggiungi(listOf("42.322"), listOf(42_322)).isEmpty())
        assertEquals(listOf(42_322), q.aggiungi(emptyList(), listOf(42_322)))
    }

    @Test
    fun `un numero strano si propone ma piu tardi`() {
        // L'ultima lettura può essere sbagliata: il numero vero non si nasconde.
        val q = Quadro(142_000)
        assertTrue(q.dopo(4, "42322").isEmpty())
        assertEquals(listOf(42_322), q.dopo(1, "42322"))
        assertFalse(q.credibile(42_322))
    }

    @Test
    fun `con i km gia proposti un numero strano aspetta di piu`() {
        val q = Quadro(42_000)
        assertEquals(listOf(42_322), q.dopo(6, "42322", "742322"))
        assertEquals(listOf(42_322, 742_322), q.dopo(4, "742322"))
    }

    @Test
    fun `se legge i segmenti Tesseract non conta`() {
        assertEquals(listOf(42_322), Quadro(42_000).dopo(3, "42822", segmenti = listOf(42_322)))
        // Il solo parziale non basta a zittirlo.
        assertEquals(listOf(42_322), Quadro(42_000).dopo(3, "42322", segmenti = listOf(881)))
    }

    @Test
    fun `i pulsanti non si spostano`() {
        val q = Quadro(42_000)
        assertEquals(listOf(5_001, 5_002, 5_003), q.dopo(5, "5001", "5002", "5003"))
        assertEquals(listOf(5_001, 5_002, 5_003, 42_322), q.dopo(2, "42322"))
        // Posti finiti: uno credibile prende quello di uno strano, uno strano aspetta.
        assertEquals(listOf(5_001, 5_002, 42_323, 42_322), q.dopo(4, "5004", "42323"))
    }

    @Test
    fun `sui rulli il bordo letto come cifra si toglie solo se torna`() {
        assertEquals(listOf(52_724), Quadro(50_000).dopo(2, "7052724"))
        assertEquals(listOf(100_513), Quadro(98_000).dopo(2, "71100513"))
        assertEquals(emptyList<Int>(), Quadro(1_000).dopo(6, "7052724"))
    }

    @Test
    fun `senza un'ultima lettura si propone tutto cio che puo essere`() {
        assertEquals(listOf(42_322), Quadro(null).dopo(4, "42322", "120", "27,5"))
    }

    @Test
    fun `auto nuova con pochi km`() {
        assertEquals(listOf(312), Quadro(45).dopo(2, "312"))
        assertEquals(listOf(1_050), Quadro(900).dopo(2, "1050"))
    }

    // --- Display a sette segmenti, disegnati.

    private val segmenti = mapOf(
        '0' to "abcdef", '1' to "bc", '2' to "abged", '3' to "abgcd", '4' to "fgbc", '5' to "afgcd", '6' to "afgedc", '7' to "abc", '8' to "abcdefg", '9' to "abcdfg",
    )

    /** [testo] alto 90 punti; una cifra può avere il punto dopo. Quelli spenti si intravedono, come su un display vero. */
    private fun display(testo: String, acceso: Int, fondo: Int, spento: Int, pende: Double = 0.1, storto: Double = 0.0): Grigia {
        val w = 640
        val h = 240
        val punti = ByteArray(w * h) { (fondo + it % w / 20).toByte() }
        fun linea(x0: Double, y0: Double, x1: Double, y1: Double, raggio: Double, colore: Int) {
            for (y in 0 until h) for (x in 0 until w) {
                val l2 = (x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0)
                val t = if (l2 == 0.0) 0.0 else (((x - x0) * (x1 - x0) + (y - y0) * (y1 - y0)) / l2).coerceIn(0.0, 1.0)
                if (hypot(x - x0 - t * (x1 - x0), y - y0 - t * (y1 - y0)) <= raggio) punti[y * w + x] = colore.toByte()
            }
        }
        var sx = 60.0
        val (larga, alta) = 42.0 to 90.0
        fun p(x: Double, y: Double) = (sx + x + pende * (alta - y)) to (75.0 + y + storto * (sx + x))
        for (c in testo) {
            if (c == '.') {
                sx -= 8
                p(0.0, alta).let { (x, y) -> linea(x, y, x, y, 5.0, acceso) }
                sx += 20
                continue
            }
            val estremi = mapOf(
                'a' to (p(6.0, 0.0) to p(larga - 6, 0.0)), 'g' to (p(6.0, 45.0) to p(larga - 6, 45.0)), 'd' to (p(6.0, 90.0) to p(larga - 6, 90.0)),
                'f' to (p(0.0, 6.0) to p(0.0, 39.0)), 'b' to (p(larga, 6.0) to p(larga, 39.0)),
                'e' to (p(0.0, 51.0) to p(0.0, 84.0)), 'c' to (p(larga, 51.0) to p(larga, 84.0)),
            )
            for (fase in listOf(false, true)) for ((nome, e) in estremi) {
                if (nome in segmenti.getValue(c) == fase) linea(e.first.first, e.first.second, e.second.first, e.second.second, 5.0, if (fase) acceso else spento)
            }
            sx += larga + 20
        }
        return Grigia(w, h, punti)
    }

    @Test
    fun `legge tutte le cifre a segmenti, scure o chiare`() {
        for (numero in listOf("123456", "78901", "42322", "99871")) {
            assertEquals(listOf(numero.toInt()), leggiSegmenti(display(numero, acceso = 40, fondo = 170, spento = 158)))
            assertEquals(listOf(numero.toInt()), leggiSegmenti(display(numero, acceso = 200, fondo = 20, spento = 32)))
        }
    }

    @Test
    fun `legge i segmenti anche dritti o un po storti`() {
        for (pende in listOf(0.0, 0.15)) for (storto in listOf(-0.06, 0.0, 0.06)) {
            assertEquals("pende $pende storto $storto", listOf(42_375), leggiSegmenti(display("42375", 40, 170, 158, pende, storto)))
        }
    }

    @Test
    fun `il parziale con il decimale non e un numero di km`() {
        assertTrue(leggiSegmenti(display("382.6", 40, 170, 158)).isEmpty())
        assertEquals(listOf(42_322), leggiSegmenti(display("42.322", 40, 170, 158)))
    }

    @Test
    fun `una cifra coperta a meta non diventa un altro numero`() {
        val intera = display("42322", 40, 170, 158)
        // Un riflesso sopra la terza cifra.
        val riflesso = Grigia(intera.larghezza, intera.altezza, ByteArray(intera.punti.size) { if (abs(it % intera.larghezza - 214) < 16) 177.toByte() else intera.punti[it] })
        assertEquals(emptyList<Int>(), leggiSegmenti(riflesso))
    }

    @Test
    fun `rimpicciolire tiene la media`() {
        val f = Grigia(7, 4, ByteArray(28) { if (it % 7 < 4) 100 else 20 }).larga(3)
        assertEquals(3 to 1, f.larghezza to f.altezza)
        assertEquals(listOf(100, 100, 20), f.punti.map { it.toInt() })
    }

    @Test
    fun `un'immagine vuota non ha numeri`() {
        assertTrue(leggiSegmenti(Grigia(300, 120, ByteArray(300 * 120) { 90 })).isEmpty())
        assertEquals(90, Grigia(300, 120, ByteArray(300 * 120) { 90 }).contrastata().punti[0].toInt())
    }
}
