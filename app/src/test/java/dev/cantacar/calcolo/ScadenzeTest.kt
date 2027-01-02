package dev.cantacar.calcolo

import dev.cantacar.data.Auto
import dev.cantacar.data.Carburante
import dev.cantacar.data.Componente
import dev.cantacar.data.Garage
import dev.cantacar.data.Intervento
import dev.cantacar.data.Lettura
import dev.cantacar.data.OrigineIntervallo
import dev.cantacar.data.StatoIniziale
import dev.cantacar.data.TipoComponente
import dev.cantacar.data.Voce
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Ogni regola del calcolo, con i casi scritti in `CLAUDE.md` e in `docs/analisi`. */
class ScadenzeTest {

    private val oggi = LocalDate.of(2026, 12, 30)
    private val immatricolazione = LocalDate.of(2019, 5, 14)
    private val collaudo = LocalDate.of(2024, 3, 10)

    /** Auto a benzina con il piano generico e, se serve, GPL montato dopo a 45.000 km. */
    private fun garage(id: String = "a", km: Int = 71_400, gpl: Boolean = false, dal: LocalDate? = immatricolazione): Garage {
        val auto = Auto(id, "Panda", Carburante.BENZINA, immatricolazione = dal)
        var garage = Garage().conAuto(auto).con(Lettura("$id-l", id, LocalDate.of(2026, 12, 28), km))
        PianoGenerico.voci(auto, garage.componenti.single()).forEach { garage = garage.con(it) }
        return if (gpl) garage.montaGpl(id) else garage
    }

    private fun Garage.montaGpl(id: String = "a", data: LocalDate? = collaudo, km: Int? = 45_000): Garage {
        val impianto = Componente("$id-gpl", id, TipoComponente.GPL, dataInizio = data, kmInizio = km)
        return PianoGenerico.voci(auto.first { it.id == id }, impianto).fold(con(impianto)) { g, v -> g.con(v) }
    }

    private fun Garage.maiFatto(lavoro: Lavoro) = cambia(lavoro) { it.copy(statoIniziale = StatoIniziale.MAI_FATTO) }

    private fun Garage.cambia(lavoro: Lavoro, cambia: (Voce) -> Voce) =
        copy(voci = voci.map { if (it.tipoLavoro == lavoro.codice) cambia(it) else it })

    private var n = 0
    private fun Garage.fatto(lavoro: Lavoro, data: String? = null, km: Int? = null, id: String = "a"): Garage {
        val voce = voci.first { it.autoId == id && it.tipoLavoro == lavoro.codice }
        return con(Intervento("i${n++}", id, data?.let(LocalDate::parse), km, listOf(voce.id)))
    }

    private fun Garage.scadenza(lavoro: Lavoro, id: String = "a", oggi: LocalDate = this@ScadenzeTest.oggi): Scadenza =
        scadenze(id, oggi).single { it.lavoro == lavoro }

    private fun data(testo: String) = LocalDate.parse(testo)

    // --- Casi minimi ---

    @Test
    fun filtriGplMaiCambiatiPartonoDalMontaggio() {
        val s = garage(km = 50_000, gpl = true).maiFatto(Lavoro.FILTRI_GPL).scadenza(Lavoro.FILTRI_GPL)
        assertEquals(60_000, s.km)
        assertEquals(Partenza(collaudo, 45_000, daIntervento = false), s.partenza)
    }

    @Test
    fun filtriGplCambiatiPartonoDalCambio() {
        val s = garage(gpl = true).maiFatto(Lavoro.FILTRI_GPL).fatto(Lavoro.FILTRI_GPL, km = 58_000).scadenza(Lavoro.FILTRI_GPL)
        assertEquals(73_000, s.km)
        assertEquals(1_600, s.kmMancanti)
        assertEquals(Stato.IN_ORDINE, s.stato)
    }

    @Test
    fun iDueFiltriGplVannoOgnunoPerConto() {
        val g = garage(km = 50_000, gpl = true).maiFatto(Lavoro.FILTRI_GPL).maiFatto(Lavoro.FILTRO_GPL_LIQUIDO)
        assertEquals(60_000 to 75_000, g.scadenza(Lavoro.FILTRI_GPL).km to g.scadenza(Lavoro.FILTRO_GPL_LIQUIDO).km)
        // Cambiare quello della fase gassosa non conta per l'altro.
        val dopo = g.fatto(Lavoro.FILTRI_GPL, km = 60_000)
        assertEquals(75_000 to 75_000, dopo.scadenza(Lavoro.FILTRI_GPL).km to dopo.scadenza(Lavoro.FILTRO_GPL_LIQUIDO).km)
    }

    @Test
    fun candeleMaiCambiateConGplSonoGiaScadute() {
        val s = garage(km = 40_000).montaGpl(km = 39_000).maiFatto(Lavoro.CANDELE).scadenza(Lavoro.CANDELE)
        assertEquals(20_000, s.km)
        assertEquals(Stato.SCADUTO, s.stato)
        assertEquals(-20_000, s.kmMancanti)
    }

    @Test
    fun leCandeleSiContanoDalCambioENonDalMontaggioDelGpl() {
        val s = garage(km = 50_000, gpl = true).fatto(Lavoro.CANDELE, km = 44_000).scadenza(Lavoro.CANDELE)
        assertEquals(64_000, s.km)
        assertEquals(2, s.voci.size)
        assertEquals("a-gpl", s.voce.componenteId)
    }

    @Test
    fun candeleSoloDelModuloGplSiContanoComunqueDallAuto() {
        // Voce della benzina spenta: resta quella del GPL, ma le candele c'erano già.
        val g = garage(km = 40_000, gpl = true).maiFatto(Lavoro.CANDELE)
            .cambia(Lavoro.CANDELE) { if (it.componenteId == "a-auto") it.copy(attiva = false) else it }
        assertEquals(20_000, g.scadenza(Lavoro.CANDELE).km)
        // E un cambio segnato sulla voce spenta vale ancora.
        assertEquals(50_000, g.fatto(Lavoro.CANDELE, km = 30_000).scadenza(Lavoro.CANDELE).km)
    }

    @Test
    fun olioConPochiKmVinceLaData() {
        val g = garage().con(Lettura("x", "a", data("2026-01-20"), 62_800)).fatto(Lavoro.OLIO_MOTORE, "2026-01-20", 62_800)
        val s = g.scadenza(Lavoro.OLIO_MOTORE)
        assertEquals(77_800, s.km)
        assertEquals(data("2027-01-20"), s.data)
        assertFalse(s.vinconoIKm)
        assertEquals(21L, s.giorniMancanti)
        assertEquals(Stato.IN_SCADENZA, s.stato)
    }

    @Test
    fun olioConMoltiKmVinconoIKm() {
        val s = garage(km = 71_400).fatto(Lavoro.OLIO_MOTORE, "2026-09-28", 62_800).scadenza(Lavoro.OLIO_MOTORE)
        assertTrue(s.vinconoIKm)
        assertTrue(s.dataStimata!! < s.data!!)
        assertEquals(s.dataStimata, s.dataPrevista)
    }

    @Test
    fun serbatoioGplDieciAnniDalCollaudo() {
        for (dal in listOf(immatricolazione, data("2005-01-01"), null)) {
            val s = garage(gpl = true, dal = dal).scadenza(Lavoro.SERBATOIO_GPL)
            assertEquals(data("2034-03-10"), s.data)
            assertTrue(s.legge)
        }
    }

    @Test
    fun serbatoioGplDiFabbricaDallImmatricolazione() {
        val s = garage().montaGpl(data = immatricolazione, km = 0).scadenza(Lavoro.SERBATOIO_GPL)
        assertEquals(data("2029-05-14"), s.data)
    }

    @Test
    fun serbatoioSostituitoRiparteDalNuovoCollaudo() {
        val g = garage().montaGpl(data = data("2012-06-01")).fatto(Lavoro.SERBATOIO_GPL, "2022-05-20")
        assertEquals(data("2032-05-20"), g.scadenza(Lavoro.SERBATOIO_GPL).data)
    }

    @Test
    fun serbatoioVecchioSenzaNotizieEDaVerificare() {
        val s = garage().montaGpl(data = data("2012-06-01")).scadenza(Lavoro.SERBATOIO_GPL)
        assertEquals(Stato.DA_VERIFICARE, s.stato)
        assertEquals(Motivo.NON_LO_SO, s.motivo)
    }

    @Test
    fun montareIlGplNonCambiaGliAltriLavori() {
        val prima = garage()
            .fatto(Lavoro.OLIO_MOTORE, "2026-01-20", 62_800)
            .fatto(Lavoro.LIQUIDO_FRENI, "2025-06-01")
            .fatto(Lavoro.FILTRO_ABITACOLO, "2026-01-20", 62_800)
        val dopo = prima.montaGpl()
        for (lavoro in listOf(Lavoro.OLIO_MOTORE, Lavoro.LIQUIDO_FRENI, Lavoro.FILTRO_ABITACOLO, Lavoro.REVISIONE)) {
            assertEquals(prima.scadenza(lavoro), dopo.scadenza(lavoro))
        }
    }

    @Test
    fun dueAutoNonSiInfluenzano() {
        val a = garage("a").fatto(Lavoro.OLIO_MOTORE, "2026-01-20", 62_800)
        val b = garage("b", km = 10_000).fatto(Lavoro.OLIO_MOTORE, "2026-06-01", 9_000, id = "b")
        val insieme = Garage(a.auto + b.auto, a.letture + b.letture, a.componenti + b.componenti, a.voci + b.voci, a.interventi + b.interventi)
        assertEquals(a.scadenze("a", oggi), insieme.scadenze("a", oggi))
        assertEquals(b.scadenze("b", oggi), insieme.scadenze("b", oggi))
    }

    // --- Revisione ---

    @Test
    fun primaRevisioneDopoQuattroAnniAFineMese() {
        val s = garage().maiFatto(Lavoro.REVISIONE).scadenza(Lavoro.REVISIONE)
        assertEquals(data("2023-05-31"), s.data)
        assertEquals(Stato.SCADUTO, s.stato)
    }

    @Test
    fun revisioniSuccessiveOgniDueAnniAFineMese() {
        val s = garage().fatto(Lavoro.REVISIONE, "2025-05-09").scadenza(Lavoro.REVISIONE)
        assertEquals(data("2027-05-31"), s.data)
        assertTrue(s.legge)
    }

    @Test
    fun autoNuovaLaPrimaRevisioneSiSaAncheSenzaRispondere() {
        assertEquals(data("2027-02-28"), garage(dal = data("2023-02-10")).scadenza(Lavoro.REVISIONE).data)
        // Oltre i 4 anni invece non si può sapere.
        assertEquals(Motivo.NON_LO_SO, garage().scadenza(Lavoro.REVISIONE).motivo)
    }

    @Test
    fun revisioneAnnualeScrittaDallUtente() {
        val g = garage(dal = data("2026-03-10")).maiFatto(Lavoro.REVISIONE)
            .cambia(Lavoro.REVISIONE) { it.copy(ogniMesi = 12, origine = OrigineIntervallo.UTENTE) }
        assertEquals(data("2027-03-31"), g.scadenza(Lavoro.REVISIONE).data)
    }

    // --- Cose che non si sanno ---

    @Test
    fun nonLoSoNonDaMaiUnaData() {
        val s = garage().scadenza(Lavoro.LIQUIDO_FRENI)
        assertEquals(Stato.DA_VERIFICARE, s.stato)
        assertEquals(Motivo.NON_LO_SO, s.motivo)
        assertNull(s.data)
        assertNull(s.km)
        assertNull(s.dataPrevista)
    }

    @Test
    fun maiFattoENonLoSoSonoDiversi() {
        val s = garage().maiFatto(Lavoro.LIQUIDO_FRENI).scadenza(Lavoro.LIQUIDO_FRENI)
        assertEquals(data("2021-05-14"), s.data)
        assertEquals(Stato.SCADUTO, s.stato)
    }

    @Test
    fun laDistribuzioneSiChiedeInOfficina() {
        val g = garage().fatto(Lavoro.DISTRIBUZIONE, "2024-01-01", 40_000)
        assertEquals(Motivo.SENZA_INTERVALLO, g.scadenza(Lavoro.DISTRIBUZIONE).motivo)
        val conValore = g.cambia(Lavoro.DISTRIBUZIONE) { it.copy(ogniKm = 120_000, origine = OrigineIntervallo.UTENTE) }
        assertEquals(160_000, conValore.scadenza(Lavoro.DISTRIBUZIONE).km)
    }

    @Test
    fun conMezzaPartenzaSiCalcolaSoloMetaScadenza() {
        val soloData = garage().fatto(Lavoro.OLIO_MOTORE, "2026-06-01").scadenza(Lavoro.OLIO_MOTORE)
        assertEquals(data("2027-06-01"), soloData.data)
        assertNull(soloData.km)
        val soloKm = garage().fatto(Lavoro.OLIO_MOTORE, km = 65_000).scadenza(Lavoro.OLIO_MOTORE)
        assertEquals(80_000, soloKm.km)
        assertNull(soloKm.data)
        assertTrue(soloKm.vinconoIKm)
    }

    @Test
    fun fattoSenzaIlDatoCheServe() {
        val s = garage().fatto(Lavoro.LIQUIDO_FRENI, km = 65_000).scadenza(Lavoro.LIQUIDO_FRENI)
        assertEquals(Motivo.MANCA_LA_PARTENZA, s.motivo)
        val vuoto = garage().maiFatto(Lavoro.OLIO_MOTORE).fatto(Lavoro.OLIO_MOTORE).scadenza(Lavoro.OLIO_MOTORE)
        assertEquals(Motivo.MANCA_LA_PARTENZA, vuoto.motivo)
    }

    @Test
    fun senzaImmatricolazioneSiCalcolanoSoloIKm() {
        val s = garage(km = 10_000, dal = null).maiFatto(Lavoro.OLIO_MOTORE).scadenza(Lavoro.OLIO_MOTORE)
        assertEquals(15_000, s.km)
        assertNull(s.data)
    }

    @Test
    fun senzaLettureLaParteAKmNonSiGiudica() {
        val g = garage().maiFatto(Lavoro.FILTRO_ARIA).maiFatto(Lavoro.OLIO_MOTORE).copy(letture = emptyList())
        assertEquals(Motivo.MANCANO_I_KM, g.scadenza(Lavoro.FILTRO_ARIA).motivo)
        assertEquals(Stato.SCADUTO, g.scadenza(Lavoro.OLIO_MOTORE).stato)
    }

    // --- Quale intervento e quale intervallo ---

    @Test
    fun contaLUltimoInterventoNonLUltimoInserito() {
        val s = garage().fatto(Lavoro.OLIO_MOTORE, "2026-01-20", 62_800).fatto(Lavoro.OLIO_MOTORE, "2024-12-01", 50_000)
            .scadenza(Lavoro.OLIO_MOTORE)
        assertEquals(77_800, s.km)
    }

    @Test
    fun iKmDiUnVecchioInterventoNonCompletanoQuelloNuovo() {
        // L'ultimo ha solo la data: con i 30.000 km di quello vecchio sembrerebbe scaduto.
        val s = garage().fatto(Lavoro.OLIO_MOTORE, "2020-01-01", 30_000).fatto(Lavoro.OLIO_MOTORE, "2026-11-01")
            .scadenza(Lavoro.OLIO_MOTORE)
        assertEquals(data("2027-11-01"), s.data)
        assertNull(s.km)
        assertEquals(Stato.IN_ORDINE, s.stato)
    }

    @Test
    fun iKmSenzaDataNonCompletanoLUltimoInterventoConLaData() {
        val vecchie = garage(gpl = true).fatto(Lavoro.CANDELE, km = 48_000)
        // Cambiate oggi senza scrivere i km: non sono più scadute a 68.000, ma la prossima volta non si sa.
        val oggi = vecchie.fatto(Lavoro.CANDELE, "2026-12-30").scadenza(Lavoro.CANDELE)
        assertEquals(Motivo.MANCA_LA_PARTENZA, oggi.motivo)
        // Una lettura successiva con meno km dimostra che quello senza data è il più recente.
        val dopo = garage(gpl = true).fatto(Lavoro.CANDELE, "2020-01-01")
        val provato = dopo.con(Lettura("l0", "a", data("2024-01-01"), 40_000)).fatto(Lavoro.CANDELE, km = 48_000)
        assertEquals(68_000, provato.scadenza(Lavoro.CANDELE).km)
    }

    @Test
    fun unInterventoSenzaDataMaConPiuKmEPiuRecente() {
        val s = garage().fatto(Lavoro.OLIO_MOTORE, "2020-01-01", 30_000).fatto(Lavoro.OLIO_MOTORE, km = 65_000)
            .scadenza(Lavoro.OLIO_MOTORE)
        assertEquals(80_000, s.km)
        assertNull(s.data)
    }

    @Test
    fun unValoreDellUtenteVinceAnchePiuLungo() {
        val g = garage(gpl = true).fatto(Lavoro.CANDELE, km = 48_000)
        assertEquals(68_000, g.scadenza(Lavoro.CANDELE).km)
        val una = g.cambia(Lavoro.CANDELE) {
            if (it.componenteId == "a-auto") it.copy(ogniKm = 30_000, origine = OrigineIntervallo.UTENTE) else it
        }
        assertEquals(78_000, una.scadenza(Lavoro.CANDELE).km)
        val due = una.cambia(Lavoro.CANDELE) {
            if (it.componenteId == "a-gpl") it.copy(ogniKm = 25_000, origine = OrigineIntervallo.UTENTE) else it
        }
        assertEquals(73_000, due.scadenza(Lavoro.CANDELE).km)
    }

    @Test
    fun unPianoDellaCasaNonBatteLIntervalloPiuCortoDelGpl() {
        val g = garage(gpl = true).fatto(Lavoro.CANDELE, km = 48_000).cambia(Lavoro.CANDELE) {
            if (it.componenteId == "a-auto") it.copy(ogniKm = 100_000, origine = OrigineIntervallo.CASA) else it
        }
        assertEquals(68_000, g.scadenza(Lavoro.CANDELE).km)
    }

    @Test
    fun conUnImpiantoNuovoILavoriSuQuelloVecchioNonContano() {
        val vecchio = garage(gpl = true).fatto(Lavoro.FILTRI_GPL, "2025-07-22", 58_000)
        val nuovo = Componente("nuovo", "a", TipoComponente.GPL, dataInizio = data("2026-10-01"), kmInizio = 69_000)
        val g = PianoGenerico.voci(vecchio.auto.single(), nuovo).fold(
            vecchio.con(nuovo).copy(voci = vecchio.voci.map { if (it.componenteId == "a-gpl") it.copy(attiva = false) else it }),
        ) { g, v -> g.con(v) }
        assertEquals(84_000, g.scadenza(Lavoro.FILTRI_GPL).km)
    }

    @Test
    fun leVociSpenteNonCompaiono() {
        val g = garage().cambia(Lavoro.FILTRO_ARIA) { it.copy(attiva = false) }
        assertTrue(g.scadenze("a", oggi).none { it.lavoro == Lavoro.FILTRO_ARIA })
        assertTrue(g.scadenze("non esiste", oggi).isEmpty())
    }

    // --- Stati e soglie ---

    @Test
    fun soglieDiKm() {
        fun stato(km: Int) = garage(km = km, dal = null).maiFatto(Lavoro.FILTRO_ARIA)
            .scadenza(Lavoro.FILTRO_ARIA, oggi = data("2026-12-28")).stato
        assertEquals(Stato.IN_ORDINE, stato(28_999))
        assertEquals(Stato.IN_SCADENZA, stato(29_000))
        assertEquals(Stato.IN_SCADENZA, stato(30_000))
        assertEquals(Stato.SCADUTO, stato(30_001))
    }

    @Test
    fun soglieDiData() {
        val g = garage().fatto(Lavoro.LIQUIDO_FRENI, "2025-03-15")
        fun stato(giorno: String) = g.scadenza(Lavoro.LIQUIDO_FRENI, oggi = data(giorno)).stato
        assertEquals(Stato.IN_ORDINE, stato("2027-02-12"))
        assertEquals(Stato.IN_SCADENZA, stato("2027-02-13"))
        assertEquals(Stato.IN_SCADENZA, stato("2027-03-15"))
        assertEquals(Stato.SCADUTO, stato("2027-03-16"))
    }

    @Test
    fun inScadenzaPerIKmAncheSenzaUnaStima() {
        // Fatto a 62.800 km venti giorni fa: mancano 500 km, mentre la data è lontana.
        val vicino = garage(km = 77_300)
            .fatto(Lavoro.OLIO_MOTORE, "2026-12-10", 62_800).scadenza(Lavoro.OLIO_MOTORE)
        assertNull(vicino.dataStimata)
        assertEquals(Stato.IN_SCADENZA, vicino.stato)
        assertTrue(vicino.vinconoIKm)
    }

    @Test
    fun superatoSoloInStimaNonEScaduto() {
        // 25 km al giorno: a metà aprile la stima passa i 73.000, ma l'ultima lettura no.
        val g = garage(gpl = true).con(Lettura("x", "a", data("2026-01-20"), 62_800)).fatto(Lavoro.FILTRI_GPL, km = 58_000)
        val s = g.scadenza(Lavoro.FILTRI_GPL, oggi = data("2027-04-15"))
        assertEquals(Stato.IN_SCADENZA, s.stato)
        assertTrue(s.aggiornaKm)
        val letto = g.con(Lettura("y", "a", data("2027-04-15"), 73_500)).scadenza(Lavoro.FILTRI_GPL, oggi = data("2027-04-15"))
        assertEquals(Stato.SCADUTO, letto.stato)
        assertFalse(letto.aggiornaKm)
    }

    @Test
    fun laDataStimataDeiMockup() {
        val g = garage(gpl = true).con(Lettura("x", "a", data("2026-01-20"), 62_800)).fatto(Lavoro.FILTRI_GPL, km = 58_000)
        assertEquals(data("2027-03-02"), g.scadenza(Lavoro.FILTRI_GPL).dataStimata)
    }

    @Test
    fun ordineNellaScheda() {
        val g = garage(gpl = true).con(Lettura("x", "a", data("2026-01-20"), 62_800))
            .fatto(Lavoro.CANDELE, km = 48_000)
            .fatto(Lavoro.OLIO_MOTORE, "2026-01-20", 62_800)
            .fatto(Lavoro.FILTRI_GPL, "2025-07-22", 58_000)
            .fatto(Lavoro.REVISIONE, "2025-05-09")
        val scadenze = g.scadenze("a", oggi)
        assertEquals(
            listOf(Lavoro.CANDELE, Lavoro.OLIO_MOTORE, Lavoro.FILTRI_GPL, Lavoro.REVISIONE, Lavoro.SERBATOIO_GPL),
            scadenze.filter { it.stato != Stato.DA_VERIFICARE }.map { it.lavoro },
        )
        assertEquals(scadenze.map { it.stato }.sorted(), scadenze.map { it.stato })
    }

    // --- Date fisse ---

    private fun conGomme(giorno: LocalDate): Garage {
        val g = garage()
        return PianoGenerico.gommeStagionali(g.auto.single(), giorno).fold(g) { x, v -> x.con(v) }
    }

    @Test
    fun gommeInvernaliMontateInAnticipoOInRitardo() {
        val g = conGomme(data("2026-09-01"))
        assertEquals(data("2026-11-15"), g.scadenza(Lavoro.GOMME_INVERNALI, oggi = data("2026-10-01")).data)
        for (fatto in listOf("2026-10-20", "2026-11-15", "2026-12-20")) {
            val s = g.fatto(Lavoro.GOMME_INVERNALI, fatto).scadenza(Lavoro.GOMME_INVERNALI)
            assertEquals(data("2027-11-15"), s.data)
        }
    }

    @Test
    fun leGommeDimenticateRestanoScadute() {
        val s = conGomme(data("2026-09-01")).scadenza(Lavoro.GOMME_INVERNALI)
        assertEquals(data("2026-11-15"), s.data)
        assertEquals(Stato.SCADUTO, s.stato)
    }

    @Test
    fun lAvvisoDelleGommeArrivaQuandoSiPossonoGiaCambiare() {
        val g = conGomme(data("2026-09-01"))
        assertEquals(Stato.IN_ORDINE, g.scadenza(Lavoro.GOMME_INVERNALI, oggi = data("2026-10-15")).stato)
        assertEquals(Stato.IN_SCADENZA, g.scadenza(Lavoro.GOMME_INVERNALI, oggi = data("2026-10-16")).stato)
        assertEquals(Stato.IN_SCADENZA, g.scadenza(Lavoro.GOMME_ESTIVE, oggi = data("2027-04-15")).stato)
    }

    @Test
    fun lAssicurazionePagataUnPoPrimaNonSiSposta() {
        val assicurazione = Voce(
            "v", "a", "a-auto", Lavoro.PERSONALE, "Assicurazione", ogniMesi = 12,
            scadenzaFissa = data("2027-02-15"), origine = OrigineIntervallo.UTENTE,
        )
        fun prossima(vararg pagamenti: String) = pagamenti.foldIndexed(garage().con(assicurazione)) { i, g, d ->
            g.con(Intervento("p$i", "a", data(d), voci = listOf("v")))
        }.scadenze("a", oggi).single { it.voce.id == "v" }.data
        assertEquals(data("2027-02-15"), prossima())
        assertEquals(data("2027-02-15"), prossima("2026-02-12"))
        assertEquals(data("2028-02-15"), prossima("2026-02-12", "2027-02-10"))
        assertEquals(data("2030-02-15"), prossima("2029-03-01"))
    }

    @Test
    fun iLavoriPersonaliNonSiUnisconoTraLoro() {
        fun voce(id: String, mesi: Int) =
            Voce(id, "a", "a-auto", Lavoro.PERSONALE, id, ogniMesi = mesi, origine = OrigineIntervallo.UTENTE)
        val g = Garage().conAuto(Auto("a", "Panda", Carburante.BENZINA)).con(voce("lavaggio", 1)).con(voce("tappetini", 24))
            .con(Intervento("i", "a", data("2026-12-01"), voci = listOf("lavaggio")))
        val s = g.scadenze("a", oggi).associateBy { it.voce.id }
        assertEquals(data("2027-01-01"), s.getValue("lavaggio").data)
        assertEquals(Motivo.NON_LO_SO, s.getValue("tappetini").motivo)
    }

    @Test
    fun leBomboleDiMetanoAspettanoLaDataDelCartellino() {
        val base = garage()
        val metano = Componente("m", "a", TipoComponente.METANO, dataInizio = collaudo, kmInizio = 45_000)
        val g = PianoGenerico.voci(base.auto.single(), metano).fold(base.con(metano)) { x, v -> x.con(v) }
        val s = g.scadenza(Lavoro.BOMBOLE_METANO)
        assertEquals(Motivo.SENZA_INTERVALLO, s.motivo)
        assertTrue(s.legge)
        assertFalse(s.voce.promemoriaSenzaIntervallo)
        val conData = g.cambia(Lavoro.BOMBOLE_METANO) { it.copy(scadenzaFissa = data("2028-03-31")) }
        assertEquals(data("2028-03-31"), conData.scadenza(Lavoro.BOMBOLE_METANO).data)
    }
}
