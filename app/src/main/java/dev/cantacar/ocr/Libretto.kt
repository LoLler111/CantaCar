package dev.cantacar.ocr

import dev.cantacar.data.Cambio
import dev.cantacar.data.Carburante
import dev.cantacar.modulo.Gas
import dev.cantacar.modulo.ModuloAuto
import java.time.LocalDate

data class Zona(val sinistra: Int, val alto: Int, val destra: Int, val basso: Int)

/** Una parola letta dal motore. [fiducia] va da 0 a 100. */
data class Parola(val testo: String, val zona: Zona, val fiducia: Int = 100) {
    // Niente testo: se un giorno finisse in un log non porterebbe con sé nomi e indirizzi.
    override fun toString() = "Parola($zona)"
}

/** I dati del libretto che l'app sa leggere. Nomi e indirizzi (campi C) non ci sono e non vanno aggiunti. */
enum class Dato { TARGA, IMMATRICOLAZIONE, MARCA, MODELLO, TELAIO, CILINDRATA, POTENZA, CARBURANTE, GAS, MOTORE, CAMBIO }

/**
 * Un valore già nel formato di [ModuloAuto]. Se non è [sicuro] va fatto controllare.
 *
 * @param zona dove sta nella foto, per rileggere meglio solo quel pezzo.
 */
data class Letto(val valore: String, val sicuro: Boolean, val zona: Zona? = null)

/** Quello che resta di un libretto: solo i campi richiesti, mai il testo intero. */
data class DatiLibretto(val campi: Map<Dato, Letto> = emptyMap(), val codici: Int = 0) {
    /**
     * Con meno di così la foto non è un libretto, oppure è venuta male: meglio rifarla. La pagina 3 da sola
     * ha pochi codici, ma «TIPO CAMBIO» c'è solo lì.
     */
    val leggibile: Boolean get() = codici >= 4 && campi.size >= 3 || Dato.CAMBIO in campi
}

/**
 * Dalle parole con la loro posizione ai campi, cercando i codici europei stampati tra parentesi, come
 * `(P.1) 1242`. Non sa niente del motore che ha letto le parole. I campi C si buttano per primi.
 */
fun leggiLibretto(parole: List<Parola>, oggi: LocalDate): DatiLibretto {
    val pezzi = parole.mapNotNull(::pezzo)
    val righe = pezzi.mapIndexedNotNull { i, p -> p.codice?.let { Riga(completa(it, p, pezzi), p.esatto, valore(pezzi, i)) } }
    val personali = righe.filter { it.codice.startsWith("C") }.flatMap { it.valore }.toSet()
    val utili = righe.filter { !it.codice.startsWith("C") }
    // Solo per ciò che si riconosce anche senza codice: targa e telaio.
    val sciolte = pezzi.filter { it.codice == null && it !in personali }

    fun cerca(codice: String, leggi: (Riga) -> Letto?): Letto? =
        utili.filter { it.codice == codice && it.valore.isNotEmpty() }.sortedByDescending { it.esatto }
            .mapNotNull(leggi).let { trovati -> trovati.firstOrNull { it.sicuro } ?: trovati.firstOrNull() }

    // Un codice letto male, ma con un valore che non può essere altro: va bene, da controllare.
    fun cercaOvunque(tranne: Set<String>, leggi: (Riga) -> Letto?): Letto? =
        utili.filter { it.codice !in tranne }.firstNotNullOfOrNull(leggi)?.copy(sicuro = false)

    val campi = buildMap {
        fun metti(dato: Dato, letto: Letto?) { if (letto != null) put(dato, letto) }
        metti(Dato.TARGA, targaVicina(pezzi) ?: cerca("A", ::targa) ?: sciolte.firstNotNullOfOrNull { targaSciolta(it) })
        metti(Dato.IMMATRICOLAZIONE, cerca("B") { data(it, oggi) } ?: cercaOvunque(immatricolazioneAttuale) { data(it, oggi) })
        metti(Dato.MARCA, cerca("D1", ::marca) ?: cercaOvunque(emptySet()) { r -> marca(r)?.takeIf { marcaNota(r) != null } })
        metti(Dato.MODELLO, cerca("D3") { modello(it, get(Dato.MARCA)?.valore) })
        metti(Dato.TELAIO, cerca("E", ::telaio) ?: sciolte.firstNotNullOfOrNull { telaioSciolto(it) })
        metti(Dato.CILINDRATA, cerca("P1") { numero(it, 400..8500) })
        metti(Dato.POTENZA, cerca("P2") { numero(it, 10..900) })
        metti(Dato.CARBURANTE, cerca("P3", ::carburante))
        metti(Dato.GAS, cerca("P3", ::gas))
        metti(Dato.MOTORE, cerca("P5", ::motore))
        metti(Dato.CAMBIO, cambio(sciolte))
    }
    return DatiLibretto(campi, righe.count { it.esatto })
}

/** Capovolta, una pagina dà sigle a caso: qualche parola lunga letta bene vuol dire che è già nel verso giusto. */
fun giaDritta(parole: List<Parola>): Boolean =
    parole.count { p -> p.fiducia >= 85 && p.testo.length >= 5 && p.testo.all { it.isLetter() } } >= 4

/** Riscontra targa, telaio o motore con la seconda lettura del solo valore: se concordano sono sicuri. */
fun Letto.riletto(dato: Dato, testo: String): Letto {
    val parole = listOf(Pezzo(null, false, testo, zona ?: return this, 100))
    val seconda = when (dato) {
        Dato.TARGA -> targa(Riga("A", true, parole))
        Dato.TELAIO -> telaio(Riga("E", true, parole))
        Dato.MOTORE -> motore(Riga("P5", true, parole))
        else -> null
    } ?: return copy(sicuro = false)
    return when {
        seconda.valore == valore -> copy(sicuro = seconda.sicuro)
        // Una delle due ha il formato giusto e l'altra no: vale quella, ma da controllare.
        dato == Dato.TELAIO && ModuloAuto.telaioInsolito(valore) && !ModuloAuto.telaioInsolito(seconda.valore) -> seconda.copy(sicuro = false, zona = zona)
        dato == Dato.TARGA && ModuloAuto.targaInsolita(valore) && !ModuloAuto.targaInsolita(seconda.valore) -> seconda.copy(sicuro = false, zona = zona)
        else -> copy(sicuro = false)
    }
}

private class Pezzo(val codice: String?, val esatto: Boolean, val testo: String, val zona: Zona, val fiducia: Int) {
    val altezza get() = zona.basso - zona.alto
    val centro get() = (zona.alto + zona.basso) / 2
}

private class Riga(val codice: String, val esatto: Boolean, val valore: List<Pezzo>) {
    val testo = valore.joinToString(" ") { it.testo }.uppercase()
    val sigla = testo.filter { it in 'A'..'Z' || it in '0'..'9' }
    val fiducia = valore.minOfOrNull { it.fiducia } ?: 0
    val zona = if (valore.isEmpty()) null else Zona(
        valore.minOf { it.zona.sinistra }, valore.minOf { it.zona.alto }, valore.maxOf { it.zona.destra }, valore.maxOf { it.zona.basso },
    )

    fun letto(valore: String, sicuro: Boolean, minima: Int = 70, codiceCerto: Boolean = esatto) =
        Letto(valore, sicuro && codiceCerto && fiducia >= minima, zona)
}

// (A) (P.1) (C.2.1), anche con il punto letto male o una parentesi persa; dopo può esserci già il valore.
private val conParentesi = Regex("""^[(\[{]([A-Za-z0-9])?(?:[.:,;-]{0,2}([0-9IlZ|]))?([.:,;-]{0,2}[0-9IlZ|])?[)\]}|](.*)$""")
private val senzaParentesi = Regex("""^[(\[{]?([A-Z])[.:,]([0-9])([.:,][0-9])?[)\]}]?$""")

/** Riconosce se una parola è un codice e, se ne ha uno attaccato, il pezzo di valore che lo segue. */
private fun pezzo(p: Parola): Pezzo? {
    val testo = p.testo.trim()
    if (testo.none { it.isLetterOrDigit() }) return null
    val trovato = conParentesi.find(testo) ?: senzaParentesi.find(testo) ?: return Pezzo(null, false, testo, p.zona, p.fiducia)
    val gruppi = trovato.groupValues
    val lettera = gruppi[1].uppercase()
    val numero = gruppi[2].replace(Regex("[Il|]"), "1").replace('Z', '2')
    // Tre parti le ha solo il blocco C (intestatario): qualunque lettera si sia letta.
    val codice = if (gruppi[3].isNotEmpty() || lettera == "C") "C" else when (lettera) {
        "8" -> if (numero.isEmpty()) "B" else lettera + numero
        "0" -> "D$numero"
        else -> lettera + numero
    }
    // `(8)` e `(0.3)` non esistono: sono per forza B e D.3. Invece D.1 e O.1 ci sono tutti e due.
    val esatto = codice == "B" || codice == "D3" || lettera == codice.take(1) && gruppi[2] == numero
    val resto = gruppi.getOrElse(4) { "" }.trim(' ', '-', ':')
    // Il valore attaccato al codice resta un pezzo del codice stesso: lo riprende [valore].
    return Pezzo(codice, esatto, resto, p.zona, p.fiducia)
}

/**
 * Se del codice si è persa la lettera, `(.3)` o `(5)`, la dice quello che gli sta sopra: i codici vanno in
 * ordine, quindi sotto `(D.2)` c'è `(D.3)`.
 */
private fun completa(codice: String, p: Pezzo, pezzi: List<Pezzo>): String {
    val numero = codice.singleOrNull()?.digitToIntOrNull() ?: return codice
    val sopra = pezzi.filter {
        it.codice?.length == 2 && it.centro < p.centro - p.altezza / 2 && p.centro - it.centro < p.altezza * 6 &&
            kotlin.math.abs(it.zona.sinistra - p.zona.sinistra) < p.altezza * 2
    }.maxByOrNull { it.centro }?.codice ?: return codice
    return if (sopra[0].isLetter() && numero - sopra[1].digitToInt() in 1..2) "${sopra[0]}$numero" else codice
}

/** Le parole a destra del codice [i], sulla stessa riga, fino al codice dopo. La foto può essere un po' storta. */
private fun valore(pezzi: List<Pezzo>, i: Int): List<Pezzo> {
    val codice = pezzi[i]
    val trovati = mutableListOf<Pezzo>()
    if (codice.testo.isNotEmpty()) trovati += codice
    var ultimo = codice
    while (true) {
        val h = ultimo.altezza
        val salto = if (ultimo === codice) h * 8 else h * 5
        val dopo = pezzi.filter {
            it !== ultimo && it.zona.sinistra > ultimo.zona.sinistra && it.zona.sinistra <= ultimo.zona.destra + salto &&
                kotlin.math.abs(it.centro - ultimo.centro) < h * 0.6
        }.minByOrNull { it.zona.sinistra } ?: break
        if (dopo.codice != null) break
        trovati += dopo
        ultimo = dopo
    }
    return trovati
}

private val cifraDa = mapOf('O' to '0', 'Q' to '0', 'D' to '0', 'I' to '1', 'L' to '1', 'Z' to '2', 'S' to '5', 'G' to '6', 'T' to '7', 'B' to '8')
private val letteraDa = mapOf('8' to 'B', '6' to 'G', '5' to 'S', '2' to 'Z', '4' to 'A', '0' to 'D', '1' to 'L', '7' to 'T')
private fun Char.comeCifra() = if (isDigit()) this else cifraDa[this] ?: this
private fun Char.comeLettera() = if (isDigit()) letteraDa[this] ?: this else this

/** Il formato AA000AA dice dove stanno lettere e cifre: così `LEGO1VD` torna `LE601VD`. */
private fun targaItaliana(s: String): String? {
    if (s.length != 7) return null
    val t = s.mapIndexed { i, c -> if (i in 2..4) c.comeCifra() else c.comeLettera() }.joinToString("")
    return t.takeIf { !ModuloAuto.targaInsolita(it) }
}

private fun targa(r: Riga): Letto? {
    val s = r.sigla
    targaItaliana(s)?.let { return r.letto(it, it == s) }
    // Un carattere letto due volte: `LEG6O1VD`.
    if (s.length == 8) {
        val doppio = (2..4).firstOrNull { s[it].comeCifra() == s[it + 1].comeCifra() }
        doppio?.let { targaItaliana(s.removeRange(it, it + 1)) }?.let { return r.letto(it, false) }
    }
    // Vecchia o straniera: va bene, ma si conferma. Letta a caso da un bordo o da una piega, no.
    return if (r.fiducia >= 10 && s.length in 5..9 && s.any { it.isDigit() }) r.letto(s, false) else null
}

/**
 * Il riquadro della targa è già stampato sul modulo e il valore si aggiunge dopo: spesso finisce più in alto
 * di `(A)`, a filo del bordo. Si cerca lì intorno, ma solo una targa nel formato giusto.
 */
private fun targaVicina(pezzi: List<Pezzo>): Letto? = pezzi.filter { it.codice == "A" && it.esatto }.flatMap { a ->
    val h = a.altezza
    pezzi.filter {
        it.codice == null && it.zona.sinistra >= a.zona.destra && it.zona.sinistra <= a.zona.destra + h * 8 && it.centro - a.centro in -h * 2..h
    }
}.mapNotNull { p -> targaSciolta(p)?.copy(sicuro = p.fiducia >= 70)?.let { it to p.fiducia } }.maxByOrNull { it.second }?.first

private fun targaSciolta(p: Pezzo): Letto? =
    p.testo.uppercase().takeIf { it.length == 7 && !ModuloAuto.targaInsolita(it) }?.let { Letto(it, false, p.zona) }

/** I, O e Q nei telai non esistono, e le ultime quattro posizioni sono cifre. */
private fun correggiTelaio(s: String): String = s.replace('O', '0').replace('Q', '0').replace('I', '1')
    .let { if (it.length == 17) it.take(13) + it.drop(13).map { c -> c.comeCifra() }.joinToString("") else it }

private fun telaio(r: Riga): Letto? {
    if (data.containsMatchIn(r.testo)) return null
    val s = correggiTelaio(r.sigla)
    return when {
        !ModuloAuto.telaioInsolito(s) && s.isNotEmpty() -> r.letto(s, true, 80)
        s.length in 6..20 && s.count { it.isDigit() } >= 4 -> r.letto(s, false)
        else -> null
    }
}

private fun telaioSciolto(p: Pezzo): Letto? = p.testo.uppercase()
    .takeIf { t -> t.length == 17 && t.all { it in 'A'..'Z' || it in '0'..'9' } && t.count { it.isDigit() } in 5..15 }
    ?.let { Letto(correggiTelaio(it), false, p.zona) }

/** (I) è la data del libretto attuale, spesso letta `(1)` o `()`: non è la prima immatricolazione. */
private val immatricolazioneAttuale = setOf("I", "1", "", "L", "T", "J")

private val data = Regex("""(\d{1,2})[^\dA-Z]{1,2}(\d{1,2})[^\dA-Z]{1,2}(\d{4})""")

private fun data(r: Riga, oggi: LocalDate): Letto? {
    val (g, m, a) = data.find(r.testo.map { if (it == 'O') '0' else if (it == 'I' || it == 'L') '1' else it }.joinToString(""))?.destructured ?: return null
    val cifre = g.padStart(2, '0') + m.padStart(2, '0') + a
    return ModuloAuto.data(cifre)?.takeIf { it <= oggi }?.let { r.letto(cifre, true) }
}

/** `1242`, `1.242`, `1242,00`, `51,50`: conta la parte intera, arrotondata. */
private fun numero(r: Riga, tra: IntRange): Letto? {
    val primo = Regex("""\d[\d.,]*""").find(r.testo.replace(Regex("""(\d) ?([.,]) ?(\d)"""), "$1$2$3"))?.value?.trimEnd('.', ',') ?: return null
    val parti = Regex("""^(.*?)(?:[.,](\d{1,2}))?$""").find(primo) ?: return null
    val intero = parti.groupValues[1].filter { it.isDigit() }.toIntOrNull() ?: return null
    val centesimi = parti.groupValues[2].padEnd(2, '0').toInt()
    val valore = if (centesimi >= 50) intero + 1 else intero
    return if (valore in tra) r.letto(valore.toString(), true) else null
}

/** Un GPL montato dopo può non esserci: se manca non vuol dire che l'auto non ce l'abbia. */
private fun gas(r: Riga): Letto? {
    val gas = when {
        listOf("GPL", "G.P.L", "PETROLIO LIQ").any { it in r.testo } -> Gas.GPL
        listOf("METANO", "CNG", "GAS NAT").any { it in r.testo } -> Gas.METANO
        else -> return null
    }
    return r.letto(gas.name, true, 60)
}

private fun carburante(r: Riga): Letto? {
    val t = r.testo
    fun ha(vararg pezzi: String) = pezzi.any { it in t }
    val corta = t.filter { !it.isWhitespace() }
    val benzina = ha("BENZ", "ENZIN") || corta.startsWith("B/") || corta.startsWith("B-")
    val gasolio = ha("GASOL", "ASOLIO", "DIESEL")
    val elettrica = ha("ELETT", "LETTR") || corta.endsWith("/E")
    val carburante = when {
        ha("IBRID") || elettrica && (benzina || gasolio) -> Carburante.IBRIDA
        elettrica -> Carburante.ELETTRICA
        benzina -> Carburante.BENZINA
        gasolio -> Carburante.DIESEL
        else -> return null
    }
    return r.letto(carburante.codice, true, 60)
}

private fun motore(r: Riga): Letto? = r.sigla.takeIf { it.length in 3..20 }
    // Quasi tutti i codici hanno una lettera: senza, può essere una J letta 3.
    ?.let { r.letto(it, it.any(Char::isLetter), 80) }

private val tipoCambio = Regex("""^TIPO CAMBIO (.+)$""")

/**
 * Il cambio non ha un codice: a pagina 3 c'è scritto `TIPO CAMBIO = MEC`. Serve anche «TIPO», perché sulle
 * etichette c'è pure «cambio di residenza». Le sigle non sono documentate: si fa sempre controllare.
 */
private fun cambio(pezzi: List<Pezzo>): Letto? = pezzi.filter { it.testo.uppercase().startsWith("TIPO") }.firstNotNullOfOrNull { tipo ->
    val riga = Riga("", false, listOf(tipo) + valore(pezzi, pezzi.indexOf(tipo)).filter { it !== tipo })
    val testo = parole(riga.testo).joinToString(" ").replace("TIPOCAMBIO", "TIPO CAMBIO")
    val sigle = tipoCambio.find(testo)?.groupValues?.get(1)?.split(' ') ?: return@firstNotNullOfOrNull null
    val cambio = when {
        // Prima gli automatici: «meccanico automatizzato» si guida senza frizione.
        sigle.any { it.startsWith("AUT") || it.startsWith("ROBOT") || it == "CVT" } -> Cambio.AUTOMATICO
        sigle[0].startsWith("MEC") || sigle[0].startsWith("MAN") -> Cambio.MANUALE
        else -> return@firstNotNullOfOrNull null
    }
    riga.letto(cambio.codice, false)
}

private val marche: List<Pair<String, List<String>>> = listOf(
    "Abarth", "Alfa Romeo", "Aston Martin", "Audi", "Bentley", "BMW", "BYD", "Cadillac", "Chevrolet", "Chrysler", "Citroen", "Cupra",
    "Dacia", "Daewoo", "Daihatsu", "Dodge", "DR", "DS", "Ferrari", "Fiat", "Ford", "Honda", "Hyundai", "Infiniti", "Innocenti", "Isuzu",
    "Iveco", "Jaguar", "Jeep", "Kia", "Lada", "Lamborghini", "Lancia", "Land Rover", "Lexus", "Ligier", "Lotus", "Mahindra", "Maserati",
    "Mazda", "Mercedes-Benz", "Mercedes", "MG", "Mini", "Mitsubishi", "Nissan", "Opel", "Peugeot", "Piaggio", "Polestar", "Porsche",
    "Renault", "Rover", "Saab", "Seat", "Skoda", "Smart", "SsangYong", "Subaru", "Suzuki", "Tata", "Tesla", "Toyota", "Volkswagen", "Volvo",
).map { it to parole(it) }.sortedByDescending { (nome, _) -> nome.length }

private fun parole(testo: String) = testo.uppercase().replace('Š', 'S').replace('Ë', 'E').split(Regex("[^A-Z0-9]+")).filter { it.isNotEmpty() }

private fun List<String>.contiene(altre: List<String>) = windowed(altre.size).any { it == altre }

private fun marcaNota(r: Riga): String? = parole(r.testo).let { lette -> marche.firstOrNull { (_, m) -> lette.contiene(m) }?.first }

private fun marca(r: Riga): Letto? {
    marcaNota(r)?.let { return r.letto(it, true, 50, codiceCerto = true) }
    // `(0.1)` può essere anche O.1 o J.1: senza una marca conosciuta non si inventa.
    if (!r.esatto) return null
    val lette = parole(r.testo)
    marche.firstOrNull { (_, m) -> m.size == 1 && m[0].length >= 4 && lette.any { unErrore(it, m[0]) } }?.let { return r.letto(it.first, false) }
    return nomeProprio(r.testo).takeIf { t -> t.count { it.isLetter() } >= 2 }?.let { r.letto(it, false) }
}

/** Le marche che chiamano i modelli con una lettera e una cifra: `A1`, `X3`, `C4`. */
private val letteraECifra = mapOf("Audi" to "AQSRE", "BMW" to "XZIM", "Citroen" to "C")

/**
 * Stampato, un 1 somiglia a una L: `A1` diventa `AL`. Dove dopo la lettera ci va per forza una cifra la si
 * rimette. `SL`, `CL` e simili sono modelli Mercedes veri: con le altre marche non si tocca niente.
 */
private fun conCifra(modello: String, marca: String?): String {
    val sigla = modello.substringBefore(' ')
    if (sigla.length != 2 || sigla[0] !in letteraECifra[marca].orEmpty()) return modello
    val cifra = sigla[1].comeCifra()
    return if (cifra.isDigit()) "${sigla[0]}$cifra" + modello.drop(2) else modello
}

private fun modello(r: Riga, marcaLetta: String?): Letto? {
    // Spesso la marca è ripetuta: «FIAT PANDA». Se però c'è solo quella (Smart, Mini) resta.
    val marca = marche.firstOrNull { (_, m) -> parole(r.testo).let { it.size > m.size && it.take(m.size) == m } }?.first
    val testo = if (marca != null) r.testo.drop(marca.length) else r.testo
    val letto = nomeProprio(testo).takeIf { t -> t.any { it.isLetterOrDigit() } } ?: return null
    val corretto = conCifra(letto, marca ?: marcaLetta)
    return r.letto(corretto, corretto == letto)
}

/** `GRANDE PUNTO` diventa `Grande Punto`; le sigle corte o con cifre (`C3`, `500X`, `CLK`) restano come sono. */
private fun nomeProprio(testo: String): String = testo.trim { !it.isLetterOrDigit() }.split(Regex("\\s+")).joinToString(" ") { p ->
    if (p.length <= 3 || p.any { it.isDigit() }) p else p.lowercase().replaceFirstChar { it.uppercase() }
}.take(40).trim()

/** Uguali a meno di un carattere cambiato, in più o in meno. */
internal fun unErrore(a: String, b: String): Boolean {
    if (kotlin.math.abs(a.length - b.length) > 1) return false
    val inizio = a.zip(b).takeWhile { (x, y) -> x == y }.size
    val fine = minOf(a.reversed().zip(b.reversed()).takeWhile { (x, y) -> x == y }.size, minOf(a.length, b.length) - inizio)
    return maxOf(a.length, b.length) - inizio - fine <= 1
}
