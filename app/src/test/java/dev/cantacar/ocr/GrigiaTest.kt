package dev.cantacar.ocr

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GrigiaTest {
    private fun foto(w: Int, h: Int, punto: (Int, Int) -> Int) = Grigia(w, h, ByteArray(w * h) { punto(it % w, it / w).toByte() })
    private fun Grigia.a(x: Int, y: Int) = punti[y * larghezza + x].toInt() and 0xFF

    @Test
    fun `gira in senso orario`() {
        val f = foto(3, 2) { x, y -> y * 3 + x }
        val g = f.ruotata(90)
        assertEquals(2 to 3, g.larghezza to g.altezza)
        assertArrayEquals(byteArrayOf(3, 0, 4, 1, 5, 2), g.punti)
        assertArrayEquals(byteArrayOf(5, 4, 3, 2, 1, 0), f.ruotata(180).punti)
        for (gradi in listOf(0, 90, 180, 270)) assertArrayEquals(f.punti, f.ruotata(gradi).ruotata(360 - gradi).punti)
    }

    @Test
    fun `raddoppia senza cambiare i punti di partenza`() {
        val f = foto(4, 3) { x, y -> x * 20 + y * 50 }
        val g = f.raddoppiata()
        assertEquals(8 to 6, g.larghezza to g.altezza)
        for (y in 0 until 3) for (x in 0 until 4) assertEquals(f.a(x, y), g.a(x * 2, y * 2))
        assertEquals(30, g.a(3, 0))
    }

    @Test
    fun `riconosce il verso delle righe di testo`() {
        // Righe un po' storte; gli spazi tra le lettere non sono mai allineati tra una riga e l'altra.
        val righe = foto(600, 400) { x, y -> ((y + x / 40) / 20).let { riga -> if ((y + x / 40) % 20 < 8 && (x + riga * 17) % 7 != 0) 60 else 210 } }
        assertTrue(righe.righeOrizzontali())
        assertFalse(righe.ruotata(90).righeOrizzontali())
    }

    @Test
    fun `misura la pendenza e rimette le righe in piano`() {
        for (gradi in listOf(-7, -2, 0, 5)) {
            val t = kotlin.math.tan(Math.toRadians(gradi.toDouble()))
            val storta = foto(900, 600) { x, y -> (y - x * t + 900).let { v -> if (v % 24 < 8 && (x + (v / 24).toInt() * 17) % 7 != 0) 60 else 210 } }
            assertEquals(gradi.toFloat(), storta.pendenza(), 0.3f)
            assertEquals(0f, storta.raddrizzata(storta.pendenza()).pendenza(), 0.3f)
        }
    }

    @Test
    fun `una foto sgranata si liscia di piu`() {
        val caso = java.util.Random(1)
        val sgranata = foto(300, 300) { x, y -> (if (x % 60 in 20..29) 40 else 120) + (caso.nextGaussian() * 12).toInt() }.pulita()
        val fondo = (0 until 300).map { sgranata.a(50, it) }
        assertTrue("fondo da ${fondo.min()} a ${fondo.max()}", fondo.max() - fondo.min() < 60)
        assertTrue(sgranata.a(25, 150) < 90)
    }

    @Test
    fun `la pulizia toglie l'ombra e lascia le lettere`() {
        val lettera = { x: Int, y: Int -> x % 40 in 10..14 && y % 40 in 5..30 }
        // Da un lato la luce è meno della metà.
        val pulita = foto(400, 300) { x, y -> ((if (lettera(x, y)) 80 else 220) * (1 - x / 700.0)).toInt() }.pulita()
        for (x in listOf(52, 332)) {
            assertTrue("lettera a $x: ${pulita.a(x, 138)}", pulita.a(x, 138) < 90)
            assertTrue("fondo a $x: ${pulita.a(x + 15, 138)}", pulita.a(x + 15, 138) > 180)
        }
    }

    @Test
    fun `anche una foto minuscola non fa danni`() {
        val f = foto(1, 1) { _, _ -> 7 }
        assertEquals(1, f.pulita().punti.size)
        f.righeOrizzontali()
        assertEquals(4, f.raddoppiata().punti.size)
    }

    @Test
    fun `i fili di una tabella spariscono e le lettere restano`() {
        val w = 300
        val h = 120
        // Un filo orizzontale e uno verticale di 3 punti, più quattro aste alte 30 come le lettere.
        fun filo(x: Int, y: Int) = y in 90..92 || x in 20..22
        fun asta(x: Int, y: Int) = y in 30..59 && x in 60..120 && x % 15 < 4
        val foto = Grigia(w, h, ByteArray(w * h) { i -> if (filo(i % w, i / w) || asta(i % w, i / w)) 20 else 230.toByte() })
        val senza = foto.senzaFili()
        fun scuri(dove: (Int, Int) -> Boolean) = senza.punti.indices.count { dove(it % w, it / w) && (senza.punti[it].toInt() and 0xFF) < 120 }
        assertEquals(foto.punti.indices.count { asta(it % w, it / w) }, scuri(::asta))
        // Dopo un incrocio può restare un moncone: è troppo corto per dire che non è una lettera.
        assertTrue(scuri(::filo) < foto.punti.indices.count { filo(it % w, it / w) } / 6)
    }

    @Test
    fun `una foto al buio si riconosce prima di leggerla`() {
        val caso = java.util.Random(1)
// Macchie di 5 punti, come restano dopo la pulizia di una foto sgranata.
        val macchie = BooleanArray(60 * 40) { caso.nextBoolean() }
        assertTrue(Grigia(300, 200, ByteArray(60_000) { i -> if (macchie[i / 300 / 5 * 60 + i % 300 / 5]) 20 else 230.toByte() }).soloGrana())
        // Una pagina fitta da bordo a bordo: due aste ogni 20 punti, con poco bianco tra le righe.
        val pagina = Grigia(300, 200, ByteArray(60_000) { i -> if (i / 300 % 40 < 26 && i % 300 % 20 in listOf(2, 3, 4, 11, 12, 13)) 20 else 230.toByte() })
        assertTrue(!pagina.soloGrana())
        assertTrue(!Grigia(1, 1, ByteArray(1)).soloGrana())
    }
}
