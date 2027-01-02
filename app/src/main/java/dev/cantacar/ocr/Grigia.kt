package dev.cantacar.ocr

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/** Una foto in scala di grigi, un byte per punto: è quello che serve al motore. Kotlin puro. */
class Grigia(val larghezza: Int, val altezza: Int, val punti: ByteArray) {
    init { require(punti.size == larghezza * altezza) }

    /** Girata in senso orario di 0, 90, 180 o 270 gradi. */
    fun ruotata(gradi: Int): Grigia {
        val w = larghezza
        val h = altezza
        val giro = ((gradi % 360) + 360) % 360
        if (giro == 0) return this
        val out = ByteArray(punti.size)
        if (giro == 180) {
            for (i in punti.indices) out[punti.size - 1 - i] = punti[i]
            return Grigia(w, h, out)
        }
        for (y in 0 until h) for (x in 0 until w) {
            val v = punti[y * w + x]
            if (giro == 90) out[x * h + (h - 1 - y)] = v else out[(w - 1 - x) * h + y] = v
        }
        return Grigia(h, w, out)
    }

    /** Il doppio di lato: con una scansione piccola le lettere sono troppo basse per il motore. */
    fun raddoppiata(): Grigia {
        val w = larghezza * 2
        val out = ByteArray(w * altezza * 2)
        for (y in 0 until altezza) for (x in 0 until larghezza) {
            val a = punto(x, y)
            val b = punto(minOf(x + 1, larghezza - 1), y)
            val c = punto(x, minOf(y + 1, altezza - 1))
            val d = punto(minOf(x + 1, larghezza - 1), minOf(y + 1, altezza - 1))
            val i = y * 2 * w + x * 2
            out[i] = a.toByte()
            out[i + 1] = ((a + b) / 2).toByte()
            out[i + w] = ((a + c) / 2).toByte()
            out[i + w + 1] = ((a + b + c + d) / 4).toByte()
        }
        return Grigia(w, altezza * 2, out)
    }

    /**
     * Le righe di testo sono orizzontali? Lungo una riga scritta il grigio medio cambia di colpo tra una
     * riga e l'altra. Si provano più angoli, così una foto un po' storta non confonde.
     */
    fun righeOrizzontali(): Boolean {
        val p = piccola()
        val girata = p.ruotata(90)
        val angoli = -MASSIMA..MASSIMA step 2
        return angoli.maxOf { p.voto(it.toFloat(), STRETTE) } >= angoli.maxOf { girata.voto(it.toFloat(), STRETTE) }
    }

    /**
     * Di quanti gradi pendono le righe: positivo se scendono verso destra. Si inclina la foto un po' alla
     * volta e si tiene l'angolo in cui le righe si staccano meglio dal fondo.
     */
    fun pendenza(): Float {
        val p = piccola()
        val circa = (-MASSIMA..MASSIMA).maxBy { p.voto(it.toFloat()) }
        return (-3..3).map { circa + it / 4f }.maxBy { p.voto(it) }
    }

    /** Ruota di pochi gradi per rimettere le righe in piano, con la [pendenza] misurata. */
    fun raddrizzata(gradi: Float): Grigia {
        if (abs(gradi) < 0.5f) return this
        val a = Math.toRadians(gradi.toDouble())
        val c = cos(a).toFloat()
        val s = sin(a).toFloat()
        val cx = larghezza / 2f
        val cy = altezza / 2f
        val out = ByteArray(punti.size) { -1 }
        for (y in 0 until altezza) for (x in 0 until larghezza) {
            val fx = cx + (x - cx) * c - (y - cy) * s
            val fy = cy + (x - cx) * s + (y - cy) * c
            val x0 = fx.toInt()
            val y0 = fy.toInt()
            if (fx < 0 || fy < 0 || x0 >= larghezza - 1 || y0 >= altezza - 1) continue
            val su = punto(x0, y0) + (punto(x0 + 1, y0) - punto(x0, y0)) * (fx - x0)
            val giu = punto(x0, y0 + 1) + (punto(x0 + 1, y0 + 1) - punto(x0, y0 + 1)) * (fx - x0)
            out[y * larghezza + x] = (su + (giu - su) * (fy - y0)).toInt().toByte()
        }
        return Grigia(larghezza, altezza, out)
    }

    /** Toglie grana, ombre e fondo colorato e alza il contrasto. */
    fun pulita(): Grigia {
        var liscia = sfumata()
        // Al buio la foto è sgranata: ogni puntino sembra una lettera e la lettura durerebbe minuti.
        var volte = 1
        while (volte < 8 && liscia.grana() > GRANA) {
            liscia = liscia.sfumata()
            volte++
        }
        val fondo = liscia.ridotta(PASSO).run { mediata(RAGGIO).mediata(RAGGIO) }
        val out = ByteArray(punti.size)
        for (y in 0 until altezza) {
            // Il fondo cambia piano: si ricava tra i punti ridotti, senza gradini.
            val fy = ((y + 0.5f) / PASSO - 0.5f).coerceIn(0f, fondo.altezza - 1f)
            val y0 = fy.toInt()
            val y1 = minOf(y0 + 1, fondo.altezza - 1)
            for (x in 0 until larghezza) {
                val fx = ((x + 0.5f) / PASSO - 0.5f).coerceIn(0f, fondo.larghezza - 1f)
                val x0 = fx.toInt()
                val x1 = minOf(x0 + 1, fondo.larghezza - 1)
                val su = fondo.punto(x0, y0) + (fondo.punto(x1, y0) - fondo.punto(x0, y0)) * (fx - x0)
                val giu = fondo.punto(x0, y1) + (fondo.punto(x1, y1) - fondo.punto(x0, y1)) * (fx - x0)
                val f = maxOf(su + (giu - su) * (fy - y0), 1f)
                val v = (liscia.punto(x, y) / f * 230f - 90f) * 1.5f
                out[y * larghezza + x] = v.toInt().coerceIn(0, 255).toByte()
            }
        }
        return Grigia(larghezza, altezza, out)
    }

    /**
     * C'è solo grana, come in una foto al buio? Il motore la scambierebbe per migliaia di lettere e ci perderebbe
     * minuti. Anche nella pagina più fitta tra una riga e l'altra c'è il bianco; nella grana no. Dopo [pulita].
     */
    fun soloGrana(): Boolean {
        var piene = 0
        // A strisce, perché una pagina può essere ancora un po' storta o curva.
        for (s in 0 until STRETTE) {
            val da = larghezza * s / STRETTE
            val a = larghezza * (s + 1) / STRETTE
            for (y in 0 until altezza) {
                val cambi = (da + 1 until a).count { (punto(it, y) < 128) != (punto(it - 1, y) < 128) }
                if (cambi > 0 && cambi >= (a - da) * 0.02f) piene++
            }
        }
        return piene > altezza * STRETTE * GRANA_PIENA
    }

    /**
     * Senza i fili delle tabelle: attaccati alle lettere le rendono illeggibili. Un filo è scuro e ha il chiaro da
     * tutti e due i lati per un lungo tratto; nel testo i tratti verticali lo interrompono subito. Dopo [pulita].
     */
    fun senzaFili(): Grigia {
        val out = punti.copyOf()
        togliFili(larghezza, altezza, 1, larghezza, out)
        togliFili(altezza, larghezza, larghezza, 1, out)
        return Grigia(larghezza, altezza, out)
    }

    /** [avanti] e [fianco]: di quanto spostarsi in [punti] lungo il filo e di traverso. */
    private fun togliFili(lunghezza: Int, file: Int, avanti: Int, fianco: Int, out: ByteArray) {
        fun grigio(i: Int) = punti[i].toInt() and 0xFF
        fun filo(i: Int) = grigio(i) + STACCO <= minOf(grigio(i - fianco * LATO), grigio(i + fianco * LATO))
        for (f in LATO until file - LATO) {
            val riga = f * fianco
            var da = -1
            var ultimo = -1
            for (x in 0..lunghezza) {
                if (x < lunghezza && filo(riga + x * avanti)) {
                    if (da < 0) da = x
                    ultimo = x
                } else if (da >= 0 && (x == lunghezza || x - ultimo > BUCO)) {
                    if (ultimo - da >= LUNGO) for (i in da..ultimo) {
                        val qui = riga + i * avanti
                        if (!filo(qui)) continue
                        val su = grigio(qui - fianco * LATO)
                        val giu = grigio(qui + fianco * LATO)
                        for (k in 1 - LATO until LATO) out[qui + k * fianco] = (su + (giu - su) * (k + LATO) / (2 * LATO)).toByte()
                    }
                    da = -1
                }
            }
        }
    }

    /** Dal punto più scuro al più chiaro su tutta la scala: un quadro spento o di notte ha poco contrasto. */
    fun contrastata(): Grigia {
        val min = punti.minOf { it.toInt() and 0xFF }
        val max = punti.maxOf { it.toInt() and 0xFF }
        if (max - min !in 1..254) return this
        return Grigia(larghezza, altezza, ByteArray(punti.size) { (((punti[it].toInt() and 0xFF) - min) * 255 / (max - min)).toByte() })
    }

    /** Rimpicciolita fino a [w] punti di larghezza, con la media dei punti che si uniscono. Mai ingrandita. */
    fun larga(w: Int): Grigia {
        if (w >= larghezza) return this
        val h = maxOf(1, altezza * w / larghezza)
        val out = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val (x0, x1) = x * larghezza / w to (x + 1) * larghezza / w
            val (y0, y1) = y * altezza / h to (y + 1) * altezza / h
            var somma = 0
            for (yy in y0 until y1) for (xx in x0 until x1) somma += punto(xx, yy)
            out[y * w + x] = (somma / ((x1 - x0) * (y1 - y0))).toByte()
        }
        return Grigia(w, h, out)
    }

    /** Solo [zona], che deve stare nella foto. */
    fun ritaglio(zona: Zona): Grigia {
        val w = zona.destra - zona.sinistra
        return Grigia(w, zona.basso - zona.alto, ByteArray(w * (zona.basso - zona.alto)) { punti[(zona.alto + it / w) * larghezza + zona.sinistra + it % w] })
    }

    private fun punto(x: Int, y: Int): Int = punti[y * larghezza + x].toInt() and 0xFF

    /** Quanto un punto differisce di solito da quelli intorno, in proporzione alla luce. Si guarda un campione. */
    private fun grana(): Float {
        if (larghezza < 3 || altezza < 3) return 0f
        val passo = maxOf(1, punti.size / 50_000)
        val differenze = FloatArray((punti.size - 1) / passo + 1)
        var n = 0
        for (i in punti.indices step passo) {
            val x = i % larghezza
            val y = i / larghezza
            if (x == 0 || y == 0 || x == larghezza - 1 || y == altezza - 1) continue
            var somma = 0
            for (dy in -1..1) for (dx in -1..1) somma += punto(x + dx, y + dy) * (2 - abs(dx)) * (2 - abs(dy))
            differenze[n++] = abs(punto(x, y) * 16 - somma) / 16f / maxOf(punto(x, y), 1)
        }
        differenze.sort(0, n)
        return differenze[n / 2]
    }

    private fun piccola() = ridotta(maxOf(1, maxOf(larghezza, altezza) / 1000))

    /** Quanto si staccano le righe se la foto pende di [gradi]. A strisce: la pagina può essere un po' curva. */
    private fun voto(gradi: Float, strisce: Int = STRISCE): Double {
        val t = tan(Math.toRadians(gradi.toDouble())).toFloat()
        val giu = IntArray(larghezza) { ((it - larghezza / 2) * t).roundToInt() }
        var somma = 0.0
        for (s in 0 until strisce) {
            val da = larghezza * s / strisce
            val a = larghezza * (s + 1) / strisce
            if (a == da) continue
            var prima = -1.0
            for (y in 0 until altezza) {
                var riga = 0
                for (x in da until a) riga += punto(x, (y + giu[x]).coerceIn(0, altezza - 1))
                val media = riga.toDouble() / (a - da)
                if (prima >= 0) somma += (media - prima) * (media - prima)
                prima = media
            }
        }
        return somma / altezza
    }

    /** Sfuma appena la grana della foto (1-2-1 nelle due direzioni). */
    private fun sfumata(): Grigia {
        val w = larghezza
        val h = altezza
        val riga = IntArray(w * 3)
        val out = ByteArray(punti.size)
        fun carica(y: Int) {
            val r = (y % 3) * w
            for (x in 0 until w) riga[r + x] = punto(maxOf(x - 1, 0), y) + 2 * punto(x, y) + punto(minOf(x + 1, w - 1), y)
        }
        carica(0)
        if (h > 1) carica(1)
        for (y in 0 until h) {
            if (y + 1 < h && y > 0) carica(y + 1)
            val su = (maxOf(y - 1, 0) % 3) * w
            val qui = (y % 3) * w
            val giu = (minOf(y + 1, h - 1) % 3) * w
            for (x in 0 until w) out[y * w + x] = ((riga[su + x] + 2 * riga[qui + x] + riga[giu + x] + 8) / 16).toByte()
        }
        return Grigia(w, h, out)
    }

    /** Media a quadretti di lato [n]. */
    internal fun ridotta(n: Int): Grigia {
        val w = maxOf(1, larghezza / n)
        val h = maxOf(1, altezza / n)
        val out = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var somma = 0
            var quanti = 0
            for (yy in y * n until minOf((y + 1) * n, altezza)) for (xx in x * n until minOf((x + 1) * n, larghezza)) {
                somma += punto(xx, yy)
                quanti++
            }
            out[y * w + x] = (somma / quanti).toByte()
        }
        return Grigia(w, h, out)
    }

    /** Media su un quadrato di raggio [r], con le somme progressive. */
    internal fun mediata(r: Int): Grigia {
        val w = larghezza
        val somme = LongArray((w + 1) * (altezza + 1))
        for (y in 0 until altezza) {
            var riga = 0L
            for (x in 0 until w) {
                riga += punto(x, y)
                somme[(y + 1) * (w + 1) + x + 1] = somme[y * (w + 1) + x + 1] + riga
            }
        }
        val out = ByteArray(punti.size)
        for (y in 0 until altezza) for (x in 0 until w) {
            val x0 = maxOf(0, x - r)
            val x1 = minOf(w, x + r + 1)
            val y0 = maxOf(0, y - r)
            val y1 = minOf(altezza, y + r + 1)
            val s = somme[y1 * (w + 1) + x1] - somme[y0 * (w + 1) + x1] - somme[y1 * (w + 1) + x0] + somme[y0 * (w + 1) + x0]
            out[y * w + x] = (s / ((x1 - x0) * (y1 - y0))).toByte()
        }
        return Grigia(w, altezza, out)
    }

    private companion object {
        const val MASSIMA = 12
        const val STRISCE = 4

        /** Per il verso: più sono strette, meno contano i bordi lunghi dei riquadri. */
        const val STRETTE = 8
        const val GRANA = 0.0028f
        const val PASSO = 8
        const val RAGGIO = 10

        /** Quante righe di punti sono piene: in una pagina fitta meno della metà, nella grana quasi tutte. */
        const val GRANA_PIENA = 0.7f

        /** Un filo di tabella: quanto è più scuro dei suoi lati, a che distanza si guardano, quanto è lungo, che interruzioni ha. */
        const val STACCO = 22
        const val LATO = 7
        const val LUNGO = 70
        const val BUCO = 2
    }
}
