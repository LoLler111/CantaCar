package dev.cantacar.data

import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Il file di copia e di sincronizzazione: uno zip con `cantacar.json`, lo stesso formato dei dati
 * dell'app più `salvataIl`. Le foto di libretti e fatture non ci sono: si buttano dopo la lettura.
 */
object Copia {

    private const val VOCE = "cantacar.json"
    private const val MAX_BYTE = 20 * 1024 * 1024
    private const val MAX_VOCI = 5_000

    class Contenuto(
        val garage: Garage,
        /** Epoch millis, `null` se non c'è. */
        val salvataIl: Long?,
        /** Parti che non si sono potute leggere. */
        val perdite: Int,
        /** Scritta da una versione dell'app più recente: qualcosa potrebbe non essere capito. */
        val piuNuova: Boolean,
    ) {
        val vuota: Boolean get() = garage.senzaCestino().auto.isEmpty()
    }

    fun scrivi(garage: Garage, adesso: Long): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(VOCE))
            zip.write(GarageJson.encode(garage, adesso).toByteArray())
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    /** `null` se non è un file di CantaCar o è rovinato. Non lancia eccezioni: lo sceglie l'utente. */
    fun leggi(dati: ByteArray): Contenuto? = try {
        json(dati.inputStream())?.let { testo ->
            val root = JSONObject(testo)
            if (root.optJSONArray("auto") == null) return null
            val letto = GarageJson.decode(testo)
            Contenuto(letto.garage, root.optLong("salvataIl").takeIf { it > 0 }, letto.perdite, letto.version > GarageJson.VERSION)
        }
    } catch (e: IOException) {
        null
    } catch (e: JSONException) {
        null
    } catch (e: IllegalArgumentException) {
        // Nomi non validi nello zip.
        null
    }

    private fun json(input: InputStream): String? = ZipInputStream(input).use { zip ->
        repeat(MAX_VOCI) {
            val voce = zip.nextEntry ?: return null
            if (voce.name == VOCE) return zip.leggiFinoA(MAX_BYTE)?.decodeToString()
        }
        null
    }
}

/** Legge tutto, `null` se supera [massimo] byte: contro file enormi o costruiti apposta. */
internal fun InputStream.leggiFinoA(massimo: Int): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val n = read(buffer)
        if (n < 0) return out.toByteArray()
        out.write(buffer, 0, n)
        if (out.size() > massimo) return null
    }
}

enum class Ripristino {
    /** Tornano le auto che mancano; quelle che ci sono si completano, vince la modifica più recente. */
    AGGIUNGI,

    /** Restano solo i dati della copia. */
    SOSTITUISCI,
}

/** I dati dopo aver ripristinato [copia]. Ciò che torna conta come modificato [adesso]. */
fun Garage.conCopia(copia: Garage, modo: Ripristino, adesso: Long): Garage {
    // Anche con l'orologio spostato indietro ciò che si ripristina è l'ultima modifica.
    val istante = maxOf(adesso, ultimaModifica + 1, copia.ultimaModifica + 1)
    // Un componente eliminato va ricordato solo se serve ai lavori spenti della copia.
    fun Garage.soloImpiantiTolti(vivi: Set<String>) = copy(eliminati = eliminati.filterKeys { id -> id !in vivi && voci.any { it.componenteId == id } })

    if (modo == Ripristino.SOSTITUISCI) {
        val nuovo = copia.senzaCestino().modificato(istante)
        val tenuti = nuovo.auto.map { it.id }.toSet() + nuovo.parti().map { it.second.id }
        val idAuto = nuovo.auto.mapTo(HashSet()) { it.id }
        val tolti = auto.map { it.id } + parti().filter { (autoId, _) -> autoId in idAuto }.map { it.second.id }
        val daRicordare = eliminati + nuovo.soloImpiantiTolti(tenuti).eliminati + tolti.associateWith { istante }
        return nuovo.copy(eliminati = daRicordare - tenuti)
    }
    val presenti = auto.filter { it.eliminataIl == null }.mapTo(HashSet()) { it.id }
    val vivi = parti().mapTo(HashSet()) { it.second.id }
    val (qui, tornano) = copia.senzaCestino().auto.map { it.id }.partition { it in presenti }
    return listOf(copia.solo(qui.toSet()), copia.solo(tornano.toSet()).modificato(istante))
        .fold(this) { g, parte -> Unione.unisci(g, parte.soloImpiantiTolti(vivi)) }
}

/** Ciò che finisce in una copia: tutto tranne le auto nel cestino. */
fun Garage.senzaCestino(): Garage = solo(auto.filter { it.eliminataIl == null }.mapTo(HashSet()) { it.id })

/** Vero se una copia fatta ora avrebbe lo stesso contenuto di [copia]: conta cosa c'è, non quando è cambiato. */
fun Garage.giaIn(copia: Garage): Boolean = contenuto() == copia.contenuto()

private fun Garage.contenuto() = senzaCestino().modificato(0).let {
    listOf(it.auto.toSet(), it.letture.toSet(), it.componenti.toSet(), it.voci.toSet(), it.interventi.toSet())
}

private fun Garage.solo(id: Set<String>) = copy(
    auto = auto.filter { it.id in id },
    letture = letture.filter { it.autoId in id },
    componenti = componenti.filter { it.autoId in id },
    voci = voci.filter { it.autoId in id },
    interventi = interventi.filter { it.autoId in id },
)

private fun Garage.modificato(il: Long) = copy(
    auto = auto.map { it.copy(updatedAt = il) },
    letture = letture.map { it.copy(updatedAt = il) },
    componenti = componenti.map { it.copy(updatedAt = il) },
    voci = voci.map { it.copy(updatedAt = il) },
    interventi = interventi.map { it.copy(updatedAt = il) },
)

private val Garage.istanti: List<Long> get() = auto.map { it.updatedAt } + parti().map { it.second.updatedAt } + eliminati.values

/** Quando è cambiato qualcosa l'ultima volta; 0 se non c'è niente. */
val Garage.ultimaModifica: Long get() = istanti.maxOrNull() ?: 0L

/**
 * Quante volte si è salvato qualcosa dopo [istante]. Un'azione tocca più elementi con la stessa ora
 * (un'auto nuova porta venti lavori), quindi si contano le ore diverse.
 */
fun Garage.modificheDopo(istante: Long): Int = istanti.filter { it > istante }.distinct().size
