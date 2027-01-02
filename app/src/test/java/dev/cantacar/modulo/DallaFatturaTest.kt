package dev.cantacar.modulo

import dev.cantacar.calcolo.Lavoro
import dev.cantacar.calcolo.chiave
import dev.cantacar.data.Carburante
import dev.cantacar.data.Garage
import dev.cantacar.ocr.DatiFattura
import dev.cantacar.ocr.DatoFattura
import dev.cantacar.ocr.Letto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DallaFatturaTest {
    private val oggi = LocalDate.of(2026, 12, 30)
    private val garage = ModuloAuto(
        nome = "Panda", carburante = Carburante.BENZINA, km = "71400", immatricolazione = "14052019", targa = "AB123CD",
        gas = Gas.GPL, gasDiFabbrica = false, gasData = "10032024", gasKm = "45000", gomme = false,
    ).applica(Garage(), "a", LocalDate.of(2026, 12, 28), 1L)
    private val auto = garage.auto.single()
    private val seguiti = ModuloIntervento.daProporre(garage, "a", emptySet(), oggi)
    private val nuovo = ModuloIntervento(data = "30122026")

    private val dati = DatiFattura(
        mapOf(
            DatoFattura.DATA to Letto("15122026", true), DatoFattura.KM to Letto("71200", false),
            DatoFattura.COSTO to Letto("244,80", true), DatoFattura.OFFICINA to Letto("Autofficina Prova", true),
        ),
        setOf(Lavoro.OLIO_MOTORE.codice, Lavoro.CANDELE.codice, Lavoro.GOMME_INVERNALI.codice), "AB123CD",
    )

    @Test fun `riempie un modulo nuovo`() {
        val (m, d) = nuovo.compila(dati, seguiti, auto.targa, nuovo)
        // La data di oggi la propone l'app: vale quella della fattura.
        assertEquals("15122026", m.data)
        assertEquals("71200", m.km)
        assertEquals(24_480L, ModuloIntervento.centesimi(m.costo))
        assertEquals(setOf("olio_motore", "candele"), m.lavori)
        assertEquals(setOf("gomme_invernali"), d.nonSeguiti)
        assertEquals(DallaFattura.Avviso.Dubbio, d.avviso(DatoFattura.KM, m))
        assertNull(d.avviso(DatoFattura.DATA, m))
        assertNull(d.avviso(DatoFattura.KM, m.copy(km = "71250")))
        assertNull(d.altraTarga)
        assertTrue(d.mancanti(m).isEmpty())
    }

    @Test fun `ciò che ha scritto l'utente resta`() {
        val (m, d) = nuovo.copy(data = "20122026", costo = "300", lavori = setOf("filtro_aria")).compila(dati, seguiti, auto.targa, nuovo)
        assertEquals("20122026", m.data)
        assertEquals("300", m.costo)
        assertEquals(DallaFattura.Avviso.Diverso("244,80"), d.avviso(DatoFattura.COSTO, m))
        assertNull(d.avviso(DatoFattura.COSTO, m.copy(costo = "244,8")))
        assertEquals(setOf("filtro_aria", "olio_motore", "candele"), m.lavori)
    }

    @Test fun `in un lavoro già salvato non si cambia niente di scritto`() {
        val salvato = nuovo.copy(km = "71300", lavori = setOf("candele"))
        val (m, d) = salvato.compila(dati, seguiti, auto.targa)
        assertEquals("30122026", m.data)
        assertEquals("71300", m.km)
        assertEquals("244,80", m.costo)
        assertEquals(DallaFattura.Avviso.Diverso("15122026"), d.avviso(DatoFattura.DATA, m))
    }

    @Test fun `una seconda foto completa la prima e non rimette un lavoro tolto`() {
        val (m1, d1) = nuovo.compila(DatiFattura(mapOf(DatoFattura.KM to Letto("71200", true)), setOf("olio_motore", "candele")), seguiti, auto.targa, nuovo)
        assertEquals("30122026", m1.data)
        assertEquals(listOf(DatoFattura.DATA, DatoFattura.COSTO, DatoFattura.OFFICINA), d1.mancanti(m1))
        val (m2, d2) = m1.copy(lavori = setOf("olio_motore")).compila(
            dati.copy(campi = dati.campi + (DatoFattura.KM to Letto("77200", false))), seguiti, auto.targa, nuovo, d1,
        )
        assertEquals("15122026", m2.data)
        // Un dubbio non prende il posto di un valore sicuro.
        assertEquals("71200", m2.km)
        assertNull(d2.avviso(DatoFattura.KM, m2))
        assertEquals(setOf("olio_motore"), m2.lavori)
    }

    @Test fun `la fattura di un'altra auto si segnala`() {
        fun altra(targa: String?, mia: String? = "AB123CD") = nuovo.compila(dati.copy(targa = targa), seguiti, mia, nuovo).second.altraTarga
        assertEquals("XY987ZW", altra("XY987ZW"))
        // Un carattere letto male non è un'altra auto.
        assertNull(altra("AB128CD"))
        assertNull(altra("AB123CD", "ab 123 cd"))
        assertNull(altra("XY987ZW", null))
        assertNull(altra(null))
    }

    @Test fun `resta uguale dopo la chiusura dell'app`() {
        val (_, d) = nuovo.copy(costo = "300").compila(dati.copy(targa = "XY987ZW"), seguiti, auto.targa, nuovo)
        assertEquals(d, DallaFattura.leggi(d.salva()))
        assertEquals(DallaFattura(), DallaFattura.leggi(DallaFattura().salva()))
    }

    @Test fun `quali km sono credibili`() {
        val c = DallaFattura.contesto(garage, auto, "i", oggi)
        assertTrue(c.kmCredibili(oggi, 71_450))
        assertTrue(c.kmCredibili(LocalDate.of(2026, 3, 1), 60_000))
        assertFalse(c.kmCredibili(oggi, 9_621))
        assertFalse(c.kmCredibili(LocalDate.of(2026, 3, 1), 80_000))
        assertFalse(c.kmCredibili(oggi, 714_500))
        assertEquals(auto.immatricolazione, c.dal)
    }

    @Test fun `i km dello stesso intervento non contano contro di lui`() {
        val g = nuovo.copy(km = "79000", lavori = setOf(seguiti.first().chiave)).applica(garage, "a", "i", 2L)
        assertTrue(DallaFattura.contesto(g, auto, "i", oggi).kmCredibili(oggi, 71_900))
        assertFalse(DallaFattura.contesto(g, auto, "altro", oggi).kmCredibili(oggi, 71_900))
    }
}
