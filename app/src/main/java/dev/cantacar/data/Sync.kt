package dev.cantacar.data

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Sincronizzazione tramite un file scelto una volta dall'utente (per esempio su Drive), senza account
 * né server: ogni telefono ha tutti i dati, il file serve solo a scambiarli. All'apertura dell'app e poco
 * dopo ogni modifica, sempre in background. Regole in [Unione], un singolo giro in [Scambio].
 */
class Sync(
    private val context: Context,
    private val repository: GarageRepository,
    private val copie: Copie,
    private val scope: CoroutineScope,
) {
    data class Stato(
        val attiva: Boolean,
        val file: String? = null,
        /** Epoch millis, 0 se non è mai riuscita. */
        val ultima: Long = 0L,
        val inCorso: Boolean = false,
        val problema: Problema? = null,
    )

    enum class Attivazione { OK, PIU_TARDI, NON_VALIDO, APP_VECCHIA, SENZA_PERMESSO }

    private val prefs: SharedPreferences = context.getSharedPreferences("sync", Context.MODE_PRIVATE)
    private val _stato = MutableStateFlow(
        Stato(prefs.contains(URI), prefs.getString(NOME, null), prefs.getLong(ULTIMA, 0L)),
    )
    val stato: StateFlow<Stato> = _stato.asStateFlow()

    private val scambio = Scambio(repository)
    private val mutex = Mutex()
    private var attesa: Job? = null

    @Volatile
    private var ultimoTentativo = 0L

    init {
        scope.launch {
            repository.garage.filterNotNull().collect { if (_stato.value.attiva && it.ordinato() != scambio.allineato) traPoco(DOPO_MODIFICA) }
        }
    }

    /** Rilegge il file, non più di una volta ogni 30 secondi. */
    fun allApertura() {
        if (_stato.value.attiva && System.currentTimeMillis() - ultimoTentativo !in 0..OGNI_APERTURA) traPoco(DOPO_APERTURA)
    }

    /** Attiva con [uri]: un file nuovo (vuoto) o quello già usato da un altro telefono. */
    suspend fun attiva(uri: Uri): Attivazione = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.takePersistableUriPermission(uri, PERMESSI)
        } catch (_: SecurityException) {
            return@withContext Attivazione.SENZA_PERMESSO
        }
        mutex.withLock {
            scambio.allineato = null
            prefs.edit {
                clear()
                putString(URI, uri.toString())
                putString(NOME, nome(uri))
            }
            _stato.value = Stato(attiva = true, file = prefs.getString(NOME, null))
        }
        when (ora()) {
            null -> Attivazione.OK
            Problema.NON_RAGGIUNGIBILE -> Attivazione.PIU_TARDI
            Problema.NON_VALIDO -> Attivazione.NON_VALIDO.also { disattiva() }
            Problema.APP_VECCHIA -> Attivazione.APP_VECCHIA.also { disattiva() }
        }
    }

    /** I dati restano sul telefono, il file resta dov'è. */
    suspend fun disattiva() = withContext(Dispatchers.IO) {
        attesa?.cancel()
        mutex.withLock {
            prefs.getString(URI, null)?.let {
                try {
                    context.contentResolver.releasePersistableUriPermission(it.toUri(), PERMESSI)
                } catch (_: SecurityException) {
                    // Permesso già perso.
                }
            }
            prefs.edit { clear() }
            scambio.allineato = null
            _stato.value = Stato(attiva = false)
        }
    }

    /** Sincronizza subito; `null` se è andata bene. */
    suspend fun ora(): Problema? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val uri = prefs.getString(URI, null)?.toUri() ?: return@withLock null
            ultimoTentativo = System.currentTimeMillis()
            _stato.update { it.copy(inCorso = true) }
            var problema: Problema? = Problema.NON_RAGGIUNGIBILE
            try {
                problema = scambio.esegui(FileAndroid(uri))
                if (problema == null) {
                    prefs.edit { putLong(ULTIMA, System.currentTimeMillis()) }
                    scambio.allineato?.let(copie::segnaSalvato)
                }
            } finally {
                _stato.update { it.copy(inCorso = false, problema = problema, ultima = prefs.getLong(ULTIMA, 0L)) }
            }
            problema
        }
    }

    private fun traPoco(millis: Long) {
        attesa?.cancel()
        attesa = scope.launch {
            delay(millis)
            // In un job suo: una modifica nuova annulla l'attesa, non uno scambio già partito.
            scope.launch { ora() }
        }
    }

    private fun nome(uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (_: RuntimeException) {
        null
    }

    private inner class FileAndroid(private val uri: Uri) : FileCondiviso {
        override fun leggi() = context.leggi(uri)
        override fun scrivi(dati: ByteArray) = context.scrivi(uri, dati)
        override var scritturaInterrotta: Boolean
            get() = prefs.getBoolean(INTERROTTA, false)
            // Subito su disco: deve valere anche se l'app si chiude a metà scrittura.
            set(valore) = prefs.edit(commit = true) { putBoolean(INTERROTTA, valore) }
    }

    private companion object {
        const val URI = "uri"
        const val NOME = "nome"
        const val ULTIMA = "ultima"
        const val INTERROTTA = "interrotta"
        const val PERMESSI = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        const val DOPO_MODIFICA = 2_000L
        const val DOPO_APERTURA = 1_500L
        const val OGNI_APERTURA = 30_000L
    }
}
