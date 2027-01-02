package dev.cantacar.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Libretti inventati: nessun dato vero. */
class LibrettoTest {
    private val oggi = LocalDate.of(2026, 12, 31)

    /** Una pagina scritta a griglia: due spazi separano le parole, la colonna dà la posizione. */
    private fun pagina(vararg righe: String, fiducia: Int = 95, pendenza: Double = 0.0): List<Parola> = righe.flatMapIndexed { y, riga ->
        Regex("\\S+").findAll(riga).map { p ->
            val x = p.range.first * 20
            val alto = y * 80 + (x * pendenza).toInt()
            Parola(p.value, Zona(x, alto, x + p.value.length * 20, alto + 34), fiducia)
        }
    }

    private fun leggi(vararg righe: String, fiducia: Int = 95, pendenza: Double = 0.0) =
        leggiLibretto(pagina(*righe, fiducia = fiducia, pendenza = pendenza), oggi)

    private fun DatiLibretto.testo(dato: Dato) = campi[dato]?.valore
    private fun uno(riga: String, dato: Dato) = leggi(riga).campi[dato]

    private val panda = arrayOf(
        "(A) ZZ999ZZ        (B) 14/05/2019   (I) 20/06/2021      (D.1) FIAT",
        "                                                        (D.2) 312 PXA1A 05C",
        "(C.2.1) PROVA                                           (D.3) PANDA",
        "(C.2.2) ESEMPIO",
        "(C.2.3) VIA INVENTATA 1, 00000 CITTA (XX)               (E) ZFA31200003123456",
        "                                                        (P.1) 1242     (P.2) 51,00",
        "                                                        (P.3) BENZINA",
        "                                                        (P.5) 169A4000",
    )

    @Test
    fun `un libretto letto bene riempie tutti i campi senza dubbi`() {
        val d = leggi(*panda)
        assertEquals(
            mapOf(
                Dato.TARGA to "ZZ999ZZ", Dato.IMMATRICOLAZIONE to "14052019", Dato.MARCA to "Fiat", Dato.MODELLO to "Panda",
                Dato.TELAIO to "ZFA31200003123456", Dato.CILINDRATA to "1242", Dato.POTENZA to "51", Dato.CARBURANTE to "benzina",
                Dato.MOTORE to "169A4000",
            ),
            d.campi.mapValues { it.value.valore },
        )
        assertTrue(d.campi.values.all { it.sicuro })
        assertTrue(d.leggibile)
    }

    @Test
    fun `nome e indirizzo non escono mai, nemmeno se somigliano a un campo`() {
        val d = leggi(
            "(C.2.1) MERAVIGLIA",
            "(C.2.2) FIAT",
            "(C.2.3) VIA AB123CD 14/05/1970 ZFA31200003123456",
            "(c.1.1) ROSSIGNOLA",
            "(6.2.1) FIAT",
            "(C.3) FIAT",
        )
        assertEquals(emptyMap<Dato, Letto>(), d.campi)
        val intero = leggi(*panda).toString() + pagina(*panda)
        for (privato in listOf("PROVA", "ESEMPIO", "VIA", "INVENTATA", "CITTA")) assertFalse(privato, intero.contains(privato, ignoreCase = true))
    }

    @Test
    fun `una foto storta si legge lo stesso`() {
        assertEquals(9, leggi(*panda, pendenza = 0.03).campi.size)
        assertEquals("51", leggi(*panda, pendenza = -0.03).testo(Dato.POTENZA))
    }

    @Test
    fun `codici letti male si riconoscono ma il valore e da controllare`() {
        assertEquals(Letto("14052019", true), uno("(8) 14/05/2019", Dato.IMMATRICOLAZIONE)?.copy(zona = null))
        assertEquals(Letto("14052019", false), uno("(e) 14/05/2019", Dato.IMMATRICOLAZIONE)?.copy(zona = null))
        assertEquals("1242", uno("(P:1) 1242", Dato.CILINDRATA)?.valore)
        assertEquals("51", uno("(P.:2) 51,00", Dato.POTENZA)?.valore)
        assertEquals("1242", uno("(P.1)1242", Dato.CILINDRATA)?.valore)
        assertEquals("1242", uno("P.1 1242", Dato.CILINDRATA)?.valore)
        assertEquals(Letto("Toyota", false), uno("(p.7) TOYOTA", Dato.MARCA)?.copy(zona = null))
    }

    @Test
    fun `un codice senza lettera si capisce da quello che gli sta sopra`() {
        val d = leggi("(D.1) FIAT", "(D.2) 312 AXB", "(:3) PANDA", "(P.3) BENZINA", "(5) 169A4000")
        assertEquals("Panda", d.testo(Dato.MODELLO))
        assertEquals("169A4000", d.testo(Dato.MOTORE))
        assertFalse(d.campi.getValue(Dato.MODELLO).sicuro)
        assertNull(uno("(3) PANDA", Dato.MODELLO))
    }

    @Test
    fun `la data del libretto attuale non e la prima immatricolazione`() {
        for (codice in listOf("(I)", "(1)", "()")) assertNull(codice, uno("$codice 14/05/2019", Dato.IMMATRICOLAZIONE))
    }

    @Test
    fun `date impossibili o future si scartano`() {
        assertNull(uno("(B) 31/02/2019", Dato.IMMATRICOLAZIONE))
        assertNull(uno("(B) 14/05/2029", Dato.IMMATRICOLAZIONE))
        assertEquals("14052019", uno("(B) 14.05.2019", Dato.IMMATRICOLAZIONE)?.valore)
        assertEquals("14052019", uno("(B) 14/ O5/2OI9", Dato.IMMATRICOLAZIONE)?.valore)
    }

    @Test
    fun `la targa italiana si corregge dal suo formato, le altre si fanno confermare`() {
        assertEquals(Letto("LE601VD", false), uno("(A) LEGO1VD", Dato.TARGA)?.copy(zona = null))
        assertEquals("LE601VD", uno("(A) LEG6O1VD", Dato.TARGA)?.valore)
        assertEquals("ZZ999ZZ", uno("(A) ZZ 999 ZZ", Dato.TARGA)?.valore)
        assertEquals(Letto("MI1A2345", false), uno("(A) MI 1A2345", Dato.TARGA)?.copy(zona = null))
        assertNull(uno("(A) DUE VOLUMI", Dato.TARGA))
        // Senza il codice si riconosce dalla forma, ma non ci si fida.
        assertEquals(Letto("ZZ999ZZ", false), uno("ZZ999ZZ", Dato.TARGA)?.copy(zona = null))
    }

    @Test
    fun `nel telaio I, O e Q non esistono e in fondo ci sono cifre`() {
        assertEquals("ZFA31200003123456", uno("(E) ZFA3I2OOOO31234S6", Dato.TELAIO)?.valore)
        assertEquals("ZRF228FL52U268465", uno("(E) ZRF228FL52U268465", Dato.TELAIO)?.valore)
        val corto = uno("(E) ZFA3120000312345", Dato.TELAIO)
        assertEquals(Letto("ZFA3120000312345", false), corto?.copy(zona = null))
        assertNull(uno("(E) 14/05/2019", Dato.TELAIO))
        // L'omologazione (K) ha lettere e cifre ma non è un telaio.
        assertNull(uno("(K) e3*2001/116*0312*12", Dato.TELAIO))
    }

    @Test
    fun `cilindrata e potenza con punti, virgole e decimali`() {
        for (t in listOf("1242", "1.242", "1242,00", "1.242,00", "1242 cc")) assertEquals(t, "1242", uno("(P.1) $t", Dato.CILINDRATA)?.valore)
        for (t in listOf("51", "51,00", "51.00", "50,60")) assertEquals(t, "51", uno("(P.2) $t", Dato.POTENZA)?.valore)
        assertNull(uno("(P.1) 12", Dato.CILINDRATA))
        assertNull(uno("(P.2) 5100", Dato.POTENZA))
        assertNull(uno("(P.1) -", Dato.CILINDRATA))
    }

    @Test
    fun `il carburante e l'impianto si leggono separati`() {
        fun coppia(testo: String) = leggi("(P.3) $testo").let { it.testo(Dato.CARBURANTE) to it.testo(Dato.GAS) }
        assertEquals("benzina" to null, coppia("BENZ"))
        assertEquals("benzina" to "GPL", coppia("BENZINA - GPL"))
        assertEquals("benzina" to "METANO", coppia("BENZ/METANO"))
        assertEquals("benzina" to "GPL", coppia("B/GPL"))
        assertEquals("diesel" to null, coppia("GASOLIO"))
        assertEquals("ibrida" to null, coppia("BENZINA/ELETTR"))
        assertEquals("ibrida" to null, coppia("GASOLIO ELETTRICA"))
        assertEquals("elettrica" to null, coppia("ELETTRICA"))
        // Solo metano: il carburante lo dice l'utente.
        assertEquals(null to "METANO", coppia("METANO"))
        assertEquals(null to null, coppia("---"))
    }

    @Test
    fun `marca e modello diventano nomi leggibili`() {
        fun marca(t: String) = uno("(D.1) $t", Dato.MARCA)
        assertEquals("BMW", marca("BMW")?.valore)
        assertEquals("Alfa Romeo", marca("ALFA ROMEO")?.valore)
        assertEquals("Mercedes-Benz", marca("MERCEDES-BENZ")?.valore)
        assertEquals("Volkswagen", marca("VOLKSWAGEN, VW")?.valore)
        assertEquals(Letto("Renault", false), marca("RENAUIT")?.copy(zona = null))
        assertEquals(Letto("Inventata", false), marca("INVENTATA")?.copy(zona = null))
        fun modello(t: String) = uno("(D.3) $t", Dato.MODELLO)?.valore
        assertEquals("Grande Punto", modello("GRANDE PUNTO"))
        assertEquals("Panda", modello("FIAT PANDA"))
        assertEquals("C3", modello("C3"))
        assertEquals("Smart", modello("SMART"))
    }

    @Test
    fun `la targa stampata piu in alto del suo codice si trova lo stesso`() {
        fun parola(t: String, x: Int, y: Int, alta: Int = 44, fiducia: Int = 95) = Parola(t, Zona(x, y, x + 60, y + alta), fiducia)
        fun targa(vararg p: Parola) = leggiLibretto(p.toList(), oggi).campi[Dato.TARGA]?.copy(zona = null)
        // A filo del bordo, una riga sopra, con accanto il numero della pagina.
        assertEquals(Letto("ZZ999ZZ", true), targa(parola("(A)", 700, 700), parola("ZZ999ZZ", 950, 645), parola("2", 1150, 700)))
        // Letta più alta del vero perché tocca il bordo.
        assertEquals("ZZ999ZZ", targa(parola("(A)", 700, 154), parola("ZZ999ZZ", 950, 101, alta = 97))?.valore)
        // Vince su un pezzo di bordo letto a caso accanto a un'altra (A), che da solo non è una targa.
        val bordo = arrayOf(parola("(A)", 700, 2000), parola("TEX55550", 800, 2000, fiducia = 0))
        assertEquals(Letto("ZZ999ZZ", true), targa(*bordo, parola("(A)", 700, 700), parola("ZZ999ZZ", 950, 645)))
        assertNull(targa(*bordo))
        // Letta con poca certezza resta, da controllare: la seconda lettura può confermarla.
        assertEquals(Letto("LRA91DT", false), targa(parola("(A)", 700, 700), parola("LRA91DT", 780, 700, fiducia = 16)))
        // Una sigla dal formato qualunque, più in alto, non è la targa.
        assertNull(targa(parola("(A)", 700, 700), parola("AB12345", 950, 645)))
    }

    @Test
    fun `una cifra del modello letta come lettera si corregge con la marca`() {
        fun modello(marca: String, t: String) = leggi("(D.1) $marca", "(D.3) $t").campi[Dato.MODELLO]?.copy(zona = null)
        assertEquals(Letto("A1", false), modello("AUDI", "AL"))
        assertEquals("A1", modello("AUDI", "Al")?.valore)
        assertEquals("A1 Sportback", modello("AUDI", "AUDI AI SPORTBACK")?.valore)
        assertEquals("Q5", modello("AUDI", "QS")?.valore)
        assertEquals("X1", modello("BMW", "XL")?.valore)
        assertEquals("C1", modello("CITROEN", "CI")?.valore)
        // Anche senza (D.1), se la marca è scritta insieme al modello.
        assertEquals("A1", uno("(D.3) AUDI AL", Dato.MODELLO)?.valore)
        // Letto bene: resta com'è, senza dubbi. E ciò che esiste davvero non si tocca.
        assertEquals(Letto("A1", true), modello("AUDI", "A1"))
        assertEquals(Letto("TT", true), modello("AUDI", "TT"))
        assertEquals(Letto("SL", true), modello("MERCEDES-BENZ", "SL"))
        assertEquals(Letto("500L", true), modello("FIAT", "500L"))
    }

    @Test
    fun `il cambio si legge dalla pagina 3 e si fa sempre controllare`() {
        fun cambio(t: String) = uno(t, Dato.CAMBIO)?.valore
        assertEquals(Letto("manuale", false), uno("TIPO CAMBIO = MEC", Dato.CAMBIO)?.copy(zona = null))
        for (t in listOf("TIPO CAMBIO MECCANICO", "TIPO CAMBIO= MEC", "TIPO CAMBIO =MEC", "TIPOCAMBIO: MANUALE")) assertEquals(t, "manuale", cambio(t))
        for (t in listOf("TIPO CAMBIO = AUT", "TIPO CAMBIO AUTOMATICO", "TIPO CAMBIO = MECCANICO AUTOMATIZZATO", "TIPO CAMBIO = CVT")) {
            assertEquals(t, "automatico", cambio(t))
        }
        // Altre cose che cambiano, sigle sconosciute, e niente dopo.
        for (t in listOf("CAMBIO DI RESIDENZA", "CAMBIO MANSIONE", "TIPO CAMBIO = X", "TIPO CAMBIO =", "TIPO MEC")) assertNull(t, cambio(t))
        // Il nome di chi possiede l'auto non c'entra.
        assertNull(leggi("(C.2.1) TIPO CAMBIO MEC").campi[Dato.CAMBIO])
    }

    @Test
    fun `la pagina 3 da sola basta, se c'e il cambio`() {
        val pagina3 = arrayOf("(A) ZZ999ZZ", "LUNGHEZZA 4,029 M", "185/65 R15 92V      (A1)", "MASSA A VUOTO = KG 1090")
        assertFalse(leggi(*pagina3).leggibile)
        assertTrue(leggi(*pagina3, "TIPO CAMBIO = MEC").leggibile)
    }

    @Test
    fun `parole incerte danno un valore da controllare`() {
        assertFalse(leggi(*panda, fiducia = 40).campi.values.any { it.sicuro })
    }

    @Test
    fun `una foto qualsiasi non e un libretto`() {
        assertFalse(leggi("SCONTRINO", "TOTALE 12,50", "GRAZIE").leggibile)
        assertFalse(leggiLibretto(emptyList(), oggi).leggibile)
    }

    @Test
    fun `si capisce se vale la pena di girare la foto`() {
        assertTrue(giaDritta(pagina("REPUBBLICA ITALIANA CARTA DI CIRCOLAZIONE")))
        assertFalse(giaDritta(pagina("REPUBBLICA ITALIANA CARTA DI CIRCOLAZIONE", fiducia = 60)))
        assertFalse(giaDritta(pagina("08/SST 00000 VIVINIANI (2°S) 8ES'E")))
    }

    @Test
    fun `la seconda lettura conferma o mette in dubbio`() {
        val zona = Zona(0, 0, 10, 10)
        assertTrue(Letto("ZZ999ZZ", false, zona).riletto(Dato.TARGA, "ZZ999ZZ\n").sicuro)
        assertEquals(Letto("LR491DT", false, zona), Letto("LR491DT", true, zona).riletto(Dato.TARGA, "LR497DT"))
        assertFalse(Letto("169A4000", true, zona).riletto(Dato.MOTORE, "").sicuro)
        // La prima ha perso un carattere, la seconda no.
        val telaio = Letto("ZFA3120000312345", false, zona).riletto(Dato.TELAIO, "ZFA31200003123456")
        assertEquals(Letto("ZFA31200003123456", false, zona), telaio)
    }
}
