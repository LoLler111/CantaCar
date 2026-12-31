package dev.cantacar.data

import dev.cantacar.modulo.Gas
import dev.cantacar.modulo.ModuloAuto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CopiaTest {

    private val oggi = LocalDate.of(2026, 12, 30)

    private fun auto(id: String, adesso: Long = 100L, dentro: Garage = Garage()) = ModuloAuto(
        nome = id, carburante = Carburante.BENZINA, km = "71400", immatricolazione = "14052019",
        gas = Gas.GPL, gasDiFabbrica = false, gasData = "10032024", gasKm = "45000", gomme = false,
    ).applica(dentro, id, oggi, adesso)

    private fun lavoro(id: String, il: Long, nota: String? = null) = Intervento(id, "a", oggi, 71_400, descrizione = "Lampadina", nota = nota, updatedAt = il)

    private fun zip(nome: String, testo: String) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { it.putNextEntry(ZipEntry(nome)); it.write(testo.toByteArray()) }
    }.toByteArray()

    // --- Il file ---

    @Test
    fun siRileggeUguale() {
        val letta = Copia.leggi(Copia.scrivi(Esempi.garage, 77L))!!
        assertEquals(Esempi.garage, letta.garage)
        assertEquals(77L, letta.salvataIl)
        assertEquals(0, letta.perdite)
        assertEquals(false, letta.piuNuova)
    }

    @Test
    fun unFileDiAltriNonSiLegge() {
        val buona = Copia.scrivi(Esempi.garage, 1L)
        assertNull(Copia.leggi(ByteArray(0)))
        assertNull(Copia.leggi("ciao".toByteArray()))
        assertNull(Copia.leggi(zip("cantacard.json", """{"cards":[]}""")))
        assertNull(Copia.leggi(zip("cantacar.json", """{"cards":[]}""")))
        assertNull(Copia.leggi(zip("cantacar.json", "rotto")))
        assertNull(Copia.leggi(buona.copyOf(buona.size / 3)))
        assertTrue(Copia.leggi(zip("cantacar.json", """{"version":2,"auto":[]}"""))!!.piuNuova)
    }

    @Test
    fun laCopiaNonComprendeIlCestino() {
        val g = auto("b", dentro = auto("a")).cestina("a", 200).senzaCestino()
        assertEquals(setOf("b"), (g.auto.map { it.id } + g.parti().map { it.first }).toSet())
    }

    // --- Ripristino ---

    @Test
    fun suUnTelefonoVuotoTornaTutto() {
        val copia = auto("a").con(lavoro("i1", 200))
        for (modo in Ripristino.entries) {
            val g = Garage().conCopia(copia, modo, 1_000)
            assertEquals(copia.parti().size, g.parti().size)
            assertEquals(1_000L, g.ultimaModifica)
            assertEquals(1, g.modificheDopo(0))
        }
    }

    @Test
    fun aggiungereCompletaSenzaTornareIndietro() {
        val copia = auto("b", dentro = auto("a").con(lavoro("i1", 200, "vecchia")).con(lavoro("i2", 200)))
        // Dopo la copia: i1 corretto, i2 eliminato, i3 nuovo, l'auto b eliminata.
        val ora = copia.con(lavoro("i1", 300, "corretta")).senzaIntervento("i2", 300).con(lavoro("i3", 300)).eliminaPerSempre("b", 300)
        val g = ora.conCopia(copia, Ripristino.AGGIUNGI, 1_000)
        assertEquals(setOf("a", "b"), g.auto.map { it.id }.toSet())
        assertEquals(mapOf("i1" to "corretta", "i3" to null), g.interventi.associate { it.id to it.nota })
        assertEquals(copia.voci.size, g.voci.size)
        // L'altro telefono, che aveva ricevuto l'eliminazione, riprende l'auto.
        assertEquals(g.ordinato(), Unione.unisci(ora, g).ordinato())
    }

    @Test
    fun aggiungereRiprendeUnAutoDalCestinoConCioCheHaInPiu() {
        val copia = auto("a")
        val ora = copia.con(lavoro("i1", 200)).cestina("a", 300)
        val g = ora.conCopia(copia, Ripristino.AGGIUNGI, 1_000)
        assertEquals(listOf("a"), g.attive.map { it.id })
        assertEquals(listOf("i1"), g.interventi.map { it.id })
    }

    @Test
    fun aggiungereNonToglieUnImpiantoRimessoDopo() {
        val con = auto("a")
        val senza = ModuloAuto.di(con, "a")!!.copy(gas = Gas.NO).applica(con, "a", oggi, 200)
        // Il telefono ha ancora l'impianto che nella copia non c'è più.
        val g = con.conCopia(senza, Ripristino.AGGIUNGI, 1_000)
        assertTrue(g.componenti.any { it.tipo == TipoComponente.GPL })
    }

    @Test
    fun sostituireLasciaSoloLaCopiaAncheDopoLaSincronizzazione() {
        val copia = auto("a").con(lavoro("i1", 200, "vecchia"))
        val ora = auto("c", 300, copia.con(lavoro("i1", 300, "corretta")).con(lavoro("i3", 300)))
        val g = ora.conCopia(copia, Ripristino.SOSTITUISCI, 1_000)
        assertEquals(listOf("a"), g.auto.map { it.id })
        assertEquals(listOf("vecchia"), g.interventi.map { it.nota })
        // Il file di sincronizzazione ha ancora i dati di prima: non devono tornare.
        assertEquals(g.ordinato(), Unione.unisci(g, ora).ordinato())
        assertEquals(g.ordinato(), Unione.unisci(ora, g).ordinato())
    }

    @Test
    fun conLOrologioIndietroIlRipristinoVinceLoStesso() {
        val copia = auto("a", 5_000)
        val ora = copia.eliminaPerSempre("a", 6_000)
        assertEquals(listOf("a"), Unione.unisci(ora, ora.conCopia(copia, Ripristino.AGGIUNGI, 10)).auto.map { it.id })
    }

    @Test
    fun iLavoriDiUnImpiantoToltoRestanoAncheDopoIlRipristino() {
        val con = auto("a")
        val senza = ModuloAuto.di(con, "a")!!.copy(gas = Gas.NO).applica(con, "a", oggi, 200)
        for (modo in Ripristino.entries) {
            val g = Garage().conCopia(Copia.leggi(Copia.scrivi(senza, 1L))!!.garage, modo, 1_000)
            assertEquals(senza.voci.size, g.voci.size)
            assertEquals(0, Copia.leggi(Copia.scrivi(g, 1L))!!.perdite)
        }
    }

    @Test
    fun dopoIlRipristinoSiSaSeETuttoNellaCopia() {
        val copia = auto("a").con(lavoro("i1", 200))
        val letta = Copia.leggi(Copia.scrivi(copia, 1L))!!.garage
        // Auto finita nel cestino e rimessa dalla copia: niente da salvare.
        val rimessa = copia.cestina("a", 300).conCopia(letta, Ripristino.AGGIUNGI, 400)
        assertTrue(rimessa.giaIn(letta))
        assertTrue(auto("b").conCopia(letta, Ripristino.SOSTITUISCI, 400).giaIn(letta))
        // Con qualcosa in più sul telefono la copia non basta.
        assertFalse(copia.con(lavoro("i2", 300)).conCopia(letta, Ripristino.AGGIUNGI, 400).giaIn(letta))
        assertFalse(auto("b").conCopia(letta, Ripristino.AGGIUNGI, 400).giaIn(letta))
    }

    // --- Modifiche non salvate ---

    @Test
    fun leModificheSiContanoPerAzione() {
        val g = auto("a", 100)
        assertEquals(1, g.modificheDopo(0))
        assertEquals(0, g.modificheDopo(g.ultimaModifica))
        val dopo = g.conKm("a", 71_500, oggi, 200).con(lavoro("i1", 300)).senzaIntervento("i1", 400)
        assertEquals(2, dopo.modificheDopo(100))
        assertEquals(0, Garage().modificheDopo(0))
        assertNotNull(dopo)
    }
}
