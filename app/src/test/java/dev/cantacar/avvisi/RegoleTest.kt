package dev.cantacar.avvisi

import dev.cantacar.calcolo.Lavoro
import dev.cantacar.calcolo.StimaKm
import dev.cantacar.data.Auto
import dev.cantacar.data.Carburante
import dev.cantacar.data.Garage
import dev.cantacar.data.Intervento
import dev.cantacar.data.Lettura
import dev.cantacar.data.OrigineIntervallo
import dev.cantacar.data.Voce
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Cosa si avvisa e quante volte. Ogni prova fa passare i giorni come farebbe la sveglia. */
class RegoleTest {

    private val inizio = LocalDate.of(2027, 1, 1)

    /** Olio fatto il 01/03/2026 a 60.000 km: scade il 01/03/2027 o a 75.000 km. */
    private fun garage(id: String = "a", km: Int = 65_000, kmAnnui: Int? = null, letti: LocalDate = inizio): Garage {
        val voce = Voce("$id-olio", id, Garage.idComponentePrincipale(id), Lavoro.OLIO_MOTORE.codice, ogniKm = 15_000, ogniMesi = 12, origine = OrigineIntervallo.UTENTE)
        return Garage().conAuto(Auto(id, "Panda", Carburante.BENZINA, kmAnnui = kmAnnui)).con(voce)
            .con(Lettura("$id-l", id, letti, km))
            .con(Intervento("$id-i", id, LocalDate.of(2026, 3, 1), 60_000, listOf(voce.id)))
    }

    private var memoria = Memoria()

    /** I giorni in cui [garage] avvisa, da [dal] ad [al], con il motivo. */
    private fun giorni(garage: Garage, dal: LocalDate, al: LocalDate, scadenze: Boolean = true, km: Boolean = false, cadenza: Cadenza = Cadenza.MESE): List<Pair<String, String>> =
        generateSequence(dal) { it.plusDays(1) }.takeWhile { it <= al }.flatMap { giorno ->
            val (avvisi, dopo) = garage.avvisi(memoria, scadenze, km, giorno, cadenza)
            // Come sul telefono: tra un giorno e l'altro la memoria passa dal disco.
            memoria = Memoria.leggi(dopo.codifica())
            assertEquals(dopo, memoria)
            avvisi.map { a -> giorno.toString() to if (a.promemoriaKm) "km" else a.scadenze.joinToString { it.stato.name } }
        }.toList()

    @Test
    fun unaVoltaInScadenzaEUnaVoltaScaduto() {
        assertEquals(
            listOf("2027-01-30" to "IN_SCADENZA", "2027-03-02" to "SCADUTO"),
            giorni(garage(), inizio, inizio.plusMonths(6)),
        )
    }

    @Test
    fun dopoUnFattoSiTornaAdAvvisare() {
        val g = garage()
        giorni(g, inizio, LocalDate.of(2027, 3, 5))
        val fatto = g.con(Intervento("i2", "a", LocalDate.of(2027, 3, 5), 66_000, listOf("a-olio")))
        assertEquals(
            listOf("2028-02-04" to "IN_SCADENZA", "2028-03-06" to "SCADUTO"),
            giorni(fatto, LocalDate.of(2027, 3, 6), LocalDate.of(2028, 6, 1)),
        )
    }

    @Test
    fun seIlTelefonoEraSpentoSiAvvisaAppenaPossibile() {
        assertEquals(listOf("2027-04-10" to "SCADUTO"), giorni(garage(), LocalDate.of(2027, 4, 10), LocalDate.of(2027, 5, 10)))
    }

    @Test
    fun superatoSoloInStimaNonDiventaMaiScaduto() {
        // 65.000 km il 1º gennaio e 60.000 all'anno: la stima supera 75.000 all'inizio di marzo, ma nessuno li ha letti.
        val senzaMesi = garage(kmAnnui = 60_000).let { g -> g.con(g.voci.single().copy(ogniMesi = null)).copy(interventi = g.interventi.map { it.copy(data = null) }) }
        val avvisi = giorni(senzaMesi, inizio, inizio.plusMonths(6))
        assertEquals(listOf("IN_SCADENZA"), avvisi.map { it.second })
        // Letti davvero: ora è scaduto.
        val letti = senzaMesi.con(Lettura("l2", "a", inizio.plusMonths(6), 80_000))
        assertEquals(listOf("SCADUTO"), giorni(letti, inizio.plusMonths(6), inizio.plusMonths(7)).map { it.second })
    }

    @Test
    fun unaStimaCheOndeggiaNonRipeteLAvviso() {
        val g = garage(km = 74_100)
        assertEquals(1, giorni(g, inizio, inizio).size)
        // Km corretti al ribasso, poi di nuovo vicini: la scadenza è la stessa.
        assertTrue(giorni(garage(km = 70_000), inizio.plusDays(1), inizio.plusDays(5)).isEmpty())
        assertTrue(giorni(g, inizio.plusDays(6), inizio.plusDays(10)).isEmpty())
    }

    @Test
    fun iLavoriDelloStessoGiornoStannoInsiemeEOgniAutoHaIlSuo() {
        val due = garage().let { g -> g.con(g.voci.single().copy(id = "a-freni", tipoLavoro = Lavoro.LIQUIDO_FRENI.codice, ogniKm = null)).con(Intervento("a-i2", "a", LocalDate.of(2026, 3, 1), null, listOf("a-freni"))) }
        val b = garage("b")
        val tutti = Garage(due.auto + b.auto, due.letture + b.letture, due.componenti + b.componenti, due.voci + b.voci, due.interventi + b.interventi)
        val (avvisi, dopo) = tutti.avvisi(Memoria(), conScadenze = true, conKm = true, oggi = LocalDate.of(2027, 1, 30))
        assertEquals(listOf("a" to 2, "b" to 1), avvisi.map { it.auto.id to it.scadenze.size })
        // Un secondo controllo nello stesso giorno non aggiunge niente.
        assertTrue(tutti.avvisi(dopo, conScadenze = true, conKm = true, oggi = LocalDate.of(2027, 1, 30)).first.isEmpty())
    }

    @Test
    fun unLavoroCheSpuntaNelloStessoGiornoAspettaDomani() {
        val g = garage()
        val giorno = LocalDate.of(2027, 1, 30)
        giorni(g, giorno, giorno)
        val scaduto = g.con(Lettura("l2", "a", giorno, 76_000))
        assertEquals(listOf("2027-01-31" to "SCADUTO"), giorni(scaduto, giorno, giorno.plusDays(5)))
    }

    @Test
    fun scadutoPerUnErroreDiKmPoiCorrettoNonSiRipete() {
        val g = garage(km = 74_500)
        val sbagliato = g.con(Lettura("l2", "a", inizio, 76_000))
        assertEquals(listOf("SCADUTO"), giorni(sbagliato, inizio, inizio.plusDays(1)).map { it.second })
        assertTrue(giorni(g, inizio.plusDays(2), inizio.plusDays(9)).isEmpty())
    }

    @Test
    fun iKmSiChiedonoUnaVoltaAlMeseDallUltimaLettura() {
        assertEquals(
            listOf("2027-02-01" to "km", "2027-03-01" to "km", "2027-04-01" to "km"),
            giorni(garage(), inizio, LocalDate.of(2027, 4, 15), scadenze = false, km = true),
        )
        val letti = garage().con(Lettura("l2", "a", LocalDate.of(2027, 4, 16), 66_000))
        assertEquals(listOf("2027-05-16" to "km"), giorni(letti, LocalDate.of(2027, 4, 16), LocalDate.of(2027, 5, 31), scadenze = false, km = true))
    }

    @Test
    fun iKmSiChiedonoOgniQuantoVuoleLUtente() {
        fun primi(cadenza: Cadenza): List<String> {
            memoria = Memoria()
            return giorni(garage(), inizio, LocalDate.of(2027, 7, 15), scadenze = false, km = true, cadenza = cadenza).map { it.first }.take(2)
        }
        assertEquals(listOf("2027-01-15", "2027-01-29"), primi(Cadenza.DUE_SETTIMANE))
        assertEquals(listOf("2027-02-01", "2027-03-01"), primi(Cadenza.MESE))
        assertEquals(listOf("2027-04-01", "2027-07-01"), primi(Cadenza.TRE_MESI))
        assertEquals(Cadenza.TRE_MESI, Cadenza.leggi("3m"))
        assertEquals(Cadenza.MESE, Cadenza.leggi(null))
    }

    @Test
    fun ilPromemoriaDeiKmLasciaIlPostoAllaScadenza() {
        val g = garage(letti = LocalDate.of(2026, 12, 30))
        assertEquals(
            listOf("2027-01-30" to "IN_SCADENZA", "2027-01-31" to "km"),
            giorni(g, inizio, LocalDate.of(2027, 2, 15), km = true),
        )
    }

    @Test
    fun lAvvisoCheChiedeGiaIKmFaSaltareIlPromemoria() {
        // Il telefono si accende quando la stima ha già superato la scadenza.
        val g = garage(kmAnnui = 60_000).let { g -> g.con(g.voci.single().copy(ogniMesi = null)).copy(interventi = g.interventi.map { it.copy(data = null) }) }
        val dal = LocalDate.of(2027, 4, 1)
        assertEquals(listOf("2027-04-01" to "IN_SCADENZA", "2027-05-01" to "km"), giorni(g, dal, LocalDate.of(2027, 5, 15), km = true))
    }

    @Test
    fun senzaLavoriAKmNonSiChiedonoIKm() {
        val g = garage().let { g -> g.con(g.voci.single().copy(ogniKm = null)) }
        assertTrue(giorni(g, inizio, inizio.plusMonths(3), scadenze = false, km = true).isEmpty())
    }

    @Test
    fun archivioCestinoVociSpenteEAvvisiSpentiTacciono() {
        val g = garage()
        val fine = inizio.plusMonths(6)
        assertTrue(giorni(g.copy(auto = g.auto.map { it.copy(archiviata = true) }), inizio, fine, km = true).isEmpty())
        assertTrue(giorni(g.copy(auto = g.auto.map { it.copy(eliminataIl = 1L) }), inizio, fine, km = true).isEmpty())
        assertTrue(giorni(g.con(g.voci.single().copy(attiva = false)), inizio, fine, km = true).isEmpty())
        assertTrue(giorni(g, inizio, fine, scadenze = false).isEmpty())
        // Spenti e riaccesi: ciò che non è stato detto si dice.
        assertEquals(listOf("SCADUTO"), giorni(g, fine, fine.plusMonths(1)).map { it.second })
    }

    @Test
    fun diUnAutoEliminataNonRestaNienteInMemoria() {
        giorni(garage(), inizio, inizio.plusMonths(3), km = true)
        assertTrue(memoria.scadenze.isNotEmpty() && memoria.km.isNotEmpty())
        assertEquals(Memoria(), Garage().avvisi(memoria, conScadenze = true, conKm = true, oggi = inizio).second)
    }

    @Test
    fun unaMemoriaRovinataRiparteDaZero() {
        listOf(null, "", "ciao", "{\"ultimo\":{\"a\":\"ieri\"}}").forEach { assertEquals(Memoria(), Memoria.leggi(it)) }
    }

    @Test
    fun ilControlloEUnaVoltaAlGiornoAlMattino() {
        val roma = ZoneId.of("Europe/Rome")
        val alle = { ore: Int -> ZonedDateTime.of(2027, 3, 27, ore, 30, 0, 0, roma) }
        val oggi = LocalDate.of(2027, 3, 27)
        assertEquals(oggi.atTime(10, 0).atZone(roma), prossimoControllo(alle(7), oggi.minusDays(1)))
        assertEquals(alle(15).plusMinutes(1), prossimoControllo(alle(15), oggi.minusDays(1)))
        assertEquals(alle(15).plusMinutes(1), prossimoControllo(alle(15), null))
        // Il 28 marzo 2027 cambia l'ora: restano le 10 dell'orologio.
        assertEquals(10, prossimoControllo(alle(10), oggi).hour)
        assertEquals(oggi.plusDays(1), prossimoControllo(alle(10), oggi).toLocalDate())
    }

    @Test
    fun laStimaMostrataEArrotondataENonRipeteLaLettura() {
        // 5.000 km in 306 giorni: circa 16 al giorno.
        val stima = StimaKm.di(garage(), "a")!!
        assertNull(stima.circa(inizio.plusDays(1)))
        assertEquals(65_450, stima.circa(inizio.plusDays(30)))
    }
}
