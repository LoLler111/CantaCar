package dev.cantacar.calcolo

import dev.cantacar.data.Auto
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

class PianoGenericoTest {

    private fun lavori(carburante: Carburante, cambio: Cambio? = null): Set<Lavoro?> {
        val auto = Auto("a", "Auto", carburante, cambio = cambio)
        return PianoGenerico.voci(auto, Garage.componentePrincipale(auto)).map { Lavoro.di(it.tipoLavoro) }.toSet()
    }

    private val comuni = setOf(Lavoro.FILTRO_ABITACOLO, Lavoro.LIQUIDO_FRENI, Lavoro.PASTIGLIE_GOMME, Lavoro.REVISIONE)
    private val termico = setOf(Lavoro.OLIO_MOTORE, Lavoro.FILTRO_ARIA, Lavoro.DISTRIBUZIONE, Lavoro.LIQUIDO_RAFFREDDAMENTO)

    @Test
    fun ogniCarburanteHaISuoiLavori() {
        assertEquals(comuni + termico + Lavoro.CANDELE, lavori(Carburante.BENZINA))
        assertEquals(comuni + termico + Lavoro.FILTRO_GASOLIO, lavori(Carburante.DIESEL))
        assertEquals(comuni + termico, lavori(Carburante.IBRIDA))
        assertEquals(comuni, lavori(Carburante.ELETTRICA))
    }

    @Test
    fun lOlioDelCambioSoloConLAutomatico() {
        assertFalse(Lavoro.OLIO_CAMBIO in lavori(Carburante.BENZINA, Cambio.MANUALE))
        assertTrue(Lavoro.OLIO_CAMBIO in lavori(Carburante.BENZINA, Cambio.AUTOMATICO))
    }

    @Test
    fun maiUnNumeroGenericoSullaDistribuzione() {
        for (carburante in Carburante.entries) {
            val auto = Auto("a", "Auto", carburante, cambio = Cambio.AUTOMATICO)
            PianoGenerico.voci(auto, Garage.componentePrincipale(auto))
                .filter { it.tipoLavoro == Lavoro.DISTRIBUZIONE.codice }
                .forEach {
                    assertNull(it.ogniKm)
                    assertNull(it.ogniMesi)
                    assertTrue(it.promemoriaSenzaIntervallo)
                }
        }
    }

    @Test
    fun leVociDelGplSonoDellImpianto() {
        val auto = Auto("a", "Auto", Carburante.BENZINA)
        val voci = PianoGenerico.voci(auto, Componente("g", "a", TipoComponente.GPL))
        assertEquals(6, voci.size)
        assertTrue(voci.all { it.componenteId == "g" && it.autoId == "a" && it.origine == OrigineIntervallo.GENERICO })
        assertEquals(6, voci.map { it.id }.toSet().size)
    }

    @Test
    fun leGommePartonoDallaProssimaStagione() {
        val auto = Auto("a", "Auto", Carburante.BENZINA)
        fun date(oggi: String) = PianoGenerico.gommeStagionali(auto, LocalDate.parse(oggi)).map { it.scadenzaFissa.toString() }
        assertEquals(listOf("2027-11-15", "2027-05-15"), date("2026-12-30"))
        assertEquals(listOf("2026-11-15", "2027-05-15"), date("2026-11-15"))
    }

    @Test
    fun iCodiciSalvatiNonCambiano() {
        // Se questo test fallisce si stanno perdendo i collegamenti con i dati già salvati.
        assertEquals(
            "olio_motore filtro_aria distribuzione liquido_raffreddamento candele filtro_gasolio filtro_abitacolo " +
                "liquido_freni pastiglie_gomme olio_cambio revisione serbatoio_gpl bombole_metano filtri_gpl filtro_gpl_liquido valvole_gpl " +
                "riduttore_gpl gomme_invernali gomme_estive",
            Lavoro.entries.joinToString(" ") { it.codice },
        )
    }
}
