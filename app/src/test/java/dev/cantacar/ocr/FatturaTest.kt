package dev.cantacar.ocr

import dev.cantacar.calcolo.Lavoro
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Fatture inventate, con la posizione di ogni parola come la darebbe il motore. */
class FatturaTest {
    private val oggi = LocalDate.of(2027, 1, 2)
    private val contesto = Contesto(oggi, LocalDate.of(2019, 5, 14))

    /** Ogni riga è una lista di "x testo": le parole di una cella sono larghe 15 punti a lettera e alte 30. */
    private fun foglio(vararg righe: List<String>, alta: Int = 30, fiducia: Int = 95): List<Parola> = righe.flatMapIndexed { y, riga ->
        riga.flatMap { cella ->
            var x = cella.substringBefore(' ').toInt()
            cella.substringAfter(' ').split(' ').map { p ->
                Parola(p, Zona(x, y * 60, x + p.length * 15, y * 60 + alta), fiducia).also { x += p.length * 15 + 10 }
            }
        }
    }

    private fun DatiFattura.valore(dato: DatoFattura) = campi[dato]?.valore
    private fun DatiFattura.sicuro(dato: DatoFattura) = campi[dato]?.sicuro == true

    private val elettronica = foglio(
        listOf("0 Cedente/prestatore (fornitore)", "1400 Cessionario/committente (cliente)"),
        listOf("0 Identificativo fiscale ai fini IVA: IT01234567890", "1400 Codice fiscale: XXXYYY00A01H000X"),
        listOf("0 Denominazione: Motor Prova S.r.l.", "1400 Denominazione: Officine Grafiche Finte"),
        listOf("0 Indirizzo: Via Inventata 1", "1400 Indirizzo: Via Segreta 22"),
        listOf("0 Tipologia documento", "600 Numero documento", "1200 Data documento", "1800 Codice destinatario"),
        listOf("0 TD01 (fattura)", "600 451/A", "1200 09-09-2026", "1800 0000000"),
        listOf("0 Descrizione", "1200 Quantità", "1500 Prezzo unitario", "2000 %IVA", "2200 Prezzo totale"),
        listOf("0 Targa AB123CD - Km 71371"),
        listOf("0 Sostituzione olio motore 5W30", "1200 1,00", "1500 90,00", "2000 22,00", "2200 90,00"),
        listOf("0 Filtro olio", "1200 1,00", "1500 10,00", "2000 22,00", "2200 10,00"),
        listOf("0 Totale imponibile", "1500 Totale imposta"),
        listOf("0 100,00", "1500 22,00"),
        listOf("2200 Totale documento"),
        listOf("2200 122,00"),
        listOf("0 Modalità pagamento", "1200 Data scadenza", "2200 Importo"),
        listOf("0 MP05 Bonifico", "1200 09-10-2026", "2200 122,00"),
    )

    @Test fun `fattura elettronica`() {
        val d = leggiFattura(elettronica, contesto)
        assertEquals("09092026", d.valore(DatoFattura.DATA))
        assertEquals("71371", d.valore(DatoFattura.KM))
        assertEquals("122,00", d.valore(DatoFattura.COSTO))
        assertEquals("Motor Prova S.r.l.", d.valore(DatoFattura.OFFICINA))
        assertEquals(setOf(Lavoro.OLIO_MOTORE.codice), d.lavori)
        assertEquals("AB123CD", d.targa)
        assertTrue(DatoFattura.entries.all { d.sicuro(it) })
    }

    @Test fun `del cliente non esce niente`() {
        val d = leggiFattura(elettronica, contesto)
        val uscito = d.campi.values.joinToString(" ") { it.valore } + d.lavori + d.targa
        for (parola in listOf("Officine", "Grafiche", "Segreta", "XXXYYY")) assertFalse(parola, parola in uscito)
        assertFalse("Motor" in d.toString())
    }

    @Test fun `il cliente che si chiama officina non è l'officina`() {
        val d = leggiFattura(foglio(listOf("1400 Spett.le"), listOf("1400 Officina Meccanica Finta S.r.l."), listOf("1400 Via Segreta 22")), contesto)
        assertNull(d.valore(DatoFattura.OFFICINA))
    }

    @Test fun `i dati sulla stessa riga del cliente restano`() {
        val d = leggiFattura(
            foglio(listOf("0 Autofficina Prova"), listOf("0 Cliente: Tizio Caio", "1500 RICEVUTA n. 12"), listOf("0 Via Segreta 22", "1500 Data: 12 settembre 2026")),
            contesto,
        )
        assertEquals("12092026", d.valore(DatoFattura.DATA))
        assertEquals("Autofficina Prova", d.valore(DatoFattura.OFFICINA))
    }

    @Test fun `le altre date non sono quella della fattura`() {
        for (altra in listOf("Scadenza 10/12/2026", "Immatricolazione 14/05/2020", "Consegna prevista 03/12/2026")) {
            assertNull(altra, leggiFattura(foglio(listOf("0 $altra")), contesto).valore(DatoFattura.DATA))
        }
        // Dopo oggi o prima che l'auto ci fosse: letta male.
        assertNull(leggiFattura(foglio(listOf("0 Data 10/02/2027")), contesto).valore(DatoFattura.DATA))
        assertNull(leggiFattura(foglio(listOf("0 Data 10/02/2017")), contesto).valore(DatoFattura.DATA))
    }

    @Test fun `date scritte in tanti modi`() {
        for (testo in listOf("Data 07/03/2026", "del 7.3.26", "Data: 2026-03-07", "Data 7 marzo 2026", "FATTURA N. 12 del 07-03-2026")) {
            assertEquals(testo, "07032026", leggiFattura(foglio(listOf("0 $testo")), contesto).valore(DatoFattura.DATA))
        }
    }

    @Test fun `due date diverse si fanno controllare`() {
        val d = leggiFattura(foglio(listOf("0 Data documento 07/03/2026"), listOf("0 Data documento 08/03/2026")), contesto)
        assertFalse(d.sicuro(DatoFattura.DATA))
    }

    @Test fun `i km del prossimo tagliando o della garanzia non contano`() {
        for (testo in listOf("Prossimo tagliando: 86.371 km o 12 mesi", "Garanzia 24 mesi o 20.000 km", "Sostituire ogni 15.000 km")) {
            assertNull(testo, leggiFattura(foglio(listOf("0 $testo")), contesto).valore(DatoFattura.KM))
        }
    }

    @Test fun `km accanto, sotto o nella riga dell'auto`() {
        assertEquals("71371", leggiFattura(foglio(listOf("0 Chilometraggio 71371")), contesto).valore(DatoFattura.KM))
        assertEquals("71371", leggiFattura(foglio(listOf("0 Targa", "600 Km"), listOf("0 AB123CD", "600 71.371")), contesto).valore(DatoFattura.KM))
        val senzaEtichetta = leggiFattura(foglio(listOf("0 Targa"), listOf("0 AB123CD", "600 71.371")), contesto)
        assertEquals("71371", senzaEtichetta.valore(DatoFattura.KM))
        assertFalse(senzaEtichetta.sicuro(DatoFattura.KM))
    }

    @Test fun `km che non tornano si fanno controllare`() {
        val c = Contesto(oggi, kmCredibili = { _, km -> km in 70_000..80_000 })
        assertTrue(leggiFattura(foglio(listOf("0 Km 71371")), c).sicuro(DatoFattura.KM))
        assertFalse(leggiFattura(foglio(listOf("0 Km 11371")), c).sicuro(DatoFattura.KM))
        // Scritto male e anche strano: meglio vuoto.
        assertNull(leggiFattura(foglio(listOf("0 Km 11371"), fiducia = 40), c).valore(DatoFattura.KM))
    }

    @Test fun `il totale è quello da pagare`() {
        val d = leggiFattura(
            foglio(
                listOf("0 Filtro aria", "1000 20,00"), listOf("0 Manodopera", "1000 1.000,00"),
                listOf("0 Totale imponibile", "1000 1.020,00"), listOf("0 Totale IVA", "1000 224,40"), listOf("0 NETTO A PAGARE EUR", "1000 1.244,40"),
            ),
            contesto,
        )
        assertEquals("1244,40", d.valore(DatoFattura.COSTO))
        assertTrue(d.sicuro(DatoFattura.COSTO))
    }

    @Test fun `un totale che i conti non confermano si fa controllare`() {
        val giusto = foglio(listOf("0 Filtro aria", "1000 20,50"), listOf("0 Manodopera", "1000 30,00"), listOf("0 TOTALE EURO", "1000 50,50"))
        assertTrue(leggiFattura(giusto, contesto).sicuro(DatoFattura.COSTO))
        val letto = foglio(listOf("0 Filtro aria", "1000 20,50"), listOf("0 Manodopera", "1000 30,00"), listOf("0 TOTALE EURO", "1000 56,50"))
        assertEquals("56,50", leggiFattura(letto, contesto).valore(DatoFattura.COSTO))
        assertFalse(leggiFattura(letto, contesto).sicuro(DatoFattura.COSTO))
    }

    @Test fun `l'officina già usata si scrive come l'altra volta`() {
        val d = leggiFattura(foglio(listOf("0 DA MARIO AUTO"), listOf("0 Data 07/03/2026")), Contesto(oggi, officine = listOf("Da Mario")))
        assertEquals("Da Mario", d.valore(DatoFattura.OFFICINA))
    }

    @Test fun `i lavori consigliati non sono fatti`() {
        val d = leggiFattura(
            foglio(
                listOf("0 Sostituzione candele", "1000 80,00"), listOf("0 LAVORI CONSIGLIATI"), listOf("0 Filtro aria"), listOf("0 Liquido freni"),
                listOf("0 Filtro abitacolo", "1000 20,00"),
            ),
            contesto,
        )
        assertEquals(setOf(Lavoro.CANDELE.codice, Lavoro.FILTRO_ABITACOLO.codice), d.lavori)
    }

    @Test fun `dal testo ai lavori`() {
        fun prova(riga: String, vararg lavori: Lavoro) = assertEquals(riga, lavori.map { it.codice }.toSet(), lavoriIn(riga))
        prova("OLIO MOTORE SELENIA 5W-40 LT 3,5", Lavoro.OLIO_MOTORE)
        prova("Filtro olio", Lavoro.OLIO_MOTORE)
        prova("Tagliando: olio, filtro aria, filtro abitacolo", Lavoro.OLIO_MOTORE, Lavoro.FILTRO_ARIA, Lavoro.FILTRO_ABITACOLO)
        prova("Filtro aria abitacolo", Lavoro.FILTRO_ABITACOLO)
        prova("Sostituzione filtro aria", Lavoro.FILTRO_ARIA)
        prova("FILTRO POLLINE", Lavoro.FILTRO_ABITACOLO)
        prova("Filtro gasolio", Lavoro.FILTRO_GASOLIO)
        prova("Olio cambio automatico ATF", Lavoro.OLIO_CAMBIO)
        prova("Cambio olio motore", Lavoro.OLIO_MOTORE)
        prova("Filtro GPL fase liquida", Lavoro.FILTRO_GPL_LIQUIDO)
        prova("Filtro gas fase gassosa", Lavoro.FILTRI_GPL)
        prova("Filtro GPL", Lavoro.FILTRI_GPL)
        prova("Kit filtri GPL", Lavoro.FILTRI_GPL, Lavoro.FILTRO_GPL_LIQUIDO)
        prova("Olio freni DOT 4", Lavoro.LIQUIDO_FRENI)
        prova("Revisione ministeriale", Lavoro.REVISIONE)
        prova("Cambio gomme invernali", Lavoro.GOMME_INVERNALI)
        prova("Pastiglie freni anteriori", Lavoro.PASTIGLIE_GOMME)
        // Nomi simili, ma altro.
        for (altro in listOf(
            "Smaltimento olio esausto", "Controllo livelli olio e liquidi", "Candelette preriscaldo", "Revisione cambio", "Guarnizione coppa olio",
            "Filtro antiparticolato", "Aria condizionata ricarica", "Deposito gomme invernali", "Cinghia servizi", "Spazzole tergicristallo",
        )) prova(altro)
    }

    @Test fun `una parola con il riquadro lungo come la frase non spezza la riga`() {
        val storta = foglio(listOf("0 Filtro aria motore", "1000 20,00")).mapIndexed { i, p -> if (i == 0) p.copy(zona = p.zona.copy(destra = 280)) else p }
        assertEquals(setOf(Lavoro.FILTRO_ARIA.codice), leggiFattura(storta, contesto).lavori)
    }

    @Test fun `un foglio storto o qualunque`() {
        assertFalse(leggiFattura(emptyList(), contesto).leggibile)
        assertFalse(leggiFattura(foglio(listOf("0 Lista della spesa"), listOf("0 Pane e latte")), contesto).leggibile)
        // Una riga che sale verso destra, come su un foglio curvo.
        val curva = foglio(listOf("0 TOTALE FATTURA", "500 EUR", "900 122,00")).map { p ->
            p.copy(zona = p.zona.copy(alto = 100 - p.zona.sinistra / 40, basso = 130 - p.zona.sinistra / 40))
        }
        assertEquals("122,00", leggiFattura(curva, contesto).valore(DatoFattura.COSTO))
    }
}
