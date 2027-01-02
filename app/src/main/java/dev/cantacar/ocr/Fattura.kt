package dev.cantacar.ocr

import dev.cantacar.calcolo.Lavoro
import dev.cantacar.modulo.ModuloAuto
import java.time.LocalDate
import kotlin.math.abs

/** I dati di una fattura che l'app sa leggere. Nome, indirizzo e codice fiscale del cliente non ci sono e non vanno aggiunti. */
enum class DatoFattura { DATA, KM, COSTO, OFFICINA }

/** Quello che resta di una fattura: solo ciò che serve al modulo, mai il testo intero. */
data class DatiFattura(
    /** Valori già nel formato di [dev.cantacar.modulo.ModuloIntervento]. */
    val campi: Map<DatoFattura, Letto> = emptyMap(),
    /** Codici di [Lavoro] riconosciuti tra le righe. */
    val lavori: Set<String> = emptySet(),
    /** Per accorgersi se la fattura è di un'altra auto. */
    val targa: String? = null,
) {
    val leggibile: Boolean get() = campi.size >= 2 || lavori.isNotEmpty() && campi.isNotEmpty()

    // Come per Parola: niente contenuto nei log.
    override fun toString() = "DatiFattura(${campi.keys}, ${lavori.size} lavori)"
}

/** Quello che l'app sa già, per scartare letture impossibili. */
class Contesto(
    val oggi: LocalDate,
    /** Prima di questo giorno l'auto non c'era. */
    val dal: LocalDate? = null,
    /** Officine già nello storico. */
    val officine: List<String> = emptyList(),
    /** I km vanno d'accordo con le altre letture? */
    val kmCredibili: (data: LocalDate?, km: Int) -> Boolean = { _, _ -> true },
)

/**
 * Dalle parole con la loro posizione ai dati di una fattura o di una ricevuta. Le fatture sono tutte diverse: si
 * cercano le etichette («Totale documento», «Km», «Data») e il valore accanto o sotto. La zona del cliente si butta
 * per prima. Kotlin puro.
 */
fun leggiFattura(parole: List<Parola>, contesto: Contesto): DatiFattura {
    val tutte = righe(parole.filter { p -> p.testo.any { it.isLetterOrDigit() || it == '&' } && p.zona.basso > p.zona.alto }).map { it.celle() }
    val cliente = zonaCliente(tutte.flatten())
    val righe = tutte.map { riga -> riga.filter { it !in cliente } }.filter { it.isNotEmpty() }
    val pagina = Pagina(righe)

    val data = pagina.data(contesto)
    val km = pagina.km { contesto.kmCredibili(data?.let { ModuloAuto.data(it.valore) }, it) }
    val campi = buildMap {
        data?.let { put(DatoFattura.DATA, it) }
        km?.let { put(DatoFattura.KM, it) }
        pagina.totale()?.let { put(DatoFattura.COSTO, it) }
        pagina.officina(contesto.officine)?.let { put(DatoFattura.OFFICINA, it) }
    }
    return DatiFattura(campi, pagina.lavori(), pagina.targa())
}

/** Parole vicine sulla stessa riga: un'etichetta, un valore, la cella di una tabella. */
private class Cella(val parole: List<Parola>) {
    val testo = parole.joinToString(" ") { it.testo }
    val maiuscolo = semplice(testo)
    val zona = Zona(parole.minOf { it.zona.sinistra }, parole.minOf { it.zona.alto }, parole.maxOf { it.zona.destra }, parole.maxOf { it.zona.basso })
    val altezza = parole.map { it.zona.basso - it.zona.alto }.sorted()[parole.size / 2]
    val centro get() = (zona.alto + zona.basso) / 2
    val fiducia = parole.minOf { it.fiducia }

    fun sotto(sopra: Cella, righe: Int): Boolean = centro - sopra.centro in (sopra.altezza * 0.7f).toInt()..sopra.altezza * righe
    fun inColonna(altra: Cella): Boolean = zona.sinistra < altra.zona.destra && altra.zona.sinistra < zona.destra
}

private class RigaDiParole(val parole: MutableList<Parola>) {
    fun celle(): List<Cella> {
        val gruppi = mutableListOf(mutableListOf(parole.first()))
        for ((a, b) in parole.zipWithNext()) {
            val h = minOf(a.zona.basso - a.zona.alto, b.zona.basso - b.zona.alto)
            if (b.zona.sinistra - a.zona.destra > h * 1.3f) gruppi += mutableListOf(b) else gruppi.last() += b
        }
        return gruppi.map(::Cella)
    }
}

private val Parola.centro get() = (zona.alto + zona.basso) / 2

/** Una foto può essere un po' storta o curva: ogni parola si unisce alla più vicina alla sua sinistra, non a una riga fissa. */
private fun righe(lette: List<Parola>): List<RigaDiParole> {
    // A volte il motore dà a una parola il riquadro di tutta la frase: finisce dove comincia quella dopo.
    val parole = lette.map { p ->
        val h = p.zona.basso - p.zona.alto
        val dopo = lette.filter { it.zona.sinistra > p.zona.sinistra + h / 2 && it.zona.sinistra < p.zona.destra && abs(it.centro - p.centro) < h * 0.5f }
        if (dopo.isEmpty()) p else p.copy(zona = p.zona.copy(destra = dopo.minOf { it.zona.sinistra } - 1))
    }
    val righe = mutableListOf<RigaDiParole>()
    for (p in parole.sortedBy { it.zona.sinistra }) {
        val h = p.zona.basso - p.zona.alto
        val riga = righe.filter { r ->
            val u = r.parole.last()
            abs(u.centro - p.centro) < maxOf(h, u.zona.basso - u.zona.alto) * 0.5f && p.zona.sinistra > u.zona.destra - h
        }.minByOrNull { abs(it.parole.last().centro - p.centro) }
        if (riga != null) riga.parole += p else righe += RigaDiParole(mutableListOf(p))
    }
    return righe.sortedBy { r -> r.parole.sumOf { it.centro } / r.parole.size }
}

private fun semplice(testo: String): String = java.text.Normalizer.normalize(testo.uppercase(), java.text.Normalizer.Form.NFD).filter { it.code < 0x300 || it == '€' }

private val etichetteCliente = Regex("""\b(SPETT|CLIENTE|DESTINATARI|CESSIONARI|COMMITTENTE|INTESTATARI|INTESTAT[AO] A|SIG\b|SIGG?\.|SIG\.?RA)""")
private val codiceDestinatario = Regex("""CODICE (DESTINATARIO|CLIENTE)""")

/** Il cliente sta accanto o sotto la sua etichetta: nome, via, città, codice fiscale. */
private fun zonaCliente(celle: List<Cella>): Set<Cella> = celle
    .filter { etichetteCliente.containsMatchIn(it.maiuscolo) && !codiceDestinatario.containsMatchIn(it.maiuscolo) }
    .flatMap { e ->
        val h = e.altezza
        val colonna = celle.filter { c -> c.sotto(e, 11) && (abs(c.zona.sinistra - e.zona.sinistra) < h * 4 || c.inColonna(e)) }.sortedBy { it.centro }
        // Finisce dove c'è un vuoto: dopo cominciano i dati dell'auto o i lavori.
        var ultimo = e.centro
        val blocco = colonna.takeWhile { c -> (c.centro - ultimo < h * 3).also { ultimo = c.centro } && !fineCliente.containsMatchIn(c.maiuscolo) }
        blocco + e + celle.filter { c -> c.zona.sinistra > e.zona.destra && c.zona.sinistra - e.zona.destra < h * 8 && abs(c.centro - e.centro) < h * 0.6f && !fineCliente.containsMatchIn(c.maiuscolo) }
    }.toSet()

private val fineCliente = Regex("""\b(DATA|FATTURA|RICEVUTA|DOCUMENTO|TARGA|KM|VEICOLO|DESCRIZIONE|AUTO TARGATA|CHILOMETR)""")

private val importo = Regex("""(?<![\d.,])(\d{1,3}(?:[. ]\d{3})+|\d{1,6})[.,] ?(\d{2})(?![\d.,]*\d)""")
private fun importi(testo: String): List<Long> = importo.findAll(testo).map { m -> m.groupValues[1].filter { it.isDigit() }.toLong() * 100 + m.groupValues[2].toLong() }.toList()

private const val GIORNO = """(0?[1-9]|[12]\d|3[01])"""
private val dataInCifre = Regex("""(?<![\d.,/-])$GIORNO ?[/.\-] ?(0?[1-9]|1[0-2]) ?[/.\-] ?(20\d\d|\d\d)(?!\d|[.,/-]\d)""")
private val dataInversa = Regex("""(?<!\d)(20\d\d)-(0[1-9]|1[0-2])-(0[1-9]|[12]\d|3[01])(?!\d)""")
private val mesi = listOf("GENNAIO", "FEBBRAIO", "MARZO", "APRILE", "MAGGIO", "GIUGNO", "LUGLIO", "AGOSTO", "SETTEMBRE", "OTTOBRE", "NOVEMBRE", "DICEMBRE")
private val dataAParole = Regex("""(?<!\d)$GIORNO ([A-Z]{3,9})\.? (20\d\d)(?!\d)""")

private val dataGiusta = Regex("""DATA (DOC|FATT|RICEV|EMISS)|(FATTURA|RICEVUTA|DOCUMENTO|N|NR|NUM)\b.*\bDEL?\b|\b(FATTURA|RICEVUTA)\b""")
private val dataSola = Regex("""\b(DATA|DEL|LI)\b""")
private val dataSbagliata = Regex("""SCAD|IMMATRIC|NASCIT|NATO|PROSSIM|PAGAMENT|REVISIONE|DDT|D\.D\.T|ORDINE|VALID|GARANZIA|\bENTRO|CONSEGNA|STAMPA|TRASPORTO""")

private val kmEtichetta = Regex("""\b(KM|KM\.|KMS|CHILOMETR\w*|KILOMETR\w*|PERCORRENZA)(?![A-Z/])""")
private val kmSbagliati = Regex("""PROSSIM|OGNI|GARANZIA|\bENTRO|\bMESI\b|SCADENZA|KM/|/KM|CONSIGLI|DA FARE|INTERVALLO|TARIFFA|EURO|€""")
private val kmNumero = Regex("""(?<![\d.,/-])(\d{1,3}(?:[., ]\d{3})+|\d{3,7})(?![\d/]|[.,-]\d)""")

private val datiAuto = Regex("""\b(TARGA|TELAIO|VEICOLO|IMMATRICOLAZIONE)\b""")
private val numeroDaSolo = Regex("""\d{1,3}[.,]\d{3}|\d{4,6}""")

private val totaleCerto = Regex("""TOTALE (DEL )?(DOCUMENTO|FATTURA|RICEVUTA|COMPLESSIVO|GENERALE|IVATO|DA PAGARE|A PAGARE|DOVUTO|CONTO|IVA INCL\w*)|NETTO A PAGARE|IMPORTO TOTALE|IMPORTO DA PAGARE|TOT\.? ?(FATTURA|DOCUMENTO|DOC)\b""")
private val totaleSemplice = Regex("""\bTOTALE\b(?! ?(IMPONIB|IMPOST|IVA\b|MERCE|RIG|SCONT|NETTO|RICAMB|MANODOP|LAVOR|PREZZ|ORE|QT|PEZZ|MATERIAL|SERVIZ|ALIQ|ESENT|PARZ))""")

private val targaSuCarta = Regex("""(?<![A-Z0-9])([A-HJ-NPR-TV-Z]{2}) ?(\d{3}) ?([A-HJ-NPR-TV-Z]{2})(?![A-Z0-9])""")

private val parolaOfficina = Regex("""\b(AUTOFFICIN|OFFICIN|AUTORIPARAZ|RIPARAZ|AUTOCARROZZ|CARROZZ|AUTOSERVI|GARAGE|GOMM|PNEUMATIC|ELETTRAUTO|SERVICE|MOTOR|AUTORIMESS|REVISIONI|GPL|METANO|AUTOCENTRO|CONCESSIONARI|MECCANIC|TYRE|CAR\b)\w*""")
private val formaSocieta = Regex("""\bS\.? ?(R\.? ?L|N\.? ?C|A\.? ?S|P\.? ?A)\.?( |$|S)|F\.?LLI|\bDI [A-Z]{3,}""")
private val siglaSenzaPunto = Regex("""\b[Ss]\.([Rr]\.[Ll]|[Nn]\.[Cc]|[Aa]\.[Ss]|[Pp]\.[Aa])$""")
private val nonOfficina = Regex("""^VIA\b|^V\.|^VIALE|^PIAZZA|^CORSO|P\.? ?IVA|PARTITA|TEL\b|TEL\.|CELL|IBAN|BANCA|WWW|@|FATTURA|RICEVUTA|DOCUMENTO|CODICE|REGIME|MANODOPERA|DESCRIZ|SOSTITUZ|FILTRO|CONTROLLO|REVISIONE""")
private val fornitore = Regex("""CEDENTE|PRESTATORE|FORNITORE""")
private val denominazione = Regex("""^(DENOMINAZIONE|RAGIONE SOCIALE) ?[:.]? ?""")

private val soloConsigliati = Regex("""CONSIGLI|DA FARE|DA PREVEDERE|DA ESEGUIRE|PROSSIM|PREVENTIV|NON ESEGUIT|RACCOMANDA|DA SOSTITUIRE""")

/** Sotto questa fiducia un numero è quasi sempre sbagliato, di solito perché è scritto a mano: meglio il campo vuoto. */
private const val MINIMA = 50

private class Pagina(val righe: List<List<Cella>>) {
    private val celle = righe.flatten()

    /** La cella subito sopra, nella stessa colonna: in una tabella è l'intestazione. */
    private fun sopra(c: Cella): Cella? = celle.filter { it !== c && c.sotto(it, 4) && it.inColonna(c) }.maxByOrNull { it.centro }

    private fun rigaDi(c: Cella) = righe.first { c in it }

    /** Cosa c'è scritto prima di [inizio], nella stessa cella e in quella a sinistra. */
    private fun prima(c: Cella, inizio: Int): String {
        val vicina = rigaDi(c).lastOrNull { it.zona.destra <= c.zona.sinistra }
        return listOfNotNull(vicina?.maiuscolo?.takeIf { inizio < 25 }, c.maiuscolo.take(inizio)).joinToString(" ")
    }

    fun data(contesto: Contesto): Letto? {
        class Trovata(val data: LocalDate, val punti: Int, val fiducia: Int)
        val trovate = celle.flatMap { c ->
            date(c.maiuscolo).filter { (_, d) -> d <= contesto.oggi && (contesto.dal == null || d >= contesto.dal) }.map { (dove, d) ->
                val accanto = prima(c, dove).takeLast(60)
                // Solo se a sinistra non c'è già l'etichetta: sopra una data può esserci tutt'altro.
                val etichetta = if (dataSola.containsMatchIn(accanto) || dataSbagliata.containsMatchIn(accanto) || dataGiusta.containsMatchIn(accanto)) accanto else accanto + " " + sopra(c)?.maiuscolo.orEmpty()
                val punti = when {
                    dataSbagliata.containsMatchIn(etichetta) -> 0
                    dataGiusta.containsMatchIn(etichetta) -> 3
                    dataSola.containsMatchIn(etichetta) -> 2
                    else -> 1
                }
                Trovata(d, punti, c.fiducia)
            }
        }.filter { it.punti > 0 }
        val migliore = trovate.maxWithOrNull(compareBy({ it.punti }, { it.fiducia })) ?: return null
        val concorda = trovate.none { it.punti == migliore.punti && it.data != migliore.data }
        return Letto(ModuloAuto.cifre(migliore.data), migliore.punti >= 2 && concorda && migliore.fiducia >= 80)
    }

    private fun date(testo: String): List<Pair<Int, LocalDate>> {
        fun crea(dove: Int, g: String, m: Int, a: String) =
            ModuloAuto.data(g.padStart(2, '0') + m.toString().padStart(2, '0') + if (a.length == 2) "20$a" else a)?.let { dove to it }
        return dataInCifre.findAll(testo).mapNotNull { m -> crea(m.range.first, m.groupValues[1], m.groupValues[2].toInt(), m.groupValues[3]) }.toList() +
            dataInversa.findAll(testo).mapNotNull { m -> crea(m.range.first, m.groupValues[3], m.groupValues[2].toInt(), m.groupValues[1]) } +
            dataAParole.findAll(testo).mapNotNull { m ->
                val nome = m.groupValues[2]
                val mese = mesi.indexOfFirst { it == nome || nome.length in 3..4 && it.startsWith(nome) || nome.length >= 5 && unErrore(it, nome) }
                if (mese < 0) null else crea(m.range.first, m.groupValues[1], mese + 1, m.groupValues[3])
            }
    }

    fun km(credibili: (Int) -> Boolean): Letto? {
        class Trovati(val km: Int, val punti: Int, val fiducia: Int)
        fun numero(testo: String) = kmNumero.find(testo)?.value?.filter { it.isDigit() }?.toIntOrNull()?.takeIf { it in 100..1_500_000 }
        val trovati = celle.flatMap { c ->
            val riga = rigaDi(c)
            kmEtichetta.findAll(c.maiuscolo).mapNotNull { m ->
                if (kmSbagliati.containsMatchIn(riga.joinToString(" ") { it.maiuscolo })) return@mapNotNull null
                val dopo = c.maiuscolo.drop(m.range.last + 1)
                val accanto = riga.firstOrNull { it.zona.sinistra >= c.zona.destra }
                val attaccato = Regex("""^[ :.]*(PERCORSI|ATTUALI|VEICOLO|AUTO)?[ :.]*(?=\d)""").find(dopo)?.let { numero(dopo.drop(it.value.length).takeWhile { ch -> ch.isDigit() || ch in "., " }) }
                attaccato?.let { Trovati(it, 3, c.fiducia) }
                    ?: accanto?.takeIf { dopo.none(Char::isLetterOrDigit) && it.zona.sinistra - c.zona.destra < c.altezza * 12 }
                        ?.let { a -> numero(a.maiuscolo)?.takeIf { a.maiuscolo.first().isDigit() }?.let { Trovati(it, 3, a.fiducia) } }
                    ?: celle.filter { it.sotto(c, 4) && it.inColonna(c) }.minByOrNull { it.centro }?.let { s -> numero(s.maiuscolo)?.let { Trovati(it, 2, s.fiducia) } }
                    // "71.371 km": può essere anche "tagliando dei 30.000 km".
                    ?: numero(c.maiuscolo.take(m.range.first).takeLastWhile { it.isDigit() || it in "., " })?.let { Trovati(it, 1, c.fiducia) }
            }.toList()
        }
        // Un numero che non torna con le altre letture si propone solo se è scritto chiaro.
        val migliore = trovati.sortedWith(compareBy({ -it.punti }, { -it.fiducia }))
            .let { t -> t.firstOrNull { credibili(it.km) } ?: t.firstOrNull { it.punti >= 2 && it.fiducia >= 75 } }
            ?: return accantoAllaTarga().firstOrNull(credibili)?.let { Letto(it.toString(), false) }
        if (migliore.fiducia < MINIMA) return null
        val concordano = trovati.none { it.punti == migliore.punti && it.km != migliore.km }
        return Letto(migliore.km.toString(), migliore.punti >= 2 && migliore.fiducia >= 80 && concordano && credibili(migliore.km))
    }

    /** L'etichetta «Km» è piccola e a volte non si legge: un numero da solo nella riga dei dati dell'auto sono i km. */
    private fun accantoAllaTarga(): List<Int> = celle.filter { datiAuto.containsMatchIn(it.maiuscolo) || targaSuCarta.containsMatchIn(it.maiuscolo) }.flatMap { a ->
        celle.filter { c -> abs(c.centro - a.centro) < a.altezza || c.sotto(a, 3) }.flatMap { it.parole }
    }.filter { it.fiducia >= MINIMA && numeroDaSolo.matches(it.testo) }.mapNotNull { p -> p.testo.filter { it.isDigit() }.toIntOrNull() }.distinct()

    fun totale(): Letto? {
        val tutti = celle.flatMap { importi(it.testo) }.filter { it > 0 }
        fun torna(t: Long) = tutti.any { a -> a < t && (t - a) in tutti && (t - a) * 100 / a in 3..23 }
        class Trovato(val cent: Long, val punti: Int, val fiducia: Int)
        val trovati = celle.flatMap { c ->
            val certo = totaleCerto.find(c.maiuscolo)
            val m = certo ?: totaleSemplice.find(c.maiuscolo) ?: return@flatMap emptyList()
            val accanto = importi(c.testo.drop(m.range.last + 1)).map { it to c.fiducia } +
                rigaDi(c).filter { it.zona.sinistra >= c.zona.destra }.flatMap { a -> importi(a.testo).map { it to a.fiducia } }
            // Sotto si guarda solo con l'etichetta precisa: «Totale» da solo è anche la colonna dei prezzi.
            val valori = accanto.ifEmpty {
                if (certo == null) emptyList()
                else celle.filter { it.sotto(c, 4) && it.inColonna(c) }.sortedBy { it.centro }.firstNotNullOfOrNull { s -> importi(s.testo).map { it to s.fiducia }.ifEmpty { null } }.orEmpty()
            }
            valori.takeLast(1).map { (cent, f) -> Trovato(cent, if (certo != null) 3 else 2, f) }
        }.filter { it.cent > 0 }
        val migliore = trovati.maxWithOrNull(compareBy({ if (torna(it.cent)) 1 else 0 }, { it.punti }, { it.cent }))
        // Senza un'etichetta leggibile vale l'importo più alto, ma solo se i conti tornano o se non ce n'è un altro.
            ?: return tutti.maxOrNull()?.takeIf { torna(it) || somma(it) || tutti.distinct().size == 1 }?.let { Letto(euro(it), false) }
        // Una cifra letta male non si vede: è sicuro solo se lo confermano i conti o una seconda copia.
        val torna = torna(migliore.cent) || somma(migliore.cent)
        if (!torna && migliore.fiducia < MINIMA) return null
        val sicuro = torna || migliore.fiducia >= 80 && tutti.count { it == migliore.cent } >= 2 && migliore.cent == tutti.max()
        return Letto(euro(migliore.cent), sicuro)
    }

    /** I prezzi di più righe di seguito danno questo totale? */
    private fun somma(totale: Long): Boolean {
        val prezzi = righe.mapNotNull { r -> r.flatMap { importi(it.testo) }.lastOrNull() }
        return prezzi.indices.any { da -> prezzi.drop(da).runningReduce(Long::plus).drop(1).any { it == totale } }
    }

    private fun euro(cent: Long) = "${cent / 100},${(cent % 100).toString().padStart(2, '0')}"

    fun officina(note: List<String>): Letto? {
        val inizio = celle.minOfOrNull { it.centro } ?: return null
        val fine = celle.maxOf { it.centro }
        val testata = celle.filter { it.centro <= inizio + (fine - inizio) * 0.45f }
        // Già nello storico: si scrive come l'altra volta.
        note.firstOrNull { n -> semplice(n).filter(Char::isLetterOrDigit).let { s -> s.length >= 4 && testata.any { s in it.maiuscolo.filter(Char::isLetterOrDigit) } } }?.let { return Letto(it, true) }
        val etichetta = testata.firstOrNull { fornitore.containsMatchIn(it.maiuscolo) }
        if (etichetta != null) {
            testata.filter { it.sotto(etichetta, 9) && it.inColonna(etichetta) }.firstOrNull { denominazione.containsMatchIn(it.maiuscolo) }?.let { c ->
                val nome = c.testo.drop(denominazione.find(c.maiuscolo)!!.value.length)
                return pulito(nome)?.let { Letto(it, c.fiducia >= 70) }
            }
        }
        val alta = testata.map { it.altezza }.sorted().let { it[it.size / 2] }
        fun punti(c: Cella) = (if (parolaOfficina.containsMatchIn(c.maiuscolo)) 3 else 0) + (if (formaSocieta.containsMatchIn(c.maiuscolo)) 1 else 0) + (if (c.altezza > alta * 1.25f) 2 else 0)
        val migliore = testata.filter { c -> !nonOfficina.containsMatchIn(c.maiuscolo) && importi(c.testo).isEmpty() && c.maiuscolo.count { it.isDigit() } <= 3 &&
            lavoriIn(c.maiuscolo).isEmpty() && rigaDi(c).none { importi(it.testo).isNotEmpty() } && punti(c) >= 3
        }
            .maxByOrNull { punti(it) * 1000 - it.centro * 999 / (fine + 1) } ?: return null
        return pulito(migliore.testo)?.let { Letto(it, punti(migliore) >= 4 && migliore.fiducia >= 80) }
    }

    private fun pulito(nome: String): String? = nome.trim { !it.isLetterOrDigit() && it != '.' }.take(100)
        .replace(Regex("""\bF\. ?[IlL1|]{2}[i1]\b"""), "F.lli")
        // L'ultimo punto di «S.r.l.» si perde spesso.
        .let { if (siglaSenzaPunto.containsMatchIn(it)) "$it." else it }
        .takeIf { n -> n.count { it.isLetter() } >= 3 }

    fun targa(): String? = celle.firstNotNullOfOrNull { c -> targaSuCarta.find(c.maiuscolo)?.let { it.groupValues[1] + it.groupValues[2] + it.groupValues[3] } }

    fun lavori(): Set<String> = buildSet {
        var consigliati = false
        for (riga in righe) {
            val testo = riga.joinToString(" ") { it.maiuscolo }
            val conPrezzo = importi(testo).isNotEmpty()
            if (soloConsigliati.containsMatchIn(testo)) {
                // Un titolo vale per le righe sotto, finché non torna un prezzo.
                consigliati = !conPrezzo
                continue
            }
            if (conPrezzo) consigliati = false
            if (!consigliati) addAll(lavoriIn(testo))
        }
    }
}

/** I lavori scritti in una riga. Nel dubbio nessuno: un lavoro segnato per sbaglio sposta la sua scadenza. */
internal fun lavoriIn(riga: String): Set<String> {
    val parole = semplice(riga).split(Regex("[^A-Z0-9]+")).filter { it.isNotEmpty() }
    fun ha(vararg radici: String) = radici.any { r -> parole.any { it.startsWith(r) || r.length >= 6 && it.length >= r.length && unErrore(it.take(r.length), r) } }
    fun fila(a: String, b: String) = parole.zipWithNext().any { (x, y) -> x.startsWith(a) && y.startsWith(b) }
    val soloGuardato = ha("LIVELL", "RABBOCC", "VERIFICA", "CONTROLL", "PERDIT")
    val filtro = ha("FILTRO", "FILTR")
    // Esatto: a meno di un errore «filtro» e «filtri» sono uguali.
    val filtri = "FILTRI" in parole
    val gas = ha("GPL", "GAS", "METANO")
    return buildSet {
        fun segna(l: Lavoro) { add(l.codice) }
        if (ha("OLIO") && !soloGuardato && !ha("SMALT", "ESAUST", "FRENI", "COPPA", "GUARNIZ", "TAPPO", "RADIATOR")) {
            val delCambio = fila("OLIO", "CAMBIO") || ha("ATF", "TRASMISS")
            if (delCambio) segna(Lavoro.OLIO_CAMBIO)
            if (!delCambio && (filtro || ha("MOTORE", "CAMBIO", "SOSTITUZ", "TAGLIANDO") || parole.any { Regex("""\d{1,2}W\d{2}""").containsMatchIn(it) } || fila("5W", "") || fila("0W", "") || fila("10W", ""))) segna(Lavoro.OLIO_MOTORE)
        }
        if (filtro && !soloGuardato) {
            val abitacolo = ha("ABITACOL", "POLLINE", "ANTIPOLLIN", "CLIMA", "CARBONI")
            if (abitacolo) segna(Lavoro.FILTRO_ABITACOLO)
            // «Filtro aria abitacolo» è uno solo; «filtro aria, filtro abitacolo» e «filtri aria e abitacolo» sono due.
            if (ha("ARIA") && (!abitacolo || filtri || parole.count { it.startsWith("FILTR") } >= 2)) segna(Lavoro.FILTRO_ARIA)
            if (ha("GASOLIO", "CARBURANTE", "NAFTA")) segna(Lavoro.FILTRO_GASOLIO)
            if (gas && !ha("GASOLIO")) {
                val liquida = ha("LIQUID")
                if (liquida) segna(Lavoro.FILTRO_GPL_LIQUIDO)
                // «Filtri GPL», al plurale, sono tutti e due.
                if (!liquida || ha("GASSOS")) segna(Lavoro.FILTRI_GPL)
                if (!liquida && filtri && !ha("GASSOS")) segna(Lavoro.FILTRO_GPL_LIQUIDO)
            }
        }
        if (parole.any { it.startsWith("CANDEL") && !it.startsWith("CANDELET") } && !soloGuardato) segna(Lavoro.CANDELE)
        if (ha("DISTRIBUZ") && !soloGuardato) segna(Lavoro.DISTRIBUZIONE)
        if (ha("FRENI", "FRENO") && ha("LIQUIDO", "OLIO", "DOT") && !soloGuardato) segna(Lavoro.LIQUIDO_FRENI)
        if ((ha("ANTIGELO", "PARAFLU") || ha("LIQUIDO") && ha("RAFFREDD", "REFRIGER", "RADIATOR")) && !soloGuardato) segna(Lavoro.LIQUIDO_RAFFREDDAMENTO)
        if (ha("PASTIGLI") || ha("CONTROLL", "VERIFICA") && ha("FRENI", "FRENANT", "PNEUMATIC", "GOMME")) segna(Lavoro.PASTIGLIE_GOMME)
        if (ha("REVISIONE") && ha("MINISTER", "PERIODICA", "VEICOL", "AUTOVEICOL", "AUTO", "ANNUALE", "BIENNALE", "MCTC") && !ha("PRE", "BOMBOL", "MOTORE", "CAMBIO", "INIETTOR")) segna(Lavoro.REVISIONE)
        if (ha("BOMBOL") && ha("REVISIONE", "COLLAUDO", "SOSTITUZ")) segna(Lavoro.BOMBOLE_METANO)
        if (ha("SERBATOIO") && ha("GPL") && ha("SOSTITUZ", "NUOVO")) segna(Lavoro.SERBATOIO_GPL)
        if (ha("VALVOLE") && ha("REGISTRAZ", "GIOCO", "CONTROLL", "REGOLAZ") && !ha("PNEUMATIC", "GOMME")) segna(Lavoro.VALVOLE_GPL)
        if (ha("RIDUTTORE", "POLMONE") && (gas || ha("REVISIONE", "CONTROLL", "SOSTITUZ"))) segna(Lavoro.RIDUTTORE_GPL)
        if (ha("GOMME", "PNEUMATIC", "STAGIONAL", "RUOTE") && !ha("DEPOSITO", "CUSTODIA", "SMONTAGG")) {
            val (invernali, estive) = ha("INVERNAL") to ha("ESTIV")
            if (invernali && !estive) segna(Lavoro.GOMME_INVERNALI)
            if (estive && !invernali) segna(Lavoro.GOMME_ESTIVE)
        }
    }
}
