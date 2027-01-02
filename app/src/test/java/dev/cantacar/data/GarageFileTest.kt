package dev.cantacar.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** Salvataggio su disco e repository, con un file normale al posto di `AtomicFile` (solo su Android). */
class GarageFileTest {

    @get:Rule
    val cartella = TemporaryFolder()

    private lateinit var file: File
    private var guasto = false

    private fun apri() = GarageFile(
        file,
        object : FileAtomico {
            override fun leggi() = file.readBytes()
            override fun scrivi(dati: ByteArray) {
                if (guasto) throw IOException("disco pieno")
                file.writeBytes(dati)
            }
        },
    )

    @Before
    fun prepara() {
        file = File(cartella.root, "garage.json")
    }

    private fun daParte(tipo: String) = cartella.root.listFiles().orEmpty().filter { it.name.startsWith("garage.json.$tipo-") }

    @Test
    fun alPrimoAvvioEVuoto() {
        assertEquals(Garage(), apri().leggi())
    }

    @Test
    fun salvaERilegge() {
        apri().scrivi(Esempi.garage)
        assertEquals(Esempi.garage, apri().leggi())
        assertEquals(listOf("garage.json"), cartella.root.list()?.toList())
    }

    @Test
    fun unFileIlleggibileSiMetteDaParte() {
        file.writeText("{rotto")
        assertEquals(Garage(), apri().leggi())
        assertFalse(file.exists())
        assertEquals("{rotto", daParte("illeggibile").single().readText())
    }

    @Test
    fun diUnFileLettoInParteRestaUnaSolaCopia() {
        val testo = """{"version":1,"auto":[{"id":"a","nome":"Panda","carburante":"benzina"},{"nome":"senza id"}]}"""
        file.writeText(testo)
        repeat(3) { assertEquals(1, apri().leggi().auto.size) }
        assertEquals(testo, daParte("parziale").single().readText())
        assertTrue(file.exists())
    }

    @Test
    fun unFileDiUnaVersioneFuturaSiCopiaPrimaDiRiscriverlo() {
        file.writeText("""{"version":2,"auto":[]}""")
        apri().leggi()
        assertEquals(1, daParte("parziale").size)
    }

    @Test
    fun ilRepositorySalvaTutteLeModificheContemporanee() = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default)
        val repository = GarageRepository(apri(), scope)
        List(50) { n ->
            scope.launch { repository.modifica { it.conAuto(Auto("a$n", "Auto $n", Carburante.BENZINA)) } }
        }.joinAll()
        assertEquals(50, repository.garage.value?.auto?.size)
        assertEquals(repository.garage.value, apri().leggi())
        scope.cancel()
    }

    @Test
    fun seIlSalvataggioFallisceIDatiNonCambiano() = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default)
        apri().scrivi(Esempi.garage)
        val repository = GarageRepository(apri(), scope)
        repository.garage.first { it != null }
        guasto = true
        assertThrows(IOException::class.java) {
            runBlocking { repository.modifica { it.copy(auto = emptyList()) } }
        }
        assertEquals(Esempi.garage, repository.garage.value)
        assertEquals(Esempi.garage, apri().leggi())
        scope.cancel()
    }
}
