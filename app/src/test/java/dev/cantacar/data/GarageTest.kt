package dev.cantacar.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class GarageTest {

    private val data = LocalDate.of(2019, 5, 14)
    private val auto = Auto("a", "Panda", Carburante.BENZINA)

    @Test
    fun ogniAutoHaIlSuoComponenteCheParteDallImmatricolazione() {
        val garage = Garage().conAuto(auto.copy(immatricolazione = data))
        val componente = garage.componenti.single()
        assertEquals(TipoComponente.AUTO, componente.tipo)
        assertEquals(data, componente.dataInizio)
        assertEquals(0, componente.kmInizio)
    }

    @Test
    fun correggereLImmatricolazioneSpostaSoloIlComponentePrincipale() {
        val gpl = Componente("g", "a", TipoComponente.GPL, dataInizio = LocalDate.of(2024, 3, 10), kmInizio = 45_000)
        val garage = Garage().conAuto(auto).con(gpl).conAuto(auto.copy(immatricolazione = data))
        assertEquals(1, garage.auto.size)
        assertEquals(data, garage.componenti.first { it.tipo == TipoComponente.AUTO }.dataInizio)
        assertEquals(gpl, garage.componenti.first { it.tipo == TipoComponente.GPL })
    }

    @Test
    fun lUltimaLetturaSiSceglieConLaDataEPerSingolaAuto() {
        val garage = Garage()
            .con(Lettura("1", "a", LocalDate.of(2026, 12, 28), 71_400))
            .con(Lettura("2", "a", LocalDate.of(2025, 1, 1), 50_000))
            .con(Lettura("3", "b", LocalDate.of(2026, 12, 30), 99_000))
            .con(Lettura("4", "a", LocalDate.of(2026, 12, 28), 71_300))
        assertEquals("1", garage.ultimaLettura("a")?.id)
        assertNull(garage.ultimaLettura("c"))
    }

    @Test
    fun iKmDiUnInterventoValgonoComeLettura() {
        val garage = Garage()
            .con(Lettura("1", "a", LocalDate.of(2026, 12, 1), 70_000))
            .con(Intervento("i", "a", LocalDate.of(2026, 12, 28), 71_400))
            .con(Intervento("senzaKm", "a", LocalDate.of(2026, 12, 29)))
        assertEquals(listOf(70_000, 71_400), garage.lettureDi("a").map { it.km })
        assertEquals(OrigineLettura.INTERVENTO, garage.ultimaLettura("a")?.origine)
    }

    @Test
    fun unaLetturaPiuBassaDellaPrecedenteSiSegnala() {
        val garage = Garage()
            .con(Lettura("1", "a", LocalDate.of(2026, 1, 20), 62_800))
            .con(Lettura("2", "a", LocalDate.of(2026, 12, 28), 71_400))
        val oggi = LocalDate.of(2026, 12, 30)
        assertEquals("2", garage.letturaInContrasto("a", oggi, 7_150)?.id)
        assertNull(garage.letturaInContrasto("a", oggi, 71_450))
        // Un vecchio lavoro aggiunto dopo non è un errore: conta la data, non l'ordine.
        assertNull(garage.letturaInContrasto("a", LocalDate.of(2025, 7, 22), 58_000))
        assertEquals("1", garage.letturaInContrasto("a", LocalDate.of(2025, 7, 22), 65_000)?.id)
    }
}
