package dev.cantacar.modulo

import dev.cantacar.calcolo.Lavoro
import dev.cantacar.calcolo.Motivo
import dev.cantacar.calcolo.scadenze
import dev.cantacar.data.Carburante
import dev.cantacar.data.Garage
import dev.cantacar.data.Intervento
import dev.cantacar.data.OrigineIntervallo
import dev.cantacar.data.StatoIniziale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ModuloVoceTest {

    private val oggi = LocalDate.of(2026, 12, 30)
    private val garage = ModuloAuto(
        nome = "Panda", carburante = Carburante.BENZINA, km = "71400", immatricolazione = "14052019",
        gas = Gas.GPL, gasDiFabbrica = false, gasData = "10032024", gasKm = "45000", gomme = true,
        lavori = mapOf("candele" to UltimaVolta(Risposta.FATTO, km = "60000")),
    ).applica(Garage(), "a", oggi, 1L)

    private fun Garage.voce(tipo: String) = scadenze("a", oggi).single { it.voce.tipoLavoro == tipo }.voce

    @Test
    fun unIntervalloScrittoDallUtenteVinceESiPuoTornareIndietro() {
        val candele = garage.voce("candele")
        val g = ModuloVoce.di(candele).copy(ogniKm = "30000").applica(garage, "a", candele.id, 2L)
        val s = g.scadenze("a", oggi).single { it.lavoro == Lavoro.CANDELE }
        assertEquals(90_000, s.km)
        assertEquals(OrigineIntervallo.UTENTE, s.voce.origine)
        val tornato = g.con(g.voceGenerica(s.voce, oggi, 3L)!!)
        assertEquals(80_000, tornato.scadenze("a", oggi).single { it.lavoro == Lavoro.CANDELE }.km)
    }

    @Test
    fun salvareSenzaCambiareRestaGenerico() {
        for (tipo in listOf("olio_motore", "gomme_estive", "candele")) {
            val voce = garage.voce(tipo)
            assertSame(garage, ModuloVoce.di(voce).applica(garage, "a", voce.id, 2L))
        }
    }

    @Test
    fun laDistribuzioneConIlNumeroDellOfficina() {
        val voce = garage.voce("distribuzione")
        assertEquals(setOf(CampoVoce.INTERVALLO), ModuloVoce.di(voce).errori(voce.tipoLavoro).keys)
        val g = ModuloVoce(ogniKm = "120000", ogniMesi = "72").applica(garage, "a", voce.id, 2L)
        assertEquals(Motivo.NON_LO_SO, g.scadenze("a", oggi).single { it.voce.id == voce.id }.motivo)
        val mai = g.conStatoIniziale(voce, StatoIniziale.MAI_FATTO, 3L)
        assertEquals(120_000, mai.scadenze("a", oggi).single { it.voce.id == voce.id }.km)
    }

    @Test
    fun leGommeHannoSoloIlGiorno() {
        val voce = garage.voce("gomme_invernali")
        assertEquals(setOf(CampoVoce.DATA), ModuloVoce().errori(voce.tipoLavoro).keys)
        val g = ModuloVoce.di(voce).copy(data = "01112027").applica(garage, "a", voce.id, 2L)
        val nuova = g.voce("gomme_invernali")
        assertEquals(LocalDate.of(2027, 11, 1), nuova.scadenzaFissa)
        assertEquals(12, nuova.ogniMesi)
    }

    @Test
    fun unLavoroPersonale() {
        val modulo = ModuloVoce("Assicurazione", ogniMesi = "12", data = "15022027")
        assertTrue(modulo.errori(Lavoro.PERSONALE).isEmpty())
        assertEquals(setOf(CampoVoce.NOME, CampoVoce.INTERVALLO), ModuloVoce(ogniKm = "0").errori(Lavoro.PERSONALE).keys)
        assertEquals(setOf(CampoVoce.DATA), modulo.copy(data = "31022027").errori(Lavoro.PERSONALE).keys)
        val g = modulo.applica(garage, "a", "v", 2L)
        val s = g.scadenze("a", oggi).single { it.voce.id == "v" }
        assertEquals(LocalDate.of(2027, 2, 15), s.data)
        assertNull(g.voceGenerica(s.voce, oggi, 3L))
        assertEquals(modulo, ModuloVoce.leggi(ModuloVoce.di(s.voce).salva()))
    }

    @Test
    fun smettereDiSeguireValePerTuttiIModuli() {
        val candele = garage.voce("candele")
        val g = garage.segui(candele, false, 2L)
        assertTrue(g.scadenze("a", oggi).none { it.lavoro == Lavoro.CANDELE })
        assertEquals(listOf("candele"), g.nonSeguiti("a").map { it.tipoLavoro })
        val tornato = g.segui(candele, true, 3L)
        assertEquals(garage.scadenze("a", oggi).size, tornato.scadenze("a", oggi).size)
        assertTrue(tornato.nonSeguiti("a").isEmpty())
    }

    @Test
    fun iLavoriDiUnImpiantoToltoNonSiPossonoRiaccendere() {
        val senza = ModuloAuto.di(garage, "a")!!.copy(gas = Gas.NO).applica(garage, "a", oggi, 2L)
        assertTrue(senza.nonSeguiti("a").isEmpty())
        val candele = senza.voce("candele")
        val riacceso = senza.segui(candele, false, 3L).segui(candele, true, 4L)
        assertEquals(senza.scadenze("a", oggi).map { it.voci.size }, riacceso.scadenze("a", oggi).map { it.voci.size })
    }

    @Test
    fun unaDataSenzaRipetizioneRispettataChiedeQuellaNuova() {
        val g = ModuloVoce("Collaudo gancio", data = "31012027").applica(garage, "a", "v", 2L)
        fun dopo(fatto: String) = g.con(Intervento("i", "a", LocalDate.parse(fatto), voci = listOf("v")))
            .scadenze("a", oggi).single { it.voce.id == "v" }
        assertEquals(LocalDate.of(2027, 1, 31), dopo("2026-01-20").data)
        assertEquals(Motivo.SERVE_NUOVA_DATA, dopo("2026-12-29").motivo)
    }
}
