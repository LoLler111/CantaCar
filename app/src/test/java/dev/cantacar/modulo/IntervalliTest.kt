package dev.cantacar.modulo

import dev.cantacar.calcolo.Lavoro
import dev.cantacar.calcolo.scadenze
import dev.cantacar.data.Cambio
import dev.cantacar.data.Carburante
import dev.cantacar.data.Fonte
import dev.cantacar.data.Garage
import dev.cantacar.data.OrigineIntervallo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class IntervalliTest {

    private val oggi = LocalDate.of(2027, 1, 2)
    private val garage = ModuloAuto(
        nome = "Panda", carburante = Carburante.BENZINA, km = "71400", immatricolazione = "14052019", cambio = Cambio.MANUALE,
        gas = Gas.GPL, gasDiFabbrica = false, gasData = "10032024", gasKm = "45000", gomme = true,
        lavori = mapOf("candele" to UltimaVolta(Risposta.FATTO, km = "60000")),
    ).applica(Garage(), "a", oggi, 1L)

    private fun Garage.riga(lavoro: Lavoro) = intervalli("a", oggi).single { it.tipoLavoro == lavoro.codice }

    @Test
    fun unaRigaPerLavoroSenzaLeggeGommeEPersonali() {
        val g = ModuloVoce("Assicurazione", ogniMesi = "12", data = "15022027").applica(garage, "a", "p", 2L)
        assertEquals(
            listOf(
                Lavoro.OLIO_MOTORE, Lavoro.FILTRO_ARIA, Lavoro.DISTRIBUZIONE, Lavoro.LIQUIDO_RAFFREDDAMENTO, Lavoro.CANDELE,
                Lavoro.FILTRO_ABITACOLO, Lavoro.LIQUIDO_FRENI, Lavoro.PASTIGLIE_GOMME,
                Lavoro.FILTRI_GPL, Lavoro.FILTRO_GPL_LIQUIDO, Lavoro.VALVOLE_GPL, Lavoro.RIDUTTORE_GPL,
            ).map { it.codice },
            g.intervalli("a", oggi).map { it.tipoLavoro },
        )
        assertTrue(g.intervalli("a", oggi).all { it.daConfermare })
        val spento = g.segui(g.riga(Lavoro.FILTRO_ARIA), false, 3L)
        assertEquals(11, spento.intervalli("a", oggi).size)
    }

    @Test
    fun confermareNonCambiaLeScadenzeNeLOrdine() {
        var g = garage
        for (voce in garage.intervalli("a", oggi)) g = g.confermaIntervallo(voce, 2L)
        fun Garage.date() = scadenze("a", oggi).associate { it.voce.tipoLavoro to listOf(it.km, it.data, it.stato, it.motivo) }
        assertEquals(garage.date(), g.date())
        assertEquals(garage.intervalli("a", oggi).map { it.id }, g.intervalli("a", oggi).map { it.id })
        // Senza un numero non c'è niente da confermare.
        assertEquals(listOf("distribuzione", "liquido_raffreddamento"), g.intervalli("a", oggi).filter { it.daConfermare }.map { it.tipoLavoro })
    }

    @Test
    fun unValoreConfermatoEDellUtente() {
        val olio = garage.riga(Lavoro.OLIO_MOTORE)
        val g = garage.confermaIntervallo(olio, 2L)
        val confermato = g.riga(Lavoro.OLIO_MOTORE)
        assertEquals(olio.copy(origine = OrigineIntervallo.UTENTE, fonte = Fonte.IO, updatedAt = 2L), confermato)
        assertSame(g, g.confermaIntervallo(confermato, 3L))
        val generico = g.voceGenerica(confermato, oggi, 3L)!!
        assertEquals(olio.copy(updatedAt = 3L), generico)
    }

    @Test
    fun siConfermaSoloCioCheSiEVisto() {
        val olio = garage.riga(Lavoro.OLIO_MOTORE)
        val cambiata = garage.con(olio.copy(ogniKm = 20_000))
        assertSame(cambiata, cambiata.confermaIntervallo(olio, 2L))
        assertSame(garage, garage.confermaIntervallo(olio.copy(id = "sparita"), 2L))
    }

    @Test
    fun leCandeleConIlGplRestanoAlPiuCorto() {
        val candele = garage.riga(Lavoro.CANDELE)
        assertEquals(20_000, candele.ogniKm)
        val g = garage.confermaIntervallo(candele, 2L)
        assertEquals(80_000, g.scadenze("a", oggi).single { it.lavoro == Lavoro.CANDELE }.km)
    }

    @Test
    fun chiLoDiceBastaAConfermare() {
        val olio = garage.riga(Lavoro.OLIO_MOTORE)
        val g = ModuloVoce.di(olio).copy(fonte = Fonte.OFFICINA).applica(garage, "a", olio.id, 2L)
        val voce = g.riga(Lavoro.OLIO_MOTORE)
        assertFalse(voce.daConfermare)
        assertEquals(Fonte.OFFICINA to 15_000, voce.fonte to voce.ogniKm)
        val modulo = ModuloVoce.di(voce)
        assertEquals(modulo, ModuloVoce.leggi(modulo.salva()))
        assertNull(ModuloVoce.leggi(modulo.salva().take(4)).fonte)
        // Cambiare i dati dell'auto non tocca ciò che è confermato.
        val dopo = ModuloAuto.di(g, "a")!!.copy(cambio = Cambio.AUTOMATICO).applica(g, "a", oggi, 3L)
        assertEquals(voce, dopo.riga(Lavoro.OLIO_MOTORE))
    }

    @Test
    fun laFonteNonSiChiedeDoveNonServe() {
        for (lavoro in listOf(Lavoro.REVISIONE, Lavoro.SERBATOIO_GPL, Lavoro.BOMBOLE_METANO, Lavoro.GOMME_ESTIVE)) {
            assertFalse(ModuloVoce.chiedeFonte(lavoro.codice))
        }
        assertFalse(ModuloVoce.chiedeFonte(Lavoro.PERSONALE))
    }
}
