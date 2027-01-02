package dev.cantacar.modulo

import dev.cantacar.calcolo.Lavoro
import dev.cantacar.calcolo.PianoGenerico
import dev.cantacar.calcolo.Stato
import dev.cantacar.calcolo.scadenze
import dev.cantacar.data.Auto
import dev.cantacar.data.Cambio
import dev.cantacar.data.Carburante
import dev.cantacar.data.Componente
import dev.cantacar.data.Garage
import dev.cantacar.data.Intervento
import dev.cantacar.data.Lettura
import dev.cantacar.data.OrigineIntervallo
import dev.cantacar.data.StatoIniziale
import dev.cantacar.data.TipoComponente
import dev.cantacar.data.Voce
import java.time.DateTimeException
import java.time.LocalDate

enum class Gas(val tipo: TipoComponente?) { NO(null), GPL(TipoComponente.GPL), METANO(TipoComponente.METANO) }

enum class Risposta { FATTO, MAI_FATTO, NON_LO_SO }

/** L'ultima volta di un lavoro, come la sa l'utente: basta la data o i km. */
data class UltimaVolta(val risposta: Risposta = Risposta.NON_LO_SO, val data: String = "", val km: String = "")

enum class Passo { DATI, USO, LAVORI }

enum class Campo { NOME, CARBURANTE, KM, IMMATRICOLAZIONE, GAS, GAS_QUANDO, GAS_DATA, GAS_KM, BOMBOLE, GOMME }

/** Errori che fermano il modulo. Targa e telaio insoliti invece si segnalano e basta. */
enum class Errore {
    OBBLIGATORIO, SCEGLI, DATA_NON_VALIDA, DATA_FUTURA, PRIMA_DELL_IMMATRICOLAZIONE, PIU_DEI_KM_ATTUALI, SERVE_DATA_O_KM,
    SERVE_UN_LAVORO, COSTO_NON_VALIDO, SERVE_UN_INTERVALLO
}

/**
 * Quello che l'utente sta scrivendo per aggiungere o modificare un'auto. Kotlin puro: la fase OCR
 * riempirà gli stessi campi. Date e numeri sono solo cifre (`14052019`), i separatori li mette lo schermo.
 */
data class ModuloAuto(
    val nome: String = "",
    val carburante: Carburante? = null,
    /** Km attuali: solo per un'auto nuova. */
    val km: String = "",
    val immatricolazione: String = "",
    val marca: String = "",
    val modello: String = "",
    val targa: String = "",
    val telaio: String = "",
    val cilindrata: String = "",
    val potenzaKw: String = "",
    val codiceMotore: String = "",
    val cambio: Cambio? = null,
    val kmAnnui: String = "",
    val gas: Gas? = null,
    val gasDiFabbrica: Boolean? = null,
    val gasData: String = "",
    val gasKm: String = "",
    /** Scadenza letta sul cartellino delle bombole di metano. */
    val bombole: String = "",
    val gomme: Boolean? = null,
    /** Per codice del lavoro. Chi manca vale "Non lo so". */
    val lavori: Map<String, UltimaVolta> = emptyMap(),
) {
    /** Un'elettrica non ha un impianto a gas: la domanda non si fa. */
    val chiediGas: Boolean get() = carburante != Carburante.ELETTRICA
    private val gasScelto: Gas get() = if (chiediGas) gas ?: Gas.NO else Gas.NO

    fun ultimaVolta(lavoro: Lavoro): UltimaVolta = lavori[lavoro.codice] ?: UltimaVolta()

    /** @param kmAttuali l'ultima lettura quando si modifica un'auto, `null` se è nuova. */
    fun errori(passo: Passo, oggi: LocalDate, kmAttuali: Int? = null): Map<Campo, Errore> = buildMap {
        val dal = data(immatricolazione)
        when (passo) {
            Passo.DATI -> {
                if (nome.isBlank()) put(Campo.NOME, Errore.OBBLIGATORIO)
                if (carburante == null) put(Campo.CARBURANTE, Errore.SCEGLI)
                if (kmAttuali == null && km.isEmpty()) put(Campo.KM, Errore.OBBLIGATORIO)
                erroreData(immatricolazione, null, oggi)?.let { put(Campo.IMMATRICOLAZIONE, it) }
            }
            Passo.USO -> {
                if (gomme == null) put(Campo.GOMME, Errore.SCEGLI)
                if (chiediGas && gas == null) put(Campo.GAS, Errore.SCEGLI)
                if (gasScelto == Gas.NO) return@buildMap
                if (gasDiFabbrica == null) put(Campo.GAS_QUANDO, Errore.SCEGLI)
                if (gasDiFabbrica == false) {
                    erroreData(gasData, dal, oggi)?.let { put(Campo.GAS_DATA, it) }
                    erroreKm(gasKm, kmAttuali)?.let { put(Campo.GAS_KM, it) }
                }
                if (gasScelto == Gas.METANO) erroreData(bombole, null, null)?.let { put(Campo.BOMBOLE, it) }
            }
            Passo.LAVORI -> Unit
        }
    }

    /** L'errore di una risposta "Fatto", se c'è. */
    fun errore(lavoro: Lavoro, oggi: LocalDate): Errore? {
        val volta = ultimaVolta(lavoro)
        return when {
            volta.risposta != Risposta.FATTO -> null
            volta.data.isEmpty() && volta.km.isEmpty() -> Errore.SERVE_DATA_O_KM
            else -> erroreData(volta.data, data(immatricolazione), oggi) ?: erroreKm(volta.km, null)
        }
    }

    private fun erroreKm(testo: String, kmAttuali: Int?): Errore? {
        val valore = testo.toIntOrNull() ?: return null
        val massimo = kmAttuali ?: km.toIntOrNull() ?: return null
        return if (valore > massimo) Errore.PIU_DEI_KM_ATTUALI else null
    }

    /**
     * I lavori di cui chiedere l'ultima volta. Non si chiede ciò che si sa già: la revisione di un'auto
     * con meno di 4 anni, il serbatoio di un impianto recente, le date che non dipendono dall'ultima volta.
     */
    fun lavoriDaChiedere(oggi: LocalDate): List<Lavoro> {
        if (carburante == null) return emptyList()
        val garage = copy(lavori = emptyMap()).applica(Garage(), "auto", oggi, 0L)
        val giaNoti = garage.scadenze("auto", oggi)
            .filter { it.stato != Stato.DA_VERIFICARE || it.lavoro == Lavoro.BOMBOLE_METANO }
            .mapNotNull { it.lavoro }
        return garage.voci.mapNotNull { Lavoro.di(it.tipoLavoro) }.distinct() - giaNoti.toSet()
    }

    /**
     * Crea l'auto [autoId] con il suo piano, oppure ne aggiorna i dati. Modificando si aggiungono o si
     * spengono solo i lavori che cambiano davvero (es. da benzina a diesel): intervalli scritti
     * dall'utente, lavori spenti a mano e storico non si toccano.
     */
    fun applica(garage: Garage, autoId: String, oggi: LocalDate, adesso: Long): Garage {
        val prima = garage.auto.firstOrNull { it.id == autoId }
        val auto = datiAuto(prima ?: Auto(autoId, "", checkNotNull(carburante)))
            .let { if (it == prima) it else it.copy(updatedAt = adesso) }
        var g = garage.conAuto(auto)
        g = g.conPiano(auto, Garage.componentePrincipale(auto), prima, adesso)
        g = conImpianto(g, auto, adesso)
        g = conGomme(g, auto, oggi, adesso)
        if (prima == null) {
            km.toIntOrNull()?.let { g = g.con(Lettura(Garage.nuovoId(), autoId, oggi, it, updatedAt = adesso)) }
            g = conUltimiLavori(g, autoId, adesso)
        }
        return g
    }

    private fun datiAuto(base: Auto) = base.copy(
        nome = nome.trim(),
        carburante = carburante ?: base.carburante,
        marca = marca.oNull(),
        modello = modello.oNull(),
        targa = targa.oNull(),
        telaio = telaio.oNull(),
        immatricolazione = data(immatricolazione),
        cilindrata = cilindrata.toIntOrNull(),
        potenzaKw = potenzaKw.toIntOrNull(),
        codiceMotore = codiceMotore.oNull(),
        cambio = cambio,
        kmAnnui = kmAnnui.toIntOrNull(),
    )

    private fun conImpianto(garage: Garage, auto: Auto, adesso: Long): Garage {
        var g = garage
        val (uguali, daTogliere) = garage.impianti(auto.id).partition { it.tipo == gasScelto.tipo }
        for (vecchio in daTogliere) {
            g = g.copy(
                componenti = g.componenti - vecchio,
                eliminati = g.eliminati + (vecchio.id to adesso),
                voci = g.voci.map { if (it.componenteId == vecchio.id && it.attiva) it.copy(attiva = false, updatedAt = adesso) else it },
            )
        }
        val tipo = gasScelto.tipo ?: return g
        val prima = uguali.firstOrNull()
        val impianto = (prima ?: Componente(Garage.nuovoId(), auto.id, tipo)).copy(
            dataInizio = if (gasDiFabbrica == true) auto.immatricolazione else data(gasData),
            kmInizio = if (gasDiFabbrica == true) 0 else gasKm.toIntOrNull(),
        )
        if (impianto != prima) g = g.con(impianto.copy(updatedAt = adesso))
        g = g.conPiano(auto, impianto, auto.takeIf { prima != null }, adesso)

        val voce = g.voci.firstOrNull { it.componenteId == impianto.id && it.tipoLavoro == Lavoro.BOMBOLE_METANO.codice }
        val scadenza = data(bombole)
        if (voce != null && voce.scadenzaFissa != scadenza) {
            val origine = if (scadenza != null) OrigineIntervallo.UTENTE else OrigineIntervallo.GENERICO
            g = g.con(voce.copy(scadenzaFissa = scadenza, origine = origine, updatedAt = adesso))
        }
        return g
    }

    private fun conGomme(garage: Garage, auto: Auto, oggi: LocalDate, adesso: Long): Garage {
        val vuole = gomme == true
        if (vuole == garage.haGomme(auto.id)) return garage
        if (!vuole) {
            return garage.copy(voci = garage.voci.map { if (it.diGomme(auto.id) && it.attiva) it.copy(attiva = false, updatedAt = adesso) else it })
        }
        return PianoGenerico.gommeStagionali(auto, oggi, adesso).fold(garage) { g, nuova ->
            val vecchia = g.voci.firstOrNull { it.autoId == auto.id && it.tipoLavoro == nuova.tipoLavoro } ?: return@fold g.con(nuova)
            // Riaccesa dopo anni: il giorno resta quello scelto, dalla prossima stagione.
            val giorno = vecchia.scadenzaFissa?.let { d -> generateSequence(d) { it.plusYears(1) }.first { it >= oggi } }
            g.con(vecchia.copy(attiva = true, scadenzaFissa = giorno ?: nuova.scadenzaFissa, updatedAt = adesso))
        }
    }

    private fun conUltimiLavori(garage: Garage, autoId: String, adesso: Long): Garage {
        val risposte = garage.voci.filter { it.autoId == autoId }.groupBy { it.tipoLavoro }
            .mapNotNull { (tipo, voci) -> lavori[tipo]?.let { it to voci } }
        var g = garage
        for ((volta, voci) in risposte) {
            if (volta.risposta == Risposta.MAI_FATTO) {
                voci.forEach { g = g.con(it.copy(statoIniziale = StatoIniziale.MAI_FATTO, updatedAt = adesso)) }
            }
        }
        // Lavori dello stesso giorno e agli stessi km: un solo passaggio in officina.
        risposte.filter { it.first.risposta == Risposta.FATTO }
            .groupBy({ (volta, _) -> data(volta.data) to volta.km.toIntOrNull() }, { (_, voci) -> voci })
            .forEach { (quando, voci) ->
                val (data, km) = quando
                if (data != null || km != null) {
                    g = g.con(Intervento(Garage.nuovoId(), autoId, data, km, voci.flatten().map { it.id }, updatedAt = adesso))
                }
            }
        return g
    }

    /** Valori semplici per ritrovare il modulo se Android chiude l'app mentre si cerca il libretto. */
    fun salva(): List<String> = listOf(
        nome, carburante?.codice.orEmpty(), km, immatricolazione, marca, modello, targa, telaio, cilindrata, potenzaKw,
        codiceMotore, cambio?.codice.orEmpty(), kmAnnui, gas?.name.orEmpty(), gasDiFabbrica.testo(), gasData, gasKm,
        bombole, gomme.testo(),
    ) + lavori.flatMap { (lavoro, volta) -> listOf(lavoro, volta.risposta.name, volta.data, volta.km) }

    companion object {
        private const val CAMPI = 19

        fun leggi(salvato: List<String>): ModuloAuto {
            val v = salvato.iterator()
            return ModuloAuto(
                nome = v.next(),
                carburante = v.next().let { c -> Carburante.entries.firstOrNull { it.codice == c } },
                km = v.next(),
                immatricolazione = v.next(),
                marca = v.next(),
                modello = v.next(),
                targa = v.next(),
                telaio = v.next(),
                cilindrata = v.next(),
                potenzaKw = v.next(),
                codiceMotore = v.next(),
                cambio = v.next().let { c -> Cambio.entries.firstOrNull { it.codice == c } },
                kmAnnui = v.next(),
                gas = v.next().let { c -> Gas.entries.firstOrNull { it.name == c } },
                gasDiFabbrica = v.next().toBooleanStrictOrNull(),
                gasData = v.next(),
                gasKm = v.next(),
                bombole = v.next(),
                gomme = v.next().toBooleanStrictOrNull(),
                lavori = salvato.drop(CAMPI).chunked(4).associate { (lavoro, risposta, data, km) ->
                    lavoro to UltimaVolta(Risposta.entries.firstOrNull { it.name == risposta } ?: Risposta.NON_LO_SO, data, km)
                },
            )
        }

        /** Il modulo già compilato di un'auto esistente; `null` se non c'è. */
        fun di(garage: Garage, autoId: String): ModuloAuto? {
            val auto = garage.auto.firstOrNull { it.id == autoId } ?: return null
            val impianto = garage.impianti(autoId).firstOrNull()
            val diFabbrica = impianto?.let { it.kmInizio == 0 }
            val bombole = garage.voci.firstOrNull { it.componenteId == impianto?.id && it.tipoLavoro == Lavoro.BOMBOLE_METANO.codice }
            return ModuloAuto(
                nome = auto.nome,
                carburante = auto.carburante,
                immatricolazione = cifre(auto.immatricolazione),
                marca = auto.marca.orEmpty(),
                modello = auto.modello.orEmpty(),
                targa = auto.targa.orEmpty(),
                telaio = auto.telaio.orEmpty(),
                cilindrata = auto.cilindrata?.toString().orEmpty(),
                potenzaKw = auto.potenzaKw?.toString().orEmpty(),
                codiceMotore = auto.codiceMotore.orEmpty(),
                cambio = auto.cambio,
                kmAnnui = auto.kmAnnui?.toString().orEmpty(),
                gas = Gas.entries.first { it.tipo == impianto?.tipo },
                gasDiFabbrica = diFabbrica,
                gasData = if (diFabbrica == false) cifre(impianto.dataInizio) else "",
                gasKm = if (diFabbrica == false) impianto.kmInizio?.toString().orEmpty() else "",
                bombole = cifre(bombole?.scadenzaFissa),
                gomme = garage.haGomme(autoId),
            )
        }

        /** @param dal immatricolazione dell'auto. @param al di solito oggi; `null` se la data può essere futura. */
        fun erroreData(testo: String, dal: LocalDate?, al: LocalDate?): Errore? {
            if (testo.isEmpty()) return null
            val data = data(testo) ?: return Errore.DATA_NON_VALIDA
            return when {
                al != null && data > al -> Errore.DATA_FUTURA
                dal != null && data < dal -> Errore.PRIMA_DELL_IMMATRICOLAZIONE
                else -> null
            }
        }

        /** Da `14052019` a una data; `null` se incompleta o inesistente (31/02). */
        fun data(cifre: String): LocalDate? {
            if (cifre.length != 8) return null
            val anno = cifre.substring(4).toIntOrNull()?.takeIf { it >= 1900 } ?: return null
            return try {
                LocalDate.of(anno, cifre.substring(2, 4).toInt(), cifre.substring(0, 2).toInt())
            } catch (_: DateTimeException) {
                null
            }
        }

        fun cifre(data: LocalDate?): String =
            data?.let { "%02d%02d%04d".format(java.util.Locale.ROOT, it.dayOfMonth, it.monthValue, it.year) }.orEmpty()

        /** 17 caratteri, senza I, O e Q. Le auto di prima degli anni '80 possono averne meno. */
        fun telaioInsolito(telaio: String): Boolean =
            telaio.isNotEmpty() && !Regex("[A-HJ-NPR-Z0-9]{17}").matches(telaio)

        /** Diversa da AA000AA, il formato italiano dal 1994: può essere vecchia, straniera o prova. */
        fun targaInsolita(targa: String): Boolean =
            targa.isNotEmpty() && !Regex("[A-HJ-NPR-TV-Z]{2}[0-9]{3}[A-HJ-NPR-TV-Z]{2}").matches(targa)

        private fun Garage.impianti(autoId: String) =
            componenti.filter { it.autoId == autoId && (it.tipo == TipoComponente.GPL || it.tipo == TipoComponente.METANO) }

        private fun Voce.diGomme(autoId: String) = this.autoId == autoId &&
            (tipoLavoro == Lavoro.GOMME_INVERNALI.codice || tipoLavoro == Lavoro.GOMME_ESTIVE.codice)

        private fun Garage.haGomme(autoId: String) = voci.any { it.attiva && it.diGomme(autoId) }

        /** Aggiunge i lavori mancanti e spegne quelli che con i dati di [prima] c'erano e ora non più. */
        private fun Garage.conPiano(auto: Auto, componente: Componente, prima: Auto?, adesso: Long): Garage {
            val attese = PianoGenerico.voci(auto, componente, adesso)
            val vecchie = prima?.let { p -> PianoGenerico.voci(p, componente).map { it.tipoLavoro } }.orEmpty().toSet()
            val presenti = voci.filter { it.componenteId == componente.id }.associateBy { it.tipoLavoro }
            var g = this
            for (voce in attese) {
                val presente = presenti[voce.tipoLavoro]
                if (presente == null) {
                    g = g.con(voce)
                } else if (!presente.attiva && voce.tipoLavoro !in vecchie) {
                    g = g.con(presente.copy(attiva = true, updatedAt = adesso))
                }
            }
            for (tipo in vecchie - attese.map { it.tipoLavoro }.toSet()) {
                presenti[tipo]?.takeIf { it.attiva }?.let { g = g.con(it.copy(attiva = false, updatedAt = adesso)) }
            }
            return g
        }

        internal fun String.oNull(): String? = trim().ifEmpty { null }
        private fun Boolean?.testo(): String = this?.toString().orEmpty()
    }
}
