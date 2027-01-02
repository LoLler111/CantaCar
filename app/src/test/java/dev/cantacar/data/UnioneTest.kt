package dev.cantacar.data

import dev.cantacar.calcolo.scadenze
import dev.cantacar.modulo.Gas
import dev.cantacar.modulo.ModuloAuto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class UnioneTest {

    private val oggi = LocalDate.of(2026, 12, 30)

    private fun auto(id: String, adesso: Long = 100L, dentro: Garage = Garage()) = ModuloAuto(
        nome = id, carburante = Carburante.BENZINA, km = "71400", immatricolazione = "14052019",
        gas = Gas.GPL, gasDiFabbrica = false, gasData = "10032024", gasKm = "45000", gomme = false,
    ).applica(dentro, id, oggi, adesso)

    private fun lavoro(id: String, il: Long, nota: String? = null, auto: String = "a") =
        Intervento(id, auto, oggi, 71_400, descrizione = "Lampadina", nota = nota, updatedAt = il)

    /** Due telefoni che si scambiano i dati devono arrivare allo stesso risultato, in qualunque ordine. */
    private fun unisci(a: Garage, b: Garage): Garage {
        val file = Unione.unisci(a, b)
        assertEquals(file.ordinato(), Unione.unisci(b, a).ordinato())
        assertEquals("rileggere il file non cambia niente", file, Unione.unisci(file, file))
        assertEquals(file.ordinato(), Unione.unisci(b, file).ordinato())
        return file
    }

    @Test
    fun arrivaTuttoDaEntrambeLeParti() {
        val base = auto("a")
        val g = unisci(base.con(lavoro("i1", 200)), auto("b", dentro = base).conKm("a", 71_500, oggi, 300))
        assertEquals(setOf("a", "b"), g.auto.map { it.id }.toSet())
        assertEquals(listOf("i1"), g.interventi.map { it.id })
        assertEquals(71_500, g.ultimaLettura("a")?.km)
        assertEquals(base.scadenze("a", oggi).size, g.scadenze("a", oggi).size)
    }

    @Test
    fun vinceLaModificaPiuRecenteEAParitaIlTelefono() {
        val a = auto("a").con(lavoro("i1", 200, "vecchia")).con(lavoro("i2", 300, "mia"))
        val b = auto("a").con(lavoro("i1", 250, "nuova")).con(lavoro("i2", 300, "sua"))
        val note = Unione.unisci(a, b).interventi.associate { it.id to it.nota }
        assertEquals(mapOf("i1" to "nuova", "i2" to "mia"), note)
    }

    @Test
    fun unEliminazioneArrivaMaNonCancellaUnaModificaSuccessiva() {
        val con = auto("a").con(lavoro("i1", 200)).con(lavoro("i2", 200))
        val a = con.senzaIntervento("i1", 300).senzaIntervento("i2", 300)
        val g = unisci(a, con.con(lavoro("i2", 400, "corretta")))
        assertEquals(listOf("corretta"), g.interventi.map { it.nota })
        assertEquals(setOf("i1"), g.eliminati.keys)
    }

    @Test
    fun lAutoEliminataSparisceConTuttoIlResto() {
        val due = auto("b", dentro = auto("a"))
        val g = unisci(due.eliminaPerSempre("a", 500), due)
        assertEquals(listOf("b"), g.auto.map { it.id })
        assertEquals(due.parti().filter { it.first == "b" }.toSet(), g.parti().toSet())
        assertEquals(mapOf("a" to 500L), g.eliminati)
    }

    @Test
    fun lAutoEliminataRestaSeSullAltroSiESegnatoQualcosaDopo() {
        val base = auto("a").con(lavoro("i0", 150))
        val g = unisci(base.eliminaPerSempre("a", 500), base.con(lavoro("i1", 600)))
        assertEquals(listOf("i0", "i1"), g.interventi.map { it.id })
        assertTrue(g.eliminati.isEmpty())
        assertEquals(base.scadenze("a", oggi).size, g.scadenze("a", oggi).size)
    }

    @Test
    fun ilCestinoEIlRipristinoSiSincronizzano() {
        val base = auto("a")
        val cestinata = unisci(base.cestina("a", 200), base)
        assertEquals(listOf("a"), cestinata.cestino.map { it.id })
        assertEquals(listOf("a"), unisci(cestinata.togliDalCestino("a", 300), cestinata).attive.map { it.id })
    }

    @Test
    fun lImpiantoToltoSpegneISuoiLavoriAncheSeLAltroLiHaCambiati() {
        val base = auto("a")
        val senza = ModuloAuto.di(base, "a")!!.copy(gas = Gas.NO).applica(base, "a", oggi, 300)
        val filtri = base.voci.first { it.tipoLavoro == "filtri_gpl" }
        val altro = base.con(filtri.copy(ogniKm = 20_000, updatedAt = 400))
        val g = unisci(senza, altro)
        assertFalse(g.voci.single { it.id == filtri.id }.attiva)
        assertTrue(g.scadenze("a", oggi).none { it.voce.id == filtri.id })
        // Il file si rilegge uguale, senza perdite.
        val letto = Copia.leggi(Copia.scrivi(g, 1L))!!
        assertEquals(0, letto.perdite)
        assertEquals(g.ordinato(), letto.garage.ordinato())
    }

    @Test
    fun ilComponentePrincipaleSegueLAuto() {
        val base = auto("a")
        val nuova = base.auto.single().copy(immatricolazione = LocalDate.of(2020, 1, 1), updatedAt = 200)
        assertEquals(LocalDate.of(2020, 1, 1), unisci(base, base.conAuto(nuova)).componenti.single { it.id == "a-auto" }.dataInizio)
    }
}
