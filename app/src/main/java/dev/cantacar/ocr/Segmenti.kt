package dev.cantacar.ocr

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Le cifre a sette segmenti dei quadri con il display LCD, che Tesseract non sa leggere. Kotlin puro.
 *
 * Si separano i segmenti accesi dal fondo, si uniscono quelli vicini fino ad avere una macchia per cifra, poi
 * per ogni macchia si guarda quali dei sette segmenti ci sono. Un numero vale solo se tutte le sue cifre sono
 * riconosciute. Con una cifra dopo il punto è il parziale: si scarta.
 */
internal fun leggiSegmenti(foto: Grigia): List<Int> {
    val lato = maxOf(1, (foto.larghezza / 700f).roundToInt())
    val piccola = foto.ridotta(lato)
    return listOf(true, false).flatMap { chiare -> Accesi.di(piccola, chiare).numeri() }.distinct()
}

/** I punti accesi: [chiare] se le cifre sono più chiare del fondo. */
private class Accesi(val w: Int, val h: Int, val punti: BooleanArray) {

    private class Macchia(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val quali: IntArray, val id: Int) {
        val alta get() = y1 - y0 + 1
        val larga get() = x1 - x0 + 1
    }

    fun numeri(): List<Int> = RAGGI.flatMap { (r, su) ->
        val macchie = macchie(r, su)
        val cifre = macchie.filter { it.alta in ALTA_MIN..(h * 9 / 10) && it.larga <= it.alta && maxOf(r, su) * 10 <= it.alta }
        righe(cifre).mapNotNull { numero(it, macchie) }
    }

    /** Gruppi di macchie accanto, alte uguali e sulla stessa riga. */
    private fun righe(cifre: List<Macchia>): List<List<Macchia>> {
        val libere = cifre.sortedBy { it.x0 }.toMutableList()
        return buildList {
            while (libere.isNotEmpty()) {
                val riga = mutableListOf(libere.removeAt(0))
                while (true) {
                    val a = riga.last()
                    val b = libere.firstOrNull { b ->
                        abs(b.alta - a.alta) <= maxOf(a.alta, b.alta) * 0.22f && abs(b.y0 + b.y1 - a.y0 - a.y1) <= a.alta * 0.3f && b.x0 - a.x1 in -a.alta / 6..a.alta
                    } ?: break
                    libere.remove(b)
                    riga += b
                }
                if (riga.size >= CIFRE_MIN) add(riga)
            }
        }
    }

    private fun numero(riga: List<Macchia>, tutte: List<Macchia>): Int? {
        // Le cifre di solito pendono a destra, e la foto può essere storta: vale il numero che torna più spesso.
        return INCLINAZIONI.mapNotNull { numero(riga, tutte, it) }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    }

    private fun numero(riga: List<Macchia>, tutte: List<Macchia>, pende: Float): Int? {
        // Il 7 e il 5 non arrivano a sinistra, l'1 è solo a destra: la misura è la cifra più larga, e si
        // parte sempre dal bordo destro, che hanno tutte.
        val larga = riga.maxOf { destra(it, pende) - sinistra(it, pende) }
        val alta = riga.maxOf { it.alta }
        if (larga < alta * 0.38f || larga > alta * 0.85f) return null
        val storta = riga.last().let { b -> riga.first().let { a -> (b.y0 + b.y1 - a.y0 - a.y1).toFloat() / (b.x0 + b.x1 - a.x0 - a.x1) } }
        val testo = riga.map { cifra(it, pende, storta, larga, alta) ?: return null }.joinToString("")
        // Il bordo destro è sempre allo stesso passo: se no manca una cifra in mezzo.
        val passi = riga.map { destra(it, pende) }.zipWithNext { a, b -> b - a }
        val passo = passi.sorted()[passi.size / 2]
        if (passi.any { abs(it - passo) > passo * 0.22f }) return null
        if (tutte.any { it !in riga && accanto(it, riga, passo) }) return null
        val punto = tutte.firstOrNull { p ->
            p.alta <= alta / 4 && p.larga <= alta / 4 && riga.zipWithNext().any { (a, b) ->
                p.x0 >= a.x1 - alta / 8 && p.x1 <= b.x1 && p.x0 < b.x0 + alta / 8 && abs(p.y1 - a.y1) <= alta / 6
            }
        }
        // Un pezzo avanzato tra le cifre: un riflesso ne ha coperta una, e un 3 può sembrare un 1.
        val avanzi = tutte.any { p ->
            p !== punto && p !in riga && maxOf(p.alta, p.larga) >= alta / 10 && (p.y0 + p.y1) / 2 in riga.first().y0..riga.first().y1 &&
                (p.x0 + p.x1) / 2 in riga.first().x0..riga.last().x1
        }
        if (avanzi) return null
        if (punto != null && riga.count { it.x1 > punto.x1 } != 3) return null
        return testo.toIntOrNull()
    }

    /** Un pezzo di cifra non riconosciuta subito prima o subito dopo: il numero sarebbe tronco. */
    private fun accanto(m: Macchia, riga: List<Macchia>, passo: Float): Boolean {
        val prima = riga.first()
        val ultima = riga.last()
        val alta = prima.alta
        if (m.alta < alta / 5 || m.alta > alta * 3 / 2) return false
        val aSinistra = m.x1 < prima.x1 && m.x1 > prima.x1 - passo * 1.3f && m.y0 < prima.y1 && m.y1 > prima.y0
        // A destra di solito c'è "km", più basso: conta solo ciò che arriva in alto.
        val aDestra = m.x0 > ultima.x0 && m.x0 < ultima.x1 + passo * 0.8f && m.y0 < ultima.y0 + alta / 4 && m.y1 > ultima.y0
        return aSinistra || aDestra
    }

    private fun sinistra(m: Macchia, pende: Float) = estremo(m, pende, Float.MAX_VALUE) { a, b -> minOf(a, b) }
    private fun destra(m: Macchia, pende: Float) = estremo(m, pende, -Float.MAX_VALUE) { a, b -> maxOf(a, b) }

    private inline fun estremo(m: Macchia, pende: Float, inizio: Float, scegli: (Float, Float) -> Float): Float {
        var e = inizio
        for (y in m.y0..m.y1) for (x in m.x0..m.x1) if (punti[y * w + x] && m.quali[y * w + x] == m.id) e = scegli(e, x - pende * (m.y1 - y))
        return e
    }

    private fun cifra(m: Macchia, pende: Float, storta: Float, larga: Float, alta: Int): Char? {
        val x0 = destra(m, pende) - larga
        val y0 = (m.y0 + m.y1 - alta) / 2
        fun acceso(x: Float, y: Float): Boolean {
            val yy = (y0 + y * alta + storta * (x - 0.5f) * larga).toInt().coerceIn(0, h - 1)
            val xx = (x0 + x * larga + pende * (m.y1 - yy)).roundToInt()
            // Solo i suoi punti: un segmento della cifra accanto farebbe di un 5 un 6.
            return xx in 0 until w && punti[yy * w + xx] && m.quali[yy * w + xx] == m.id
        }
        // Quanta parte del segmento si vede, guardando attraverso il suo spessore.
        fun quanto(lungo: ClosedFloatingPointRange<Float>, spesso: ClosedFloatingPointRange<Float>, piatto: Boolean): Float {
            val visti = (0..PASSI).count { i ->
                val l = lungo.start + (lungo.endInclusive - lungo.start) * i / PASSI
                (0..PASSI).any { k ->
                    val s = spesso.start + (spesso.endInclusive - spesso.start) * k / PASSI
                    if (piatto) acceso(l, s) else acceso(s, l)
                }
            }
            return visti / (PASSI + 1f)
        }
        val quote = listOf(
            quanto(0.35f..0.65f, 0f..0.18f, true),
            quanto(0.18f..0.38f, 0.72f..1f, false),
            quanto(0.62f..0.82f, 0.72f..1f, false),
            quanto(0.35f..0.65f, 0.82f..1f, true),
            quanto(0.62f..0.82f, 0f..0.28f, false),
            quanto(0.18f..0.38f, 0f..0.28f, false),
            quanto(0.35f..0.65f, 0.41f..0.59f, true),
        )
        // Né acceso né spento: meglio nessun numero che uno sbagliato.
        if (quote.any { it > 0.35f && it < 0.65f }) return null
        return CIFRE[quote.joinToString("") { if (it > 0.5f) "1" else "0" }]
    }

    /** Le macchie che si formano allargando ogni punto di [r] ai lati e di [su] in alto e in basso. Le misure sono senza l'allargamento. */
    private fun macchie(r: Int, su: Int): List<Macchia> {
        val larghi = allargati(r, su)
        val quali = IntArray(w * h)
        var id = 0
        val coda = IntArray(w * h)
        return buildList {
            for (i in larghi.indices) {
                if (!larghi[i] || quali[i] != 0) continue
                id++
                var testa = 0
                var fine = 0
                coda[fine++] = i
                quali[i] = id
                var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
                while (testa < fine) {
                    val p = coda[testa++]
                    val x = p % w
                    val y = p / w
                    if (punti[p]) {
                        x0 = minOf(x0, x); x1 = maxOf(x1, x); y0 = minOf(y0, y); y1 = maxOf(y1, y)
                    }
                    for (v in 0..3) {
                        val nx = x + VICINI_X[v]
                        val ny = y + VICINI_Y[v]
                        if (nx !in 0 until w || ny !in 0 until h) continue
                        val n = ny * w + nx
                        if (larghi[n] && quali[n] == 0) {
                            quali[n] = id
                            coda[fine++] = n
                        }
                    }
                }
                if (x1 >= 0) add(Macchia(x0, y0, x1, y1, quali, id))
            }
        }
    }

    private fun allargati(r: Int, su: Int): BooleanArray {
        val righe = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) if (punti[y * w + x]) for (xx in maxOf(0, x - r)..minOf(w - 1, x + r)) righe[y * w + xx] = true
        val out = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) if (righe[y * w + x]) for (yy in maxOf(0, y - su)..minOf(h - 1, y + su)) out[yy * w + x] = true
        return out
    }

    companion object {
        private const val ALTA_MIN = 20
        private const val CIFRE_MIN = 3
        private const val PASSI = 10

        /** Più si allarga in altezza che ai lati: i segmenti di una cifra si uniscono prima delle cifre vicine. */
        private val RAGGI = listOf(0 to 1, 1 to 1, 1 to 2, 1 to 4, 2 to 2, 2 to 4, 3 to 5)
        private val INCLINAZIONI = (-2..6).map { it * 0.05f }
        private val VICINI_X = intArrayOf(1, -1, 0, 0)
        private val VICINI_Y = intArrayOf(0, 0, 1, -1)

        /** Segmenti a b c d e f g. Il 6, il 7 e il 9 si disegnano in due modi. */
        private val CIFRE = mapOf(
            "1111110" to '0', "0110000" to '1', "1101101" to '2', "1111001" to '3', "0110011" to '4', "1011011" to '5',
            "1011111" to '6', "0011111" to '6', "1110000" to '7', "1110010" to '7', "1111111" to '8', "1111011" to '9', "1110011" to '9',
        )

        fun di(foto: Grigia, chiare: Boolean): Accesi {
            val fondo = foto.mediata(maxOf(8, foto.altezza / 6))
            val stacco = IntArray(foto.punti.size) {
                val d = (foto.punti[it].toInt() and 0xFF) - (fondo.punti[it].toInt() and 0xFF)
                if (chiare) d else -d
            }
            // I segmenti spenti si intravedono: contano solo quelli che si staccano quasi quanto i più netti.
            val conti = IntArray(256)
            stacco.forEach { conti[it.coerceIn(0, 255)]++ }
            var sopra = stacco.size / 100
            var forte = 255
            while (forte > 0 && sopra >= conti[forte]) sopra -= conti[forte--]
            val soglia = maxOf(12, (forte * 0.45f).toInt())
            return Accesi(foto.larghezza, foto.altezza, BooleanArray(stacco.size) { stacco[it] > soglia })
        }
    }
}
