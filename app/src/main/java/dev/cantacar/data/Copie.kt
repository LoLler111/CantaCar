package dev.cantacar.data

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException

/**
 * Copia e ripristino su un file scelto dall'utente con il selettore di Android (Drive, memoria del
 * telefono…): nessun permesso, nessuna rete. Formato in [Copia].
 */
class Copie(private val context: Context, private val repository: GarageRepository) {

    private val prefs = context.getSharedPreferences("copie", Context.MODE_PRIVATE)

    private val _salvatoFino = MutableStateFlow(prefs.getLong(SALVATO_FINO, 0L))

    /** L'ultima modifica finita in una copia o nel file di sincronizzazione; 0 se non si è mai salvato. */
    val salvatoFino: StateFlow<Long> = _salvatoFino.asStateFlow()

    private val _invito = MutableStateFlow(0L)

    /**
     * L'ultima modifica che c'era all'avvio: si invita a salvare solo se è rimasta fuori dalla copia, non a
     * ogni lavoro segnato. 0 se l'utente ha chiuso l'invito.
     */
    val invito: StateFlow<Long> = _invito.asStateFlow()

    /** La copia letta, in attesa che l'utente scelga come ripristinarla (resiste alla rotazione). */
    val daRipristinare = MutableStateFlow<Copia.Contenuto?>(null)

    suspend fun nuovoAvvio() {
        _invito.value = repository.garage.filterNotNull().first().ultimaModifica
    }

    fun chiudiInvito() {
        _invito.value = 0L
    }

    fun segnaSalvato(garage: Garage) {
        val fino = garage.ultimaModifica
        prefs.edit().putLong(SALVATO_FINO, fino).apply()
        _salvatoFino.value = fino
    }

    /** @return `false` se non è riuscita. */
    suspend fun salva(uri: Uri): Boolean = suFile {
        val garage = repository.garage.filterNotNull().first()
        context.scrivi(uri, Copia.scrivi(garage.senzaCestino(), System.currentTimeMillis()))
        segnaSalvato(garage)
        true
    } ?: false

    /** Legge la copia e la mette in [daRipristinare]; `null` se non è un file di CantaCar. */
    suspend fun leggi(uri: Uri): Copia.Contenuto? = suFile {
        Copia.leggi(context.leggi(uri))?.also { if (!it.vuota) daRipristinare.value = it }
    }

    /** @return `false` se non è cambiato niente. */
    @Throws(IOException::class)
    suspend fun ripristina(copia: Copia.Contenuto, modo: Ripristino): Boolean {
        // La finestra si chiude subito: niente secondo tocco mentre il ripristino è in corso.
        daRipristinare.value = null
        var prima = Garage()
        val dopo = repository.modifica {
            prima = it
            it.conCopia(copia.garage, modo, System.currentTimeMillis())
        }
        // I dati sono solo quelli della copia: è già tutto salvato.
        if (modo == Ripristino.SOSTITUISCI || prima.auto.isEmpty()) segnaSalvato(dopo)
        return dopo != prima
    }

    private suspend fun <T> suFile(azione: suspend () -> T): T? = withContext(Dispatchers.IO) {
        try {
            azione()
        } catch (e: IOException) {
            null.also { Log.w("Copie", "File non raggiungibile", e) }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            // Permesso negato o un'app di archiviazione che si comporta male: mai un crash.
            null.also { Log.w("Copie", "File non utilizzabile", e) }
        }
    }

    private companion object {
        const val SALVATO_FINO = "salvatoFino"
    }
}

private const val MAX_FILE = 50 * 1024 * 1024

@Throws(IOException::class)
internal fun Context.leggi(uri: Uri): ByteArray {
    val input = contentResolver.openInputStream(uri) ?: throw IOException("File non apribile")
    return input.use { it.leggiFinoA(MAX_FILE) } ?: throw IOException("File troppo grande")
}

@Throws(IOException::class)
internal fun Context.scrivi(uri: Uri, dati: ByteArray) {
    // "wt" accorcia un file esistente; alcune app di archiviazione accettano solo "w".
    val out = try {
        contentResolver.openOutputStream(uri, "wt")
    } catch (e: FileNotFoundException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    } ?: contentResolver.openOutputStream(uri, "w") ?: throw IOException("File non scrivibile")
    out.use { it.write(dati) }
}
