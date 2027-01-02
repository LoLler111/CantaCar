package dev.cantacar.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.time.LocalDate

/** Due telefoni e un file in comune, senza Android. */
class ScambioTest {

    @get:Rule
    val cartella = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO)

    @After
    fun chiudi() = scope.cancel()

    private var contenuto = ByteArray(0)
    private var scritture = 0

    /** Il file visto da un telefono. */
    private inner class Vista : FileCondiviso {
        var assente = false
        var cadeAMeta = false
        override var scritturaInterrotta = false

        override fun leggi() = if (assente) throw IOException("senza rete") else contenuto

        override fun scrivi(dati: ByteArray) {
            scritture++
            if (cadeAMeta) {
                contenuto = dati.copyOf(dati.size / 3)
                throw IOException("caduta la linea")
            }
            contenuto = dati
        }
    }

    private inner class Telefono(nome: String) {
        val repository = File(cartella.root, nome).let { f ->
            GarageRepository(
                GarageFile(f, object : FileAtomico {
                    override fun leggi() = f.readBytes()
                    override fun scrivi(dati: ByteArray) = f.writeBytes(dati)
                }),
                scope,
            )
        }
        val vista = Vista()
        val scambio = Scambio(repository) { 1L }

        fun cambia(come: (Garage) -> Garage) = runBlocking { repository.modifica(come) }
        fun sincronizza() = runBlocking { scambio.esegui(vista) }
        val dati get() = runBlocking { repository.modifica { it } }.ordinato()
    }

    private fun Garage.conAutoNuova(id: String) = conAuto(Auto(id, id, Carburante.BENZINA, updatedAt = 10))
    private fun lavoro(id: String, il: Long) = Intervento(id, "a", LocalDate.of(2026, 12, 30), descrizione = "x", updatedAt = il)

    @Test
    fun dueTelefoniArrivanoAgliStessiDati() {
        val uno = Telefono("uno")
        val due = Telefono("due")
        uno.cambia { it.conAutoNuova("a").con(lavoro("i1", 20)) }
        due.cambia { it.conAutoNuova("b") }
        listOf(uno, due, uno).forEach { assertNull(it.sincronizza()) }
        assertEquals(uno.dati, due.dati)
        assertEquals(2, uno.dati.auto.size)

        due.cambia { it.senzaIntervento("i1", 30).con(lavoro("i2", 30)) }
        listOf(due, uno).forEach { assertNull(it.sincronizza()) }
        assertEquals(listOf("i2"), uno.dati.interventi.map { it.id })
        assertEquals(uno.dati, due.dati)
        assertEquals(uno.dati, uno.scambio.allineato)
    }

    @Test
    fun ilFileSiRiscriveSoloSeCambia() {
        val uno = Telefono("uno")
        uno.cambia { it.conAutoNuova("a") }
        uno.sincronizza()
        uno.sincronizza()
        assertEquals(1, scritture)
    }

    @Test
    fun unFileDiAltriNonSiToccaMai() {
        val uno = Telefono("uno")
        uno.cambia { it.conAutoNuova("a") }
        for (testo in listOf("la mia tesi", """{"auto":[]}""")) {
            contenuto = testo.toByteArray()
            assertEquals(Problema.NON_VALIDO, uno.sincronizza())
            assertArrayEquals(testo.toByteArray(), contenuto)
        }
        assertEquals(0, scritture)
    }

    @Test
    fun senzaReteNonSiPerdeNiente() {
        val uno = Telefono("uno")
        uno.cambia { it.conAutoNuova("a") }
        uno.vista.assente = true
        val prima = uno.dati
        assertEquals(Problema.NON_RAGGIUNGIBILE, uno.sincronizza())
        assertEquals(prima, uno.dati)
        uno.vista.assente = false
        assertNull(uno.sincronizza())
    }

    @Test
    fun unaScritturaInterrottaSiRipara() {
        val uno = Telefono("uno")
        val due = Telefono("due")
        uno.cambia { it.conAutoNuova("a") }
        uno.sincronizza()
        due.sincronizza()
        uno.cambia { it.con(lavoro("i1", 20)) }
        uno.vista.cadeAMeta = true
        assertEquals(Problema.NON_RAGGIUNGIBILE, uno.sincronizza())
        // L'altro telefono vede un file rovinato e non lo tocca.
        assertEquals(Problema.NON_VALIDO, due.sincronizza())
        assertEquals(1, due.dati.auto.size)
        // Chi lo stava scrivendo lo rimette a posto.
        uno.vista.cadeAMeta = false
        assertNull(uno.sincronizza())
        assertTrue(!uno.vista.scritturaInterrotta)
        assertNull(due.sincronizza())
        assertEquals(uno.dati, due.dati)
    }

    @Test
    fun unFileDiUnAppPiuNuovaNonSiRiscrive() {
        val uno = Telefono("uno")
        uno.cambia { it.conAutoNuova("a") }
        val testo = GarageJson.encode(Garage()).replace("\"version\":1", "\"version\":2")
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { it.putNextEntry(java.util.zip.ZipEntry("cantacar.json")); it.write(testo.toByteArray()) }
        contenuto = out.toByteArray()
        assertEquals(Problema.APP_VECCHIA, uno.sincronizza())
        assertEquals(0, scritture)
    }
}
