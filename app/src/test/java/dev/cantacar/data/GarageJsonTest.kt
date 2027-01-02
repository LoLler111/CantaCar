package dev.cantacar.data

import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GarageJsonTest {

    private fun json(corpo: String) = GarageJson.decode("""{"version":1,$corpo}""")

    private val auto = """"auto":[{"id":"a","nome":"Panda","carburante":"benzina"}]"""

    @Test
    fun scriveERileggeTutto() {
        val letto = GarageJson.decode(GarageJson.encode(Esempi.garage))
        assertEquals(Esempi.garage, letto.garage)
        assertEquals(0, letto.perdite)
    }

    @Test
    fun scriveERileggeUnGarageVuoto() {
        val letto = GarageJson.decode(GarageJson.encode(Garage()))
        assertEquals(Garage(), letto.garage)
        assertEquals(0, letto.perdite)
    }

    @Test
    fun nonScriveICampiVuoti() {
        val garage = Garage().conAuto(Auto("a", "Panda", Carburante.BENZINA))
        val scritta = JSONObject(GarageJson.encode(garage)).getJSONArray("auto").getJSONObject(0)
        assertEquals(setOf("id", "updatedAt", "nome", "carburante"), scritta.keys().asSequence().toSet())
    }

    @Test
    fun ignoraICampiSconosciuti() {
        val letto = json(""""futuro":{"x":1},"auto":[{"id":"a","nome":"Panda","carburante":"benzina","colore":"blu"}]""")
        assertEquals("Panda", letto.garage.auto.single().nome)
        assertEquals(0, letto.perdite)
    }

    @Test
    fun unElementoRovinatoNonBloccaGliAltri() {
        val letto = json(
            """$auto,"letture":[
                {"id":"l1","autoId":"a","data":"2026-12-28","km":100},
                {"id":"l2","autoId":"a","data":"ieri","km":100},
                {"id":"l3","autoId":"a","data":"2026-12-28","km":-5},
                {"id":"l4","autoId":"a","data":"2026-12-28","km":"cento"},
                "niente",
                {"id":"l1","autoId":"a","data":"2026-12-29","km":200}
            ]""",
        )
        assertEquals(listOf("l1"), letto.garage.letture.map { it.id })
        assertEquals(100, letto.garage.letture.single().km)
        assertTrue(letto.perdite >= 5)
    }

    @Test
    fun unValoreFacoltativoRovinatoSiPerdeDaSolo() {
        val letto = json(""""auto":[{"id":"a","nome":"Panda","carburante":"benzina","immatricolazione":"2019-02-30","kmAnnui":9000}]""")
        val auto = letto.garage.auto.single()
        assertNull(auto.immatricolazione)
        assertEquals(9000, auto.kmAnnui)
        assertEquals(1, letto.perdite)
    }

    @Test
    fun iCodiciSconosciutiPrendonoIlValorePiuPrudente() {
        val letto = json(
            """"auto":[{"id":"a","nome":"X","carburante":"idrogeno"}],
            "voci":[{"id":"v","autoId":"a","componenteId":"a-auto","tipoLavoro":"olio","origine":"boh","fonte":"boh","statoIniziale":"boh"}]""",
        )
        assertEquals(Carburante.ALTRO, letto.garage.auto.single().carburante)
        val voce = letto.garage.voci.single()
        // Mai sostituita da un piano futuro, mai una data inventata.
        assertEquals(OrigineIntervallo.UTENTE, voce.origine)
        assertNull(voce.fonte)
        assertEquals(StatoIniziale.NON_LO_SO, voce.statoIniziale)
        assertEquals(4, letto.perdite)
    }

    @Test
    fun ricreaIlComponentePrincipaleMancante() {
        val letto = json("""$auto,"voci":[{"id":"v","autoId":"a","componenteId":"a-auto","tipoLavoro":"olio","origine":"generico"}]""")
        assertEquals(Garage.componentePrincipale(letto.garage.auto.single()), letto.garage.componenti.single())
        assertEquals(1, letto.garage.voci.size)
        assertEquals(0, letto.perdite)
    }

    @Test
    fun scartaGliElementiSenzaAutoOSenzaComponente() {
        val letto = json(
            """$auto,
            "letture":[{"id":"l","autoId":"altra","data":"2026-12-28","km":1}],
            "componenti":[{"id":"g","autoId":"altra","tipo":"gpl"}],
            "voci":[{"id":"v","autoId":"a","componenteId":"g","tipoLavoro":"filtri_gpl","origine":"generico"}],
            "interventi":[{"id":"i","autoId":"altra"}]""",
        )
        assertEquals(1, letto.garage.auto.size)
        assertTrue(letto.garage.letture.isEmpty() && letto.garage.voci.isEmpty() && letto.garage.interventi.isEmpty())
        assertEquals(4, letto.perdite)
    }

    @Test
    fun ilFiltroLiquidoSiAggiungeUnaVoltaSola() {
        val gpl = """"componenti":[{"id":"g","autoId":"a","tipo":"gpl"}],"""
        fun filtri(stato: String, altro: String = "") =
            """"voci":[{"id":"v","autoId":"a","componenteId":"g","tipoLavoro":"filtri_gpl","ogniKm":15000,"origine":"generico",$altro"statoIniziale":"$stato"}]"""
        val mai = json("$auto,$gpl${filtri(StatoIniziale.MAI_FATTO.codice)}").garage
        val liquido = mai.voci.single { it.tipoLavoro == "filtro_gpl_liquido" }
        assertEquals(30_000 to StatoIniziale.MAI_FATTO, liquido.ogniKm to liquido.statoIniziale)
        assertEquals(mai, GarageJson.decode(GarageJson.encode(mai)).garage)
        // Già cambiato, ma non si sa se tutti e due. Spento a mano: spento anche questo.
        val fatto = json("""$auto,$gpl${filtri(StatoIniziale.MAI_FATTO.codice)},"interventi":[{"id":"i","autoId":"a","km":58000,"voci":["v"]}]""").garage
        assertEquals(StatoIniziale.NON_LO_SO, fatto.voci.last().statoIniziale)
        assertEquals(listOf(false, false), json("$auto,$gpl${filtri(StatoIniziale.NON_LO_SO.codice, "\"attiva\":false,")}").garage.voci.map { it.attiva })
    }

    @Test
    fun loStoricoTieneLeVociEliminate() {
        val letto = json("""$auto,"interventi":[{"id":"i","autoId":"a","voci":["sparita"]}]""")
        assertEquals(listOf("sparita"), letto.garage.interventi.single().voci)
        assertEquals(0, letto.perdite)
    }

    @Test
    fun leggeAncheUnaVersionePiuRecente() {
        val letto = GarageJson.decode("""{"version":9,$auto}""")
        assertEquals(9, letto.version)
        assertFalse(letto.garage.auto.isEmpty())
    }

    @Test(expected = JSONException::class)
    fun unTestoCheNonEJsonEUnErrore() {
        GarageJson.decode("non è json")
    }
}
