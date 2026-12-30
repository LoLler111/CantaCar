package dev.cantacar.modulo

import dev.cantacar.calcolo.Lavoro
import dev.cantacar.calcolo.Motivo
import dev.cantacar.calcolo.Stato
import dev.cantacar.calcolo.scadenze
import dev.cantacar.data.Cambio
import dev.cantacar.data.Carburante
import dev.cantacar.data.Componente
import dev.cantacar.data.Garage
import dev.cantacar.data.OrigineIntervallo
import dev.cantacar.data.TipoComponente
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ModuloAutoTest {

    private val oggi = LocalDate.of(2026, 12, 30)

    /** La Panda dei mockup: benzina, GPL montato dopo, gomme stagionali. */
    private val panda = ModuloAuto(
        nome = " Panda ", carburante = Carburante.BENZINA, km = "71400", immatricolazione = "14052019", kmAnnui = "9000",
        gas = Gas.GPL, gasDiFabbrica = false, gasData = "10032024", gasKm = "45000", gomme = true,
        lavori = mapOf(
            "olio_motore" to UltimaVolta(Risposta.FATTO, "20012026", "62800"),
            "filtro_abitacolo" to UltimaVolta(Risposta.FATTO, "20012026", "62800"),
            "candele" to UltimaVolta(Risposta.FATTO, km = "48000"),
            "filtro_aria" to UltimaVolta(Risposta.MAI_FATTO),
        ),
    )

    private fun ModuloAuto.crea() = applica(Garage(), "a", oggi, 1L)
    private fun Garage.lavori() = voci.filter { it.attiva }.map { it.tipoLavoro }.toSet()

    @Test
    fun creaLAutoConIlPiano() {
        val g = panda.crea()
        assertEquals("Panda", g.auto.single().nome)
        assertEquals(71_400, g.letture.single().km)
        assertEquals(oggi, g.letture.single().data)
        val gpl = g.componenti.single { it.tipo == TipoComponente.GPL }
        assertEquals(LocalDate.of(2024, 3, 10) to 45_000, gpl.dataInizio to gpl.kmInizio)

        val scadenze = g.scadenze("a", oggi).associateBy { it.lavoro }
        assertEquals(Stato.SCADUTO, scadenze.getValue(Lavoro.CANDELE).stato)
        assertEquals(-3_400, scadenze.getValue(Lavoro.CANDELE).kmMancanti)
        assertEquals(LocalDate.of(2027, 1, 20), scadenze.getValue(Lavoro.OLIO_MOTORE).data)
        assertEquals(30_000, scadenze.getValue(Lavoro.FILTRO_ARIA).km)
        assertEquals(LocalDate.of(2034, 3, 10), scadenze.getValue(Lavoro.SERBATOIO_GPL).data)
        assertEquals(LocalDate.of(2027, 5, 15), scadenze.getValue(Lavoro.GOMME_ESTIVE).data)
        assertEquals(Motivo.NON_LO_SO, scadenze.getValue(Lavoro.LIQUIDO_FRENI).motivo)
    }

    @Test
    fun lavoriDelloStessoGiornoSonoUnSoloIntervento() {
        val g = panda.crea()
        assertEquals(2, g.interventi.size)
        assertEquals(2, g.interventi.single { it.km == 62_800 }.voci.size)
        // Le candele chiudono sia la voce della benzina sia quella del GPL.
        assertEquals(2, g.interventi.single { it.km == 48_000 }.voci.size)
    }

    @Test
    fun siPuoSaltareTutto() {
        val g = ModuloAuto("Yaris", Carburante.IBRIDA, km = "10", gas = Gas.NO, gomme = false).crea()
        assertTrue(g.interventi.isEmpty())
        assertTrue(g.scadenze("a", oggi).all { it.stato == Stato.DA_VERIFICARE })
    }

    @Test
    fun siChiedeSoloQuelloCheNonSiSa() {
        val chiesti = panda.lavoriDaChiedere(oggi)
        assertTrue(Lavoro.REVISIONE in chiesti)
        assertEquals(1, chiesti.count { it == Lavoro.CANDELE })
        for (noto in listOf(Lavoro.SERBATOIO_GPL, Lavoro.GOMME_ESTIVE, Lavoro.GOMME_INVERNALI)) assertFalse(noto in chiesti)
        // Auto con meno di 4 anni: la revisione non si è mai fatta.
        assertFalse(Lavoro.REVISIONE in panda.copy(immatricolazione = "14052024").lavoriDaChiedere(oggi))
        // Impianto con più di 10 anni: il serbatoio va chiesto.
        assertTrue(Lavoro.SERBATOIO_GPL in panda.copy(gasData = "10032014").lavoriDaChiedere(oggi))
        assertFalse(Lavoro.BOMBOLE_METANO in panda.copy(gas = Gas.METANO).lavoriDaChiedere(oggi))
    }

    @Test
    fun leRisposteDiLavoriSparitiSiIgnorano() {
        // Risponde sulle candele, poi torna indietro e sceglie diesel.
        val g = panda.copy(carburante = Carburante.DIESEL, gas = Gas.NO).crea()
        assertEquals(listOf(62_800), g.interventi.map { it.km })
    }

    @Test
    fun impiantoDiFabbricaParteDallImmatricolazione() {
        val g = panda.copy(gasDiFabbrica = true).crea()
        val gpl = g.componenti.single { it.tipo == TipoComponente.GPL }
        assertEquals(LocalDate.of(2019, 5, 14) to 0, gpl.dataInizio to gpl.kmInizio)
        // Corretta la data dell'auto, l'impianto la segue.
        val corretta = ModuloAuto.di(g, "a")!!.copy(immatricolazione = "01062019").applica(g, "a", oggi, 2L)
        assertEquals(LocalDate.of(2019, 6, 1), corretta.componenti.single { it.tipo == TipoComponente.GPL }.dataInizio)
    }

    @Test
    fun metanoConLaDataDelCartellino() {
        val g = panda.copy(gas = Gas.METANO, bombole = "31032028").crea()
        val voce = g.voci.single { it.tipoLavoro == "bombole_metano" }
        assertEquals(LocalDate.of(2028, 3, 31), voce.scadenzaFissa)
        assertEquals(OrigineIntervallo.UTENTE, voce.origine)
        assertEquals("31032028", ModuloAuto.di(g, "a")!!.bombole)
    }

    @Test
    fun unElettricaNonHaImpiantiAGas() {
        val g = panda.copy(carburante = Carburante.ELETTRICA).crea()
        assertEquals(1, g.componenti.size)
        assertTrue(ModuloAuto(carburante = Carburante.ELETTRICA, gomme = false).errori(Passo.USO, oggi).isEmpty())
    }

    // --- Modifica ---

    @Test
    fun salvareSenzaCambiareNienteNonToccaIDati() {
        for (modulo in listOf(panda, panda.copy(gas = Gas.METANO, bombole = "31032028"), panda.copy(gas = Gas.NO, gomme = false))) {
            val g = modulo.crea()
            assertEquals(g, ModuloAuto.di(g, "a")!!.applica(g, "a", oggi, 2L))
        }
    }

    @Test
    fun cambiareCarburanteCambiaSoloILavoriDiversi() {
        val g = panda.copy(gas = Gas.NO).crea()
        val spento = g.con(g.voci.first { it.tipoLavoro == "filtro_abitacolo" }.copy(attiva = false))
        val diesel = ModuloAuto.di(spento, "a")!!.copy(carburante = Carburante.DIESEL).applica(spento, "a", oggi, 2L)
        assertEquals(spento.lavori() - "candele" + "filtro_gasolio", diesel.lavori())
        assertEquals(spento.interventi, diesel.interventi)
        // Tornando indietro si riaccende la stessa voce, con il suo storico; quella spenta a mano resta spenta.
        val ritorno = ModuloAuto.di(diesel, "a")!!.copy(carburante = Carburante.BENZINA).applica(diesel, "a", oggi, 3L)
        assertEquals(spento.lavori(), ritorno.lavori())
        assertEquals(spento.voci.single { it.tipoLavoro == "candele" }.id, ritorno.voci.single { it.tipoLavoro == "candele" }.id)
    }

    @Test
    fun ilGplSiPuoAggiungereETogliereDopo() {
        val senza = panda.copy(gas = Gas.NO).crea()
        val con = ModuloAuto.di(senza, "a")!!
            .copy(gas = Gas.GPL, gasDiFabbrica = false, gasData = "10102026", gasKm = "69000").applica(senza, "a", oggi, 2L)
        assertTrue("filtri_gpl" in con.lavori())
        val tolto = ModuloAuto.di(con, "a")!!.copy(gas = Gas.NO).applica(con, "a", oggi, 3L)
        assertEquals(senza.lavori(), tolto.lavori())
        assertEquals(1, tolto.componenti.size)
        assertEquals(1, tolto.eliminati.size)
    }

    @Test
    fun leGommeSiSpengonoESiRiaccendonoDallaProssimaStagione() {
        val con = panda.crea()
        val senza = ModuloAuto.di(con, "a")!!.copy(gomme = false).applica(con, "a", oggi, 2L)
        assertFalse("gomme_estive" in senza.lavori())
        val dopoAnni = ModuloAuto.di(senza, "a")!!.copy(gomme = true).applica(senza, "a", LocalDate.of(2030, 6, 1), 3L)
        assertEquals(LocalDate.of(2031, 5, 15), dopoAnni.voci.single { it.tipoLavoro == "gomme_estive" }.scadenzaFissa)
        assertEquals(con.voci.size, dopoAnni.voci.size)
    }

    @Test
    fun unAutoSenzaPianoLoRiceveAllaPrimaModifica() {
        val nuda = panda.crea().let { it.copy(voci = emptyList(), componenti = it.componenti.filter { c -> c.tipo == TipoComponente.AUTO }) }
            .con(Componente("g", "a", TipoComponente.GPL, dataInizio = LocalDate.of(2024, 3, 10), kmInizio = 45_000))
        val g = ModuloAuto.di(nuda, "a")!!.applica(nuda, "a", oggi, 2L)
        assertTrue(g.lavori().containsAll(listOf("olio_motore", "filtri_gpl")))
    }

    @Test
    fun unAltraAutoNonSiTocca() {
        val due = panda.applica(panda.crea(), "b", oggi, 1L)
        val dopo = ModuloAuto.di(due, "b")!!.copy(carburante = Carburante.DIESEL, gas = Gas.NO, gomme = false).applica(due, "b", oggi, 2L)
        assertEquals(due.scadenze("a", oggi), dopo.scadenze("a", oggi))
        assertEquals(due.voci.filter { it.autoId == "a" }, dopo.voci.filter { it.autoId == "a" })
    }

    // --- Controlli ---

    @Test
    fun bastanoNomeCarburanteEKm() {
        assertEquals(setOf(Campo.NOME, Campo.CARBURANTE, Campo.KM), ModuloAuto().errori(Passo.DATI, oggi).keys)
        val minimo = ModuloAuto(nome = "Panda", carburante = Carburante.BENZINA, km = "0")
        assertTrue(minimo.errori(Passo.DATI, oggi).isEmpty())
        // Modificando, i km non si chiedono.
        assertTrue(minimo.copy(km = "").errori(Passo.DATI, oggi, kmAttuali = 10).isEmpty())
    }

    @Test
    fun dateImpossibili() {
        fun errore(data: String) = panda.copy(immatricolazione = data).errori(Passo.DATI, oggi)[Campo.IMMATRICOLAZIONE]
        assertNull(errore(""))
        assertNull(errore("29022020"))
        for (sbagliata in listOf("1405", "31022019", "00012019", "14051019")) assertEquals(Errore.DATA_NON_VALIDA, errore(sbagliata))
        assertEquals(Errore.DATA_FUTURA, errore("31122026"))
    }

    @Test
    fun controlliSullImpianto() {
        assertEquals(setOf(Campo.GAS, Campo.GOMME), ModuloAuto(carburante = Carburante.BENZINA).errori(Passo.USO, oggi).keys)
        assertEquals(setOf(Campo.GAS_QUANDO), panda.copy(gasDiFabbrica = null).errori(Passo.USO, oggi).keys)
        assertTrue(panda.copy(gasKm = "", gasData = "").errori(Passo.USO, oggi).isEmpty())
        val sbagliato = panda.copy(gasData = "10032018", gasKm = "80000").errori(Passo.USO, oggi)
        assertEquals(mapOf(Campo.GAS_DATA to Errore.PRIMA_DELL_IMMATRICOLAZIONE, Campo.GAS_KM to Errore.PIU_DEI_KM_ATTUALI), sbagliato)
        assertTrue(panda.copy(km = "", gasKm = "80000").errori(Passo.USO, oggi, kmAttuali = 90_000).isEmpty())
    }

    @Test
    fun controlliSugliUltimiLavori() {
        fun errore(volta: UltimaVolta) = panda.copy(lavori = mapOf("olio_motore" to volta)).errore(Lavoro.OLIO_MOTORE, oggi)
        assertNull(errore(UltimaVolta()))
        assertNull(errore(UltimaVolta(Risposta.MAI_FATTO, data = "99")))
        assertNull(errore(UltimaVolta(Risposta.FATTO, km = "71400")))
        assertEquals(Errore.SERVE_DATA_O_KM, errore(UltimaVolta(Risposta.FATTO)))
        assertEquals(Errore.PIU_DEI_KM_ATTUALI, errore(UltimaVolta(Risposta.FATTO, km = "71401")))
        assertEquals(Errore.DATA_FUTURA, errore(UltimaVolta(Risposta.FATTO, data = "20012027")))
    }

    @Test
    fun telaiETargheInsoliti() {
        assertFalse(ModuloAuto.telaioInsolito(""))
        assertFalse(ModuloAuto.telaioInsolito("ZFA00000000000000"))
        assertTrue(ModuloAuto.telaioInsolito("ZFA0000000000000"))
        assertTrue(ModuloAuto.telaioInsolito("ZFAO0000000000000"))
        assertFalse(ModuloAuto.targaInsolita("ZZ999ZZ"))
        assertTrue(ModuloAuto.targaInsolita("MI1A2345"))
    }

    @Test
    fun ilModuloSiRitrovaComEra() {
        for (modulo in listOf(ModuloAuto(), panda, panda.copy(cambio = Cambio.AUTOMATICO, gas = Gas.METANO, gomme = null, gasDiFabbrica = null))) {
            assertEquals(modulo, ModuloAuto.leggi(modulo.salva()))
        }
    }
}
