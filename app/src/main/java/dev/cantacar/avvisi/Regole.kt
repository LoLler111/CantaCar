package dev.cantacar.avvisi

import dev.cantacar.calcolo.Scadenza
import dev.cantacar.calcolo.Stato
import dev.cantacar.calcolo.chiave
import dev.cantacar.calcolo.scadenze
import dev.cantacar.data.Auto
import dev.cantacar.data.Garage
import dev.cantacar.data.attive
import org.json.JSONException
import org.json.JSONObject
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** Un avviso da mostrare oggi: i lavori di un'auto, tutti insieme, oppure il promemoria dei km se è vuoto. */
data class Avviso(val auto: Auto, val scadenze: List<Scadenza> = emptyList()) {
    val promemoriaKm: Boolean get() = scadenze.isEmpty()
}

/** Titolo, riga chiusa e testo aperto di un avviso. */
data class TestoAvviso(val titolo: String, val breve: String, val lungo: String)

/** Ogni quanto chiedere i km. I codici sono salvati: non cambiano mai. */
enum class Cadenza(val codice: String, private val giorni: Long = 0, private val mesi: Long = 0) {
    DUE_SETTIMANE("2s", giorni = 14), MESE("1m", mesi = 1), TRE_MESI("3m", mesi = 3);

    fun dopo(giorno: LocalDate): LocalDate = giorno.plusDays(giorni).plusMonths(mesi)

    companion object {
        fun leggi(codice: String?): Cadenza = entries.firstOrNull { it.codice == codice } ?: MESE
    }
}

/** Cosa si è già detto, per non ripeterlo. Ogni telefono ha la sua: non va nelle copie né nella sincronizzazione. */
data class Memoria(
    /** "autoId|lavoro" -> scadenza già avvisata e il suo stato. */
    val scadenze: Map<String, String> = emptyMap(),
    /** autoId -> giorno dell'ultimo avviso: al massimo uno al giorno per auto. */
    val ultimo: Map<String, LocalDate> = emptyMap(),
    /** autoId -> ultimo promemoria dei km. */
    val km: Map<String, LocalDate> = emptyMap(),
) {
    fun codifica(): String = JSONObject()
        .put(SCADENZE, JSONObject(scadenze))
        .put(ULTIMO, JSONObject(ultimo.mapValues { it.value.toString() }))
        .put(KM, JSONObject(km.mapValues { it.value.toString() }))
        .toString()

    companion object {
        private const val SCADENZE = "scadenze"
        private const val ULTIMO = "ultimo"
        private const val KM = "km"

        /** Se non si legge si riparte da zero: al peggio un avviso si ripete. */
        fun leggi(testo: String?): Memoria = try {
            val json = JSONObject(testo ?: "{}")
            Memoria(json.testi(SCADENZE), json.testi(ULTIMO).mapValues { LocalDate.parse(it.value) }, json.testi(KM).mapValues { LocalDate.parse(it.value) })
        } catch (_: JSONException) {
            Memoria()
        } catch (_: DateTimeException) {
            Memoria()
        }

        private fun JSONObject.testi(nome: String): Map<String, String> {
            val oggetto = optJSONObject(nome) ?: return emptyMap()
            return oggetto.keys().asSequence().associateWith { oggetto.getString(it) }
        }
    }
}

/**
 * Gli avvisi di [oggi] e la memoria aggiornata. Un lavoro avvisa quando entra in scadenza e quando scade,
 * una volta sola per ogni scadenza. I km si chiedono se l'ultima lettura è più vecchia della
 * [cadenza], e poi a ogni [cadenza]. Auto in archivio o nel cestino: niente.
 */
fun Garage.avvisi(
    memoria: Memoria,
    conScadenze: Boolean,
    conKm: Boolean,
    oggi: LocalDate,
    cadenza: Cadenza = Cadenza.MESE,
): Pair<List<Avviso>, Memoria> {
    val esistenti = auto.mapTo(HashSet()) { it.id }
    val viste = memoria.scadenze.filterKeys { it.substringBefore('|') in esistenti }.toMutableMap()
    val ultimo = memoria.ultimo.filterKeys { it in esistenti }.toMutableMap()
    val promemoria = memoria.km.filterKeys { it in esistenti }.toMutableMap()
    val avvisi = mutableListOf<Avviso>()

    for (auto in attive) {
        if (ultimo[auto.id] == oggi) continue
        val nuove = if (conScadenze) scadenze(auto.id, oggi).filter { it.daAvvisare(viste["${auto.id}|${it.voce.chiave}"]) } else emptyList()
        if (nuove.isNotEmpty()) {
            avvisi += Avviso(auto, nuove)
            nuove.forEach { viste["${auto.id}|${it.voce.chiave}"] = it.firma }
            // Questo avviso chiede già i km: niente promemoria il giorno dopo.
            if (nuove.any { it.aggiornaKm }) promemoria[auto.id] = oggi
        } else if (conKm && kmVecchi(auto.id, promemoria[auto.id], oggi, cadenza)) {
            avvisi += Avviso(auto)
            promemoria[auto.id] = oggi
        } else {
            continue
        }
        ultimo[auto.id] = oggi
    }
    return avvisi to Memoria(viste, ultimo, promemoria)
}

/** La scadenza e il suo stato. Dopo un "Fatto" data e km cambiano, quindi si torna ad avvisare. */
private val Scadenza.firma: String get() = "$quale|$stato"
private val Scadenza.quale: String get() = "${data ?: ""}|${km ?: ""}"

private fun Scadenza.daAvvisare(detto: String?): Boolean = when (stato) {
    Stato.IN_SCADENZA -> detto?.substringBeforeLast('|') != quale
    Stato.SCADUTO -> detto != firma
    Stato.IN_ORDINE, Stato.DA_VERIFICARE -> false
}

private fun Garage.kmVecchi(autoId: String, chiesti: LocalDate?, oggi: LocalDate, cadenza: Cadenza): Boolean {
    // Senza un lavoro a km il numero non serve a niente.
    if (voci.none { it.autoId == autoId && it.attiva && it.ogniKm != null }) return false
    val vecchio = { giorno: LocalDate? -> giorno == null || giorno > oggi || cadenza.dopo(giorno) <= oggi }
    return vecchio(ultimaLettura(autoId)?.data) && vecchio(chiesti)
}

/** Al mattino, quando si può ancora chiamare l'officina. */
val ORA_AVVISI: LocalTime = LocalTime.of(10, 0)

/** Quando fare il prossimo controllo. Se quello di oggi è saltato (telefono spento), subito. */
fun prossimoControllo(adesso: ZonedDateTime, ultimo: LocalDate?): ZonedDateTime {
    val oggi = adesso.toLocalDate()
    return when {
        ultimo == oggi -> oggi.plusDays(1).atTime(ORA_AVVISI).atZone(adesso.zone)
        adesso.toLocalTime() < ORA_AVVISI -> oggi.atTime(ORA_AVVISI).atZone(adesso.zone)
        else -> adesso.plusMinutes(1)
    }
}
