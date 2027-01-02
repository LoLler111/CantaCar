package dev.cantacar.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/** Unica fonte dei dati in memoria: legge il file all'avvio, in background, e mette in fila le scritture. */
class GarageRepository(private val file: GarageFile, scope: CoroutineScope) {

    private val mutex = Mutex()
    private val _garage = MutableStateFlow<Garage?>(null)

    /** `null` finché il file non è stato letto. */
    val garage: StateFlow<Garage?> = _garage.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) { mutex.withLock { attuale() } }
    }

    /**
     * Applica [cambia] ai dati attuali e torna quando sono salvati. Prima si scrive, poi si mostra: se
     * il salvataggio fallisce i dati in memoria restano quelli del file.
     */
    @Throws(IOException::class)
    suspend fun modifica(cambia: (Garage) -> Garage): Garage = withContext(Dispatchers.IO) {
        mutex.withLock {
            val prima = attuale()
            val dopo = cambia(prima)
            if (dopo != prima) {
                file.scrivi(dopo)
                _garage.value = dopo
            }
            dopo
        }
    }

    private fun attuale(): Garage = _garage.value ?: file.leggi().also { _garage.value = it }
}
