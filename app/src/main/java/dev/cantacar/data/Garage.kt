package dev.cantacar.data

import java.time.LocalDate
import java.util.UUID

/** Un valore salvato nel JSON con un codice fisso: rinominare la costante Kotlin non cambia i dati. */
interface Codificato {
    val codice: String
}

/** GPL e metano non sono qui: sono sempre un [Componente], anche se montati in fabbrica. */
enum class Carburante(override val codice: String) : Codificato {
    BENZINA("benzina"), DIESEL("diesel"), IBRIDA("ibrida"), ELETTRICA("elettrica"), ALTRO("altro")
}

enum class Cambio(override val codice: String) : Codificato {
    MANUALE("manuale"), AUTOMATICO("automatico")
}

enum class OrigineLettura(override val codice: String) : Codificato {
    MANO("mano"),
    FOTO("foto"),

    /** Ricavata da un [Intervento] con data e km (vedi [Garage.lettureDi]): non si salva. */
    INTERVENTO("intervento"),
}

enum class TipoComponente(override val codice: String) : Codificato {
    AUTO("auto"), GPL("gpl"), METANO("metano"), ALTRO("altro")
}

/**
 * Da dove arriva un intervallo. Un piano specifico futuro ([CASA]) potrà sostituire solo i valori
 * [GENERICO], mai quelli scritti dall'utente.
 */
enum class OrigineIntervallo(override val codice: String) : Codificato {
    GENERICO("generico"), UTENTE("utente"), CASA("casa")
}

/** Chi ha indicato all'utente un intervallo [OrigineIntervallo.UTENTE]. Serve solo a ricordarlo: nel calcolo valgono uguale. */
enum class Fonte(override val codice: String) : Codificato {
    /** Il libretto di manutenzione dell'auto o dell'impianto. */
    COSTRUTTORE("costruttore"),
    OFFICINA("officina"),
    IO("io"),
}

/** Cosa si sa di una voce senza interventi. "Fatto" non è qui: è un [Intervento]. */
enum class StatoIniziale(override val codice: String) : Codificato {
    /** Si conta dall'inizio del componente. */
    MAI_FATTO("mai"),

    /** Da verificare: mai una data inventata. */
    NON_LO_SO("ignoto"),
}

/** Ogni elemento salvato: [id] e [updatedAt] (epoch millis) servono alla sincronizzazione. */
interface Elemento {
    val id: String
    val updatedAt: Long
}

data class Auto(
    override val id: String,
    val nome: String,
    val carburante: Carburante,
    val marca: String? = null,
    val modello: String? = null,
    val targa: String? = null,
    val telaio: String? = null,
    val immatricolazione: LocalDate? = null,
    val cilindrata: Int? = null,
    val potenzaKw: Int? = null,
    val codiceMotore: String? = null,
    val cambio: Cambio? = null,
    /** Km all'anno dichiarati, usati per la stima finché mancano le letture. */
    val kmAnnui: Int? = null,
    /** Venduta o non più usata: lo storico resta, gli avvisi no. */
    val archiviata: Boolean = false,
    /** Nel cestino da questo momento (epoch millis). */
    val eliminataIl: Long? = null,
    override val updatedAt: Long = 0L,
) : Elemento

/** Km letti davvero sul quadro. Una stima non diventa mai una lettura. */
data class Lettura(
    override val id: String,
    val autoId: String,
    val data: LocalDate,
    val km: Int,
    val origine: OrigineLettura = OrigineLettura.MANO,
    override val updatedAt: Long = 0L,
) : Elemento

/** Una parte dell'auto con la sua partenza: l'auto stessa, un impianto montato dopo, un motore sostituito. */
data class Componente(
    override val id: String,
    val autoId: String,
    val tipo: TipoComponente,
    val nome: String? = null,
    val dataInizio: LocalDate? = null,
    val kmInizio: Int? = null,
    override val updatedAt: Long = 0L,
) : Elemento

/** Un lavoro del piano di manutenzione. */
data class Voce(
    override val id: String,
    val autoId: String,
    val componenteId: String,
    /** Codice fisso del lavoro (es. `candele`): lega la stessa lavorazione tra moduli e piani diversi. */
    val tipoLavoro: String,
    /** Nome scritto dall'utente, per i lavori personali. */
    val nome: String? = null,
    val ogniKm: Int? = null,
    val ogniMesi: Int? = null,
    /**
     * Data che non dipende da quando si è fatto il lavoro: bombole, assicurazione, cambio gomme. Con
     * [ogniMesi] si ripete sempre in quel giorno.
     */
    val scadenzaFissa: LocalDate? = null,
    val origine: OrigineIntervallo = OrigineIntervallo.GENERICO,
    val fonte: Fonte? = null,
    val attiva: Boolean = true,
    /** "Chiedi in officina l'intervallo per il tuo motore". */
    val promemoriaSenzaIntervallo: Boolean = false,
    val statoIniziale: StatoIniziale = StatoIniziale.NON_LO_SO,
    override val updatedAt: Long = 0L,
) : Elemento

/** Un lavoro fatto. Senza [voci] è una riparazione fuori dal piano, spiegata da [descrizione]. */
data class Intervento(
    override val id: String,
    val autoId: String,
    val data: LocalDate? = null,
    val km: Int? = null,
    /** Id delle [Voce] chiuse. Può contenere voci eliminate: lo storico non si tocca. */
    val voci: List<String> = emptyList(),
    val descrizione: String? = null,
    val costoCentesimi: Long? = null,
    val officina: String? = null,
    val nota: String? = null,
    /** Nome del file della foto. */
    val foto: String? = null,
    override val updatedAt: Long = 0L,
) : Elemento

/** Tutti i dati dell'app. Immutabile: le modifiche passano da [GarageRepository]. */
data class Garage(
    val auto: List<Auto> = emptyList(),
    val letture: List<Lettura> = emptyList(),
    val componenti: List<Componente> = emptyList(),
    val voci: List<Voce> = emptyList(),
    val interventi: List<Intervento> = emptyList(),
    /** Elementi eliminati per sempre (id → epoch millis): così non tornano dalla sincronizzazione. */
    val eliminati: Map<String, Long> = emptyMap(),
) {
    /**
     * Aggiunge l'auto o sostituisce quella con lo stesso id, e tiene allineato il suo componente
     * principale, che parte sempre dall'immatricolazione a 0 km.
     */
    fun conAuto(nuova: Auto): Garage = copy(
        auto = auto.con(nuova),
        componenti = componenti.con(componentePrincipale(nuova)),
    )

    fun con(lettura: Lettura): Garage = copy(letture = letture.con(lettura))
    fun con(componente: Componente): Garage = copy(componenti = componenti.con(componente))
    fun con(voce: Voce): Garage = copy(voci = voci.con(voce))
    fun con(intervento: Intervento): Garage = copy(interventi = interventi.con(intervento))

    /**
     * Le letture dell'auto in ordine di data, non di inserimento. Comprende i km scritti negli
     * interventi: ricavarli qui invece di salvarli due volte li tiene sempre uguali.
     */
    fun lettureDi(autoId: String): List<Lettura> {
        val daInterventi = interventi.mapNotNull { i ->
            if (i.autoId != autoId || i.data == null || i.km == null) return@mapNotNull null
            Lettura(i.id, autoId, i.data, i.km, OrigineLettura.INTERVENTO, i.updatedAt)
        }
        return (letture.filter { it.autoId == autoId } + daInterventi).sortedWith(compareBy({ it.data }, { it.km }))
    }

    /** L'ultima per data; nello stesso giorno, quella con più km. */
    fun ultimaLettura(autoId: String): Lettura? = lettureDi(autoId).lastOrNull()

    /**
     * La lettura che contraddice [km] in [data]: una precedente più alta o una successiva più bassa.
     * Non è per forza un errore (quadro sostituito): si segnala e si chiede conferma.
     */
    fun letturaInContrasto(autoId: String, data: LocalDate, km: Int): Lettura? {
        val (prima, dopo) = lettureDi(autoId).partition { it.data <= data }
        return prima.filter { it.km > km }.maxByOrNull { it.km } ?: dopo.filter { it.km < km }.minByOrNull { it.km }
    }

    companion object {
        fun nuovoId(): String = UUID.randomUUID().toString()

        /** Id fisso, così il componente principale si può sempre ricostruire dall'auto. */
        fun idComponentePrincipale(autoId: String): String = "$autoId-auto"

        fun componentePrincipale(auto: Auto) = Componente(
            id = idComponentePrincipale(auto.id),
            autoId = auto.id,
            tipo = TipoComponente.AUTO,
            dataInizio = auto.immatricolazione,
            kmInizio = 0,
            updatedAt = auto.updatedAt,
        )

        private fun <T : Elemento> List<T>.con(nuovo: T): List<T> =
            if (any { it.id == nuovo.id }) map { if (it.id == nuovo.id) nuovo else it } else this + nuovo
    }
}
