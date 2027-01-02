package dev.cantacar.calcolo

import dev.cantacar.data.Auto
import dev.cantacar.data.Carburante
import dev.cantacar.data.Garage
import dev.cantacar.data.Lettura
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class StimaKmTest {

    private fun stima(kmAnnui: Int?, vararg letture: Pair<String, Int>): StimaKm? {
        val garage = Garage().conAuto(Auto("a", "Panda", Carburante.BENZINA, kmAnnui = kmAnnui))
        return StimaKm.di(
            letture.foldIndexed(garage) { i, g, (data, km) -> g.con(Lettura("$i", "a", LocalDate.parse(data), km)) },
            "a",
        )
    }

    @Test
    fun mediaDegliUltimiDodiciMesi() {
        // La lettura di due anni prima, con pochi km al giorno, non conta.
        val stima = stima(null, "2024-12-28" to 60_000, "2026-01-20" to 62_800, "2026-12-28" to 71_400)!!
        assertEquals(8_600 / 342.0, stima.kmAlGiorno!!, 1e-9)
        assertEquals(71_450, stima.kmAl(LocalDate.parse("2026-12-30")))
        assertEquals(LocalDate.parse("2027-03-02"), stima.dataPer(73_000))
    }

    @Test
    fun menoDiTrentaGiorniNonBastano() {
        val stima = stima(7_300, "2026-12-08" to 70_000, "2026-12-28" to 71_400)!!
        assertEquals(20.0, stima.kmAlGiorno!!, 1e-9)
    }

    @Test
    fun leLetturePiuVecchieDiUnAnnoValgonoSoloSenzaKmDichiarati() {
        val letture = arrayOf("2023-12-28" to 0, "2025-11-23" to 60_000, "2026-12-28" to 64_000)
        assertEquals(10.0, stima(null, *letture)!!.kmAlGiorno!!, 1e-9)
        assertEquals(20.0, stima(7_300, *letture)!!.kmAlGiorno!!, 1e-9)
    }

    @Test
    fun unaSolaLetturaUsaIKmDichiarati() {
        assertEquals(10.0, stima(3_650, "2026-12-28" to 71_400)!!.kmAlGiorno!!, 1e-9)
    }

    @Test
    fun senzaNienteNonSiStima() {
        assertNull(stima(9_000))
        val stima = stima(null, "2026-12-28" to 71_400)!!
        assertNull(stima.kmAlGiorno)
        assertNull(stima.dataPer(73_000))
        assertEquals(71_400, stima.kmAl(LocalDate.parse("2027-12-28")))
    }

    @Test
    fun iKmCalatiNonDannoUnaMedia() {
        assertEquals(10.0, stima(3_650, "2026-06-01" to 90_000, "2026-12-28" to 1_000)!!.kmAlGiorno!!, 1e-9)
    }

    @Test
    fun autoFermaNessunaDataENessunErrore() {
        assertNull(stima(null, "2026-01-28" to 5_000, "2026-12-28" to 5_000)!!.dataPer(6_000))
        assertNull(stima(1, "2026-12-28" to 5_000)!!.dataPer(2_000_000_000))
    }
}
