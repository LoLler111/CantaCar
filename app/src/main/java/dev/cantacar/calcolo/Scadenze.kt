package dev.cantacar.calcolo

import dev.cantacar.data.Componente
import dev.cantacar.data.Garage
import dev.cantacar.data.Intervento
import dev.cantacar.data.OrigineIntervallo
import dev.cantacar.data.StatoIniziale
import dev.cantacar.data.TipoComponente
import dev.cantacar.data.Voce
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** In ordine di urgenza, che è anche l'ordine nella scheda dell'auto. */
enum class Stato { SCADUTO, IN_SCADENZA, IN_ORDINE, DA_VERIFICARE }

/** Perché una scadenza è [Stato.DA_VERIFICARE]: l'app non inventa mai una data. */
enum class Motivo {
    /** Non si sa quando è stato fatto l'ultima volta. */
    NON_LO_SO,

    /** Non c'è un intervallo: da chiedere in officina, o una data da copiare dal cartellino. */
    SENZA_INTERVALLO,

    /** Si sa che è stato fatto, ma non la data o i km che servono al conto. */
    MANCA_LA_PARTENZA,

    /** La data scritta dall'utente è stata rispettata e non si ripete: serve quella nuova. */
    SERVE_NUOVA_DATA,

    /** Scade a km e l'auto non ha nessuna lettura. */
    MANCANO_I_KM,
}

/** Da dove parte il conto. Una delle due parti può mancare. */
data class Partenza(val data: LocalDate?, val km: Int?, val daIntervento: Boolean)

/** La prossima volta di un lavoro, che può riunire voci di moduli diversi (candele: benzina e GPL). */
data class Scadenza(
    /** La voce da cui viene l'intervallo usato. */
    val voce: Voce,
    /** Tutte le voci attive dello stesso lavoro, [voce] compresa: un solo "Fatto" le chiude tutte. */
    val voci: List<Voce>,
    val stato: Stato,
    val motivo: Motivo? = null,
    val partenza: Partenza? = null,
    val km: Int? = null,
    val data: LocalDate? = null,
    /** Quando si arriva a [km], stimato: da mostrare sempre con "circa". */
    val dataStimata: LocalDate? = null,
    /** `true` se arrivano prima i km, `false` se arriva prima la data. */
    val vinconoIKm: Boolean = false,
    /** Dall'ultima lettura vera, negativi se superati. */
    val kmMancanti: Int? = null,
    /** Negativi se la data è passata. */
    val giorniMancanti: Long? = null,
    /** Superato solo secondo la stima: chiedere i km prima di dire che è scaduto. */
    val aggiornaKm: Boolean = false,
) {
    val lavoro: Lavoro? get() = Lavoro.di(voce.tipoLavoro)
    val legge: Boolean get() = lavoro?.legge == true

    /** La prima tra data e data stimata, per ordinare. */
    val dataPrevista: LocalDate? get() = listOfNotNull(data, dataStimata).minOrNull()
}

/** Lo stesso lavoro in due moduli (candele: benzina e GPL) è un lavoro solo; quelli personali restano separati. */
val Voce.chiave: String get() = if (tipoLavoro == Lavoro.PERSONALE) id else tipoLavoro

/** Gli interventi che valgono per il lavoro di [voce], anche se segnati su una voce spenta o di un altro modulo. */
fun Garage.interventiDi(voce: Voce): List<Intervento> {
    val id = voci.filter { it.autoId == voce.autoId && it.chiave == voce.chiave }.mapTo(HashSet()) { it.id }
    return interventi.filter { i -> i.autoId == voce.autoId && i.voci.any { it in id } }
}

/** "In scadenza" da qui in poi (scelta dell'utente del 30/12/2026). */
const val SOGLIA_GIORNI = 30L
const val SOGLIA_KM = 1_000

/**
 * Le scadenze di un'auto in ordine: scadute, in scadenza, le altre per data prevista, da verificare.
 * Funzione pura: dipende solo dai dati e da [oggi].
 */
fun Garage.scadenze(autoId: String, oggi: LocalDate): List<Scadenza> {
    if (auto.none { it.id == autoId }) return emptyList()
    val calcolo = Calcolo(this, autoId, oggi)
    return voci
        .filter { it.autoId == autoId && it.attiva }
        .groupBy { it.chiave }
        .values.map(calcolo::scadenza)
        .sortedWith(
            compareBy<Scadenza> { it.stato }
                .thenBy(nullsLast()) { it.dataPrevista }
                .thenBy(nullsLast()) { it.kmMancanti },
        )
}

private class Calcolo(private val garage: Garage, private val autoId: String, private val oggi: LocalDate) {

    private val componenti = garage.componenti.filter { it.autoId == autoId }.associateBy { it.id }
    private val principale = componenti[Garage.idComponentePrincipale(autoId)]
    private val stima = StimaKm.di(garage, autoId)

    fun scadenza(voci: List<Voce>): Scadenza {
        val lavoro = Lavoro.di(voci.first().tipoLavoro)
        // Un valore scritto dall'utente vince su tutto; tra più valori vale il più corto.
        val usate = voci.filter { it.origine == OrigineIntervallo.UTENTE && it.haIntervallo }.ifEmpty { voci }
        val voce = usate.minWith(
            compareBy<Voce, Int?>(nullsLast()) { it.ogniKm }.thenBy(nullsLast()) { it.ogniMesi },
        )
        if (usate.none { it.haIntervallo }) {
            return Scadenza(voce, voci, Stato.DA_VERIFICARE, Motivo.SENZA_INTERVALLO, partenza(voci, lavoro))
        }

        val partenza = partenza(voci, lavoro)
        val ultima = partenza?.takeIf { it.daIntervento }?.data
        val km = partenza?.km?.let { inizio ->
            usate.mapNotNull { it.ogniKm }.minOrNull()?.let { (inizio.toLong() + it).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() }
        }
        val data = usate.mapNotNull { v ->
            if (v.scadenzaFissa != null) fissa(v.scadenzaFissa, v.ogniMesi, ultima) else periodica(v, lavoro, partenza, voci)
        }.minOrNull()

        if (km == null && data == null) {
            val motivo = when {
                usate.any { it.scadenzaFissa != null } -> Motivo.SERVE_NUOVA_DATA
                partenza == null -> Motivo.NON_LO_SO
                else -> Motivo.MANCA_LA_PARTENZA
            }
            return Scadenza(voce, voci, Stato.DA_VERIFICARE, motivo, partenza)
        }
        if (data == null && stima == null) {
            return Scadenza(voce, voci, Stato.DA_VERIFICARE, Motivo.MANCANO_I_KM, partenza, km)
        }

        val kmMancanti = if (km != null && stima != null) km - stima.ultima.km else null
        val kmStimatiMancanti = if (km != null && stima != null) km - stima.kmAl(oggi) else null
        val giorniMancanti = data?.let { ChronoUnit.DAYS.between(oggi, it) }
        val dataStimata = km?.let { stima?.dataPer(it) }

        // Scaduto solo con una lettura vera o una data passata, mai per una stima.
        val kmScaduti = kmMancanti != null && kmMancanti < 0
        val dataScaduta = giorniMancanti != null && giorniMancanti < 0
        val kmVicini = kmStimatiMancanti != null && kmStimatiMancanti <= SOGLIA_KM
        val dataVicina = giorniMancanti != null && giorniMancanti <= SOGLIA_GIORNI
        return Scadenza(
            voce = voce,
            voci = voci,
            stato = when {
                kmScaduti || dataScaduta -> Stato.SCADUTO
                kmVicini || dataVicina -> Stato.IN_SCADENZA
                else -> Stato.IN_ORDINE
            },
            partenza = partenza,
            km = km,
            data = data,
            dataStimata = dataStimata,
            vinconoIKm = when {
                km == null -> false
                data == null -> true
                kmScaduti != dataScaduta -> kmScaduti
                kmVicini != dataVicina -> kmVicini
                else -> dataStimata != null && dataStimata < data
            },
            kmMancanti = kmMancanti,
            giorniMancanti = giorniMancanti,
            aggiornaKm = !kmScaduti && kmStimatiMancanti != null && kmStimatiMancanti < 0,
        )
    }

    /** Data di partenza + mesi. */
    private fun periodica(voce: Voce, lavoro: Lavoro?, partenza: Partenza?, voci: List<Voce>): LocalDate? {
        if (partenza != null) return aggiungiMesi(voce, lavoro, partenza)
        if (lavoro?.legge != true) return null
        // Obblighi di legge con "non lo so": finché la prima scadenza non è passata, vale quella
        // qualunque cosa sia successa (auto con meno di 4 anni, serbatoio con meno di 10).
        val inizio = inizio(voci, lavoro) ?: return null
        return aggiungiMesi(voce, lavoro, inizio)?.takeIf { it >= oggi }
    }

    private fun aggiungiMesi(voce: Voce, lavoro: Lavoro?, partenza: Partenza): LocalDate? {
        val primaVolta = lavoro?.primaVoltaMesi.takeIf { !partenza.daIntervento && voce.origine != OrigineIntervallo.UTENTE }
        val mesi = voce.ogniMesi ?: return null
        val data = partenza.data?.plusMonths((primaVolta ?: mesi).toLong()) ?: return null
        return if (lavoro?.aFineMese == true) data.with(TemporalAdjusters.lastDayOfMonth()) else data
    }

    /**
     * Data fissa, che con [ogniMesi] si ripete sempre nello stesso giorno. Dopo un lavoro fatto vale la
     * prima data lontana almeno mezzo periodo: farlo un po' prima o un po' dopo non sposta la successiva.
     */
    private fun fissa(prima: LocalDate, ogniMesi: Int?, ultima: LocalDate?): LocalDate? {
        if (ultima == null) return prima
        // Senza ripetizione: fatto negli ultimi 6 mesi prima della data (o dopo) vuol dire rispettata.
        if (ogniMesi == null) return prima.takeIf { ultima < it.minusMonths(6) }
        val minima = ultima.plusMonths(ogniMesi / 2L)
        if (prima >= minima) return prima
        val periodi = ChronoUnit.MONTHS.between(prima, minima) / ogniMesi
        return generateSequence(periodi) { it + 1 }.map { prima.plusMonths(it * ogniMesi) }.first { it >= minima }
    }

    /** Ultimo intervento; se "mai fatto", l'inizio del componente; se "non lo so", niente. */
    private fun partenza(voci: List<Voce>, lavoro: Lavoro?): Partenza? {
        val inizio = inizio(voci, lavoro)
        val (validi, vecchi) = garage.interventiDi(voci.first()).partition { inizio == null || !precede(it, inizio) }
        return ultimo(validi)
            // Lavori fatti sull'impianto precedente: su quello nuovo si riparte dal montaggio.
            ?: inizio?.takeIf { vecchi.isNotEmpty() || voci.any { it.statoIniziale == StatoIniziale.MAI_FATTO } }
    }

    private fun inizio(voci: List<Voce>, lavoro: Lavoro?): Partenza? {
        val suoi = voci.mapNotNull { componenti[it.componenteId] }
        val componente = if (lavoro?.nataConLAuto == true || suoi.any { it.tipo == TipoComponente.AUTO }) {
            principale
        } else {
            suoi.maxWithOrNull(compareBy<Componente, LocalDate?>(nullsFirst()) { it.dataInizio }.thenBy(nullsFirst()) { it.kmInizio })
        }
        return componente?.let { Partenza(it.dataInizio, it.kmInizio, daIntervento = false) }
    }

    private fun precede(intervento: Intervento, inizio: Partenza): Boolean = when {
        intervento.data != null && inizio.data != null -> intervento.data < inizio.data
        intervento.km != null && inizio.km != null -> intervento.km < inizio.km
        else -> false
    }

    /** L'ultimo intervento, anche quando di alcuni si sa solo la data o solo i km. */
    private fun ultimo(interventi: List<Intervento>): Partenza? {
        val perData = interventi.filter { it.data != null }.maxWithOrNull(compareBy({ it.data }, { it.km ?: -1 }))
        val perKm = interventi.filter { it.km != null }.maxByOrNull { it.km!! }
        return when {
            perData == null && perKm == null ->
                if (interventi.isEmpty()) null else Partenza(null, null, daIntervento = true)
            perData == null -> Partenza(null, perKm!!.km, daIntervento = true)
            // Con le date si sa qual è l'ultimo, anche se gli mancano i km: quelli di prima non valgono.
            perKm == null || perKm.data != null -> Partenza(perData.data, perData.km, daIntervento = true)
            // perKm non ha la data: è successivo se ha più km.
            perData.km != null && perData.km >= perKm.km!! -> Partenza(perData.data, perData.km, daIntervento = true)
            perData.km != null -> Partenza(null, perKm.km, daIntervento = true)
            // L'altro non ha i km: perKm è successivo solo se lo dimostra una lettura. Nel dubbio vale quello
            // con la data, senza km: quelli di un altro intervento non lo completano mai.
            garage.lettureDi(autoId).any { it.data >= perData.data!! && it.km < perKm.km!! } -> Partenza(null, perKm.km, daIntervento = true)
            else -> Partenza(perData.data, null, daIntervento = true)
        }
    }

    private val Voce.haIntervallo: Boolean get() = ogniKm != null || ogniMesi != null || scadenzaFissa != null
}
