package dev.cantacar.data

import dev.cantacar.calcolo.scadenze
import dev.cantacar.modulo.Gas
import dev.cantacar.modulo.ModuloAuto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AzioniTest {

    private val oggi = LocalDate.of(2026, 12, 30)
    private val giorno = 24L * 60 * 60 * 1000

    private fun garage(vararg id: String) = id.fold(Garage()) { g, i ->
        ModuloAuto(
            nome = i, carburante = Carburante.BENZINA, km = "71400", immatricolazione = "14052019",
            gas = Gas.GPL, gasDiFabbrica = false, gasData = "10032024", gasKm = "45000", gomme = false,
        ).applica(g, i, LocalDate.of(2026, 12, 28), 1L)
    }

    @Test
    fun iKmDelloStessoGiornoSiCorreggono() {
        val uno = garage("a").conKm("a", 714_500, oggi, 2L)
        val due = uno.conKm("a", 71_450, oggi, 3L)
        assertEquals(listOf(71_400, 71_450), due.lettureDi("a").map { it.km })
        assertEquals(uno.letture.last().id, due.letture.last().id)
    }

    @Test
    fun unNumeroPiuBassoSiSegnalaMaNonContraSeStesso() {
        val foto = garage("a").conKm("a", 71_500, oggi, 2L, OrigineLettura.FOTO)
        assertEquals(OrigineLettura.FOTO, foto.ultimaLettura("a")?.origine)
        assertEquals(foto.letture.size, foto.conKm("a", 71_510, oggi, 3L).letture.size)
        assertNull(foto.contrastoOggi("a", 71_450, oggi))
        val g = garage("a").conKm("a", 714_500, oggi, 2L)
        assertNull(g.contrastoOggi("a", 71_450, oggi))
        assertEquals(71_400, g.contrastoOggi("a", 7_150, oggi)?.km)
        // Eliminata la lettura sbagliata non c'è più contrasto, e la sincronizzazione non la riporta.
        val sbagliata = g.contrastoOggi("a", 7_150, oggi)!!
        val senza = g.senzaLettura(sbagliata.id, 3L)
        assertNull(senza.contrastoOggi("a", 7_150, oggi))
        assertEquals(3L, senza.eliminati[sbagliata.id])
    }

    @Test
    fun annullareUnEliminazioneRiportaTuttoComEra() {
        val intervento = Intervento("i", "a", oggi, 71_450, descrizione = "Gomme", costoCentesimi = 16_000)
        val con = garage("a").con(intervento)
        val senza = con.senzaIntervento("i", 2L)
        assertTrue(senza.interventi.isEmpty() && "i" in senza.eliminati)
        val tornato = senza.ripristina(intervento, 3L)
        assertEquals(listOf(intervento.copy(updatedAt = 3L)), tornato.interventi)
        assertTrue(tornato.eliminati.isEmpty())
    }

    @Test
    fun archivioECestino() {
        val g = garage("a", "b").archivia("a", true, 2L)
        assertEquals(listOf("b"), g.attive.map { it.id })
        assertEquals(listOf("a"), g.archiviate.map { it.id })
        val cestinata = g.cestina("a", 3L)
        assertTrue(cestinata.archiviate.isEmpty())
        assertEquals(listOf("a"), cestinata.cestino.map { it.id })
        // Dal cestino torna in archivio, dov'era.
        assertEquals(g.archiviate.map { it.id }, cestinata.togliDalCestino("a", 4L).archiviate.map { it.id })
    }

    @Test
    fun ilCestinoSiSvuotaDopoTrentaGiorni() {
        val g = garage("a", "b").cestina("a", giorno)
        assertEquals(30, giorniNelCestino(g.cestino.single(), giorno))
        assertEquals(1, giorniNelCestino(g.cestino.single(), 30 * giorno))
        assertSame(g, g.senzaCestinoScaduto(31 * giorno - 1))
        // Orologio spostato indietro: non si elimina niente.
        assertSame(g, g.senzaCestinoScaduto(0))
        val dopo = g.senzaCestinoScaduto(31 * giorno)
        assertEquals(garage("b").scadenze("b", oggi).size, dopo.scadenze("b", oggi).size)
        assertEquals(setOf("b"), (dopo.auto.map { it.id } + dopo.letture.map { it.autoId } + dopo.componenti.map { it.autoId } + dopo.voci.map { it.autoId }).toSet())
        assertEquals(setOf("a"), dopo.eliminati.keys)
    }

    @Test
    fun loStoricoConIlTotalePerAnno() {
        val g = garage("a", "b")
            .con(Intervento("gomme", "a", LocalDate.of(2026, 7, 4), 67_000, descrizione = "Gomme", costoCentesimi = 16_000))
            .con(Intervento("olio", "a", LocalDate.of(2026, 1, 20), 62_800, costoCentesimi = 14_500))
            .con(Intervento("filtri", "a", LocalDate.of(2025, 7, 22), 58_000, costoCentesimi = 6_000))
            .con(Intervento("candele", "a", km = 48_000))
            .con(Intervento("altra", "b", LocalDate.of(2026, 7, 4), costoCentesimi = 99_900))
        val storico = g.storico("a")
        assertEquals(listOf(2026, 2025, 2024, null), storico.map { it.anno })
        assertEquals(listOf(30_500L, 6_000L, 0L, 0L), storico.map { it.costoCentesimi })
        assertEquals(listOf("gomme", "olio"), storico[0].righe.map { it.intervento?.id })
        assertEquals(TipoComponente.GPL, storico[2].righe.single().impianto?.tipo)
        assertEquals(45_000, storico[2].righe.single().km)
    }

    @Test
    fun toltoLImpiantoISuoiLavoriRestanoNelFile() {
        val con = garage("a")
        val voce = con.voci.first { it.tipoLavoro == "filtri_gpl" }
        val fatto = con.con(Intervento("i", "a", oggi, 71_400, listOf(voce.id)))
        val senza = ModuloAuto.di(fatto, "a")!!.copy(gas = Gas.NO).applica(fatto, "a", oggi, 2L)
        val letto = GarageJson.decode(GarageJson.encode(senza))
        assertEquals(senza, letto.garage)
        assertEquals(0, letto.perdite)
        assertTrue(letto.garage.voci.any { it.id == voce.id && !it.attiva })
    }
}
