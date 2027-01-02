package dev.cantacar.modulo

import dev.cantacar.calcolo.Lavoro
import dev.cantacar.calcolo.Stato
import dev.cantacar.calcolo.scadenze
import dev.cantacar.data.Carburante
import dev.cantacar.data.Garage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ModuloInterventoTest {

    private val oggi = LocalDate.of(2026, 12, 30)
    private val garage = ModuloAuto(
        nome = "Panda", carburante = Carburante.BENZINA, km = "71400", immatricolazione = "14052019",
        gas = Gas.GPL, gasDiFabbrica = false, gasData = "10032024", gasKm = "45000", gomme = false,
        lavori = mapOf("candele" to UltimaVolta(Risposta.FATTO, km = "48000")),
    ).applica(Garage(), "a", LocalDate.of(2026, 12, 28), 1L)

    private val candele = ModuloIntervento(data = "30122026", km = "71450", lavori = setOf("candele"))

    @Test
    fun fattoChiudeTutteLeVociDelLavoro() {
        assertEquals(Stato.SCADUTO, garage.scadenze("a", oggi).first().stato)
        val dopo = candele.copy(costo = "85").applica(garage, "a", "i", 2L)
        val intervento = dopo.interventi.single { it.id == "i" }
        assertEquals(2, intervento.voci.size)
        assertEquals(8_500L, intervento.costoCentesimi)
        val s = dopo.scadenze("a", oggi).single { it.lavoro == Lavoro.CANDELE }
        assertEquals(91_450, s.km)
        // I km dell'intervento sono anche l'ultima lettura.
        assertEquals(71_450, dopo.ultimaLettura("a")?.km)
    }

    @Test
    fun riaprireESalvareNonCambiaNiente() {
        val g = candele.copy(altro = "Lampadina", costo = "12,5", officina = "Rossi", nota = "ok").applica(garage, "a", "i", 2L)
        val intervento = g.interventi.single { it.id == "i" }
        val modulo = ModuloIntervento.di(g, intervento)
        assertEquals("12,50", modulo.costo)
        assertEquals(g, modulo.applica(g, "a", "i", 3L))
        assertEquals(modulo, ModuloIntervento.leggi(modulo.salva()))
    }

    @Test
    fun modificandoRestanoILavoriSpentiGiaSegnati() {
        val g = candele.copy(lavori = setOf("candele", "filtro_aria")).applica(garage, "a", "i", 2L)
        val aria = g.voci.single { it.tipoLavoro == "filtro_aria" }
        val spento = g.segui(aria, false, 3L)
        val modulo = ModuloIntervento.di(spento, spento.interventi.single { it.id == "i" })
        assertTrue("filtro_aria" in ModuloIntervento.daProporre(spento, "a", modulo.lavori, oggi).map { it.tipoLavoro })
        assertTrue("filtro_aria" !in ModuloIntervento.daProporre(spento, "a", emptySet(), oggi).map { it.tipoLavoro })
        val salvato = modulo.copy(nota = "x").applica(spento, "a", "i", 4L)
        assertTrue(aria.id in salvato.interventi.single { it.id == "i" }.voci)
    }

    @Test
    fun controlli() {
        fun errori(m: ModuloIntervento) = m.errori(garage, "a", oggi)
        assertTrue(errori(candele).isEmpty())
        assertTrue(errori(ModuloIntervento(data = "30122026", altro = "Due gomme")).isEmpty())
        assertEquals(mapOf(CampoIntervento.LAVORI to Errore.SERVE_UN_LAVORO), errori(ModuloIntervento(data = "30122026")))
        assertEquals(Errore.SERVE_DATA_O_KM, errori(candele.copy(data = "", km = ""))[CampoIntervento.DATA])
        assertEquals(Errore.DATA_FUTURA, errori(candele.copy(data = "31122026"))[CampoIntervento.DATA])
        assertEquals(Errore.PRIMA_DELL_IMMATRICOLAZIONE, errori(candele.copy(data = "01012019"))[CampoIntervento.DATA])
        assertEquals(Errore.COSTO_NON_VALIDO, errori(candele.copy(costo = "85 euro"))[CampoIntervento.COSTO])
    }

    @Test
    fun kmInContrastoConLeLetture() {
        assertNull(candele.contrasto(garage, "a", "i"))
        assertEquals(71_400, candele.copy(km = "7145").contrasto(garage, "a", "i")?.km)
        // Correggendo un intervento non lo si confronta con sé stesso.
        val sbagliato = candele.copy(km = "714500").applica(garage, "a", "i", 2L)
        assertNull(candele.contrasto(sbagliato, "a", "i"))
        // Un vecchio lavoro va confrontato con le date vicine.
        assertNull(candele.copy(data = "22072025", km = "58000").contrasto(garage, "a", "i"))
        assertEquals(71_400, candele.copy(data = "22072025", km = "80000").contrasto(garage, "a", "i")?.km)
    }

    @Test
    fun iLavoriAKmChiedonoIKm() {
        val modulo = candele.copy(km = "", lavori = setOf("candele", "olio_motore", "distribuzione"))
        assertEquals(listOf("candele"), modulo.servonoIKm(garage, "a").map { it.tipoLavoro })
        assertTrue(modulo.copy(km = "71450").servonoIKm(garage, "a").isEmpty())
    }

    @Test
    fun importi() {
        val attesi = mapOf(
            "145" to 14_500L, "145,5" to 14_550L, "145.05" to 14_505L, "1.250" to 125_000L, "1.250,90" to 125_090L,
            " 0,99 " to 99L, "" to null, "12,345" to null, "-5" to null, "1.25.0" to null, "abc" to null,
        )
        for ((testo, valore) in attesi) assertEquals(testo, valore, ModuloIntervento.centesimi(testo))
    }
}
