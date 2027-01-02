package dev.cantacar.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Ogni versione deve leggere i dati di tutte le precedenti, perché gli aggiornamenti si possono
 * saltare. I file in `compat/` sono scritti come li salva la versione indicata nel nome: quando il
 * formato cambia se ne aggiunge uno nuovo e non se ne toglie mai.
 */
class CompatibilitaTest {

    private fun file(nome: String): String =
        requireNotNull(javaClass.getResource("/compat/$nome")) { "Manca il file $nome" }.readText()

    @Test
    fun leggeLaVersione010() {
        val letto = GarageJson.decode(file("v0.1.0-garage.json"))
        assertEquals(0, letto.perdite)
        assertEquals(1, letto.version)
        assertEquals(Esempi.garage, letto.garage)
    }

    @Test
    fun leggeLaVersione020() {
        val letto = GarageJson.decode(file("v0.2.0-garage.json"))
        assertEquals(0, letto.perdite)
        assertEquals(Esempi.garage020, letto.garage)
        assertEquals(letto.garage, GarageJson.decode(GarageJson.encode(letto.garage)).garage)
    }
}
