package dev.cantacar.data

import java.time.LocalDate

/** Le modifiche che non passano da un modulo. Kotlin puro: ogni funzione restituisce i dati nuovi. */

const val GIORNI_CESTINO = 30
private const val GIORNO_MS = 24L * 60 * 60 * 1000

val Garage.attive: List<Auto> get() = auto.filter { !it.archiviata && it.eliminataIl == null }
val Garage.archiviate: List<Auto> get() = auto.filter { it.archiviata && it.eliminataIl == null }
val Garage.cestino: List<Auto> get() = auto.filter { it.eliminataIl != null }

/**
 * Salva i km letti oggi. Una lettura a mano dello stesso giorno viene corretta invece di restare come
 * doppione: se si sbaglia a scrivere basta riscrivere.
 */
fun Garage.conKm(autoId: String, km: Int, oggi: LocalDate, adesso: Long, origine: OrigineLettura = OrigineLettura.MANO): Garage =
    con((diOggi(autoId, oggi) ?: Lettura(Garage.nuovoId(), autoId, oggi, km)).copy(km = km, origine = origine, updatedAt = adesso))

/** La lettura che contraddice [km] letti oggi, da mostrare per chiedere conferma. */
fun Garage.contrastoOggi(autoId: String, km: Int, oggi: LocalDate): Lettura? =
    copy(letture = letture - listOfNotNull(diOggi(autoId, oggi)).toSet()).letturaInContrasto(autoId, oggi, km)

private fun Garage.diOggi(autoId: String, oggi: LocalDate) =
    letture.firstOrNull { it.autoId == autoId && it.data == oggi && it.origine != OrigineLettura.INTERVENTO }

fun Garage.senzaLettura(id: String, adesso: Long): Garage =
    copy(letture = letture.filter { it.id != id }, eliminati = eliminati + (id to adesso))

fun Garage.senzaIntervento(id: String, adesso: Long): Garage =
    copy(interventi = interventi.filter { it.id != id }, eliminati = eliminati + (id to adesso))

/** "Annulla" dopo aver eliminato [intervento]. */
fun Garage.ripristina(intervento: Intervento, adesso: Long): Garage =
    con(intervento.copy(updatedAt = adesso)).copy(eliminati = eliminati - intervento.id)

fun Garage.senzaVoce(id: String, adesso: Long): Garage =
    copy(voci = voci.filter { it.id != id }, eliminati = eliminati + (id to adesso))

fun Garage.archivia(autoId: String, archiviata: Boolean, adesso: Long): Garage =
    cambiaAuto(autoId) { it.copy(archiviata = archiviata, updatedAt = adesso) }

fun Garage.cestina(autoId: String, adesso: Long): Garage =
    cambiaAuto(autoId) { it.copy(eliminataIl = adesso, updatedAt = adesso) }

/** Dal cestino torna dov'era: nel garage o in archivio. */
fun Garage.togliDalCestino(autoId: String, adesso: Long): Garage =
    cambiaAuto(autoId) { it.copy(eliminataIl = null, updatedAt = adesso) }

private fun Garage.cambiaAuto(autoId: String, cambia: (Auto) -> Auto) =
    auto.firstOrNull { it.id == autoId }?.let { conAuto(cambia(it)) } ?: this

/** Elimina l'auto e tutto ciò che le appartiene. Basta ricordare l'auto: il resto vive solo con lei. */
fun Garage.eliminaPerSempre(autoId: String, adesso: Long): Garage = copy(
    auto = auto.filter { it.id != autoId },
    letture = letture.filter { it.autoId != autoId },
    componenti = componenti.filter { it.autoId != autoId },
    voci = voci.filter { it.autoId != autoId },
    interventi = interventi.filter { it.autoId != autoId },
    eliminati = eliminati + (autoId to adesso),
)

/** Svuota il cestino dalle auto eliminate da più di [GIORNI_CESTINO] giorni. */
fun Garage.senzaCestinoScaduto(adesso: Long): Garage =
    cestino.filter { giorniNelCestino(it, adesso) <= 0 }.fold(this) { g, a -> g.eliminaPerSempre(a.id, adesso) }

/** Giorni che restano prima dell'eliminazione definitiva. Un orologio spostato indietro non la anticipa. */
fun giorniNelCestino(auto: Auto, adesso: Long): Int {
    val passati = (adesso - (auto.eliminataIl ?: adesso)).coerceAtLeast(0) / GIORNO_MS
    return (GIORNI_CESTINO - passati).coerceAtLeast(0).toInt()
}

/** Una riga dello storico: un [intervento] oppure il montaggio di un [impianto]. */
data class RigaStorico(val data: LocalDate?, val km: Int?, val intervento: Intervento? = null, val impianto: Componente? = null)

/** [anno] è `null` per gli interventi di cui non si sa la data, sempre in fondo. */
data class AnnoStorico(val anno: Int?, val costoCentesimi: Long, val righe: List<RigaStorico>)

/** Lo storico dell'auto, dal più recente. */
fun Garage.storico(autoId: String): List<AnnoStorico> {
    val fatti = interventi.filter { it.autoId == autoId }.map { RigaStorico(it.data, it.km, intervento = it) }
    val montaggi = componenti
        .filter { it.autoId == autoId && it.tipo != TipoComponente.AUTO && it.kmInizio != 0 && (it.dataInizio ?: it.kmInizio) != null }
        .map { RigaStorico(it.dataInizio, it.kmInizio, impianto = it) }
    return (fatti + montaggi)
        .sortedWith(compareByDescending<RigaStorico, LocalDate?>(nullsFirst()) { it.data }.thenByDescending { it.km ?: -1 })
        .groupBy { it.data?.year }
        .map { (anno, righe) -> AnnoStorico(anno, righe.sumOf { it.intervento?.costoCentesimi ?: 0 }, righe) }
        .sortedWith(compareByDescending(nullsFirst()) { it.anno })
}
