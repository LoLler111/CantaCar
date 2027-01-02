package dev.cantacar.data

import android.util.Log
import java.io.IOException

/** Il file di sincronizzazione, dovunque sia. Interfaccia per poter provare lo scambio in JVM. */
interface FileCondiviso {
    @Throws(IOException::class)
    fun leggi(): ByteArray

    @Throws(IOException::class)
    fun scrivi(dati: ByteArray)

    /** Ricordato anche se l'app si chiude: questo telefono stava scrivendo il file e non ha finito. */
    var scritturaInterrotta: Boolean
}

enum class Problema {
    NON_RAGGIUNGIBILE,

    /** Non è un file di CantaCar: non si tocca. */
    NON_VALIDO,

    /** Scritto da un'app più recente: riscriverlo perderebbe qualcosa, bisogna aggiornare. */
    APP_VECCHIA,
}

/** Un giro di sincronizzazione: legge il file, unisce, salva sul telefono, riscrive il file se serve. */
class Scambio(private val repository: GarageRepository, private val adesso: () -> Long = System::currentTimeMillis) {

    /** I dati dell'ultimo scambio riuscito, in ordine fisso, per riconoscere le modifiche nuove. */
    @Volatile
    var allineato: Garage? = null

    /** @return `null` se è andato tutto bene. */
    suspend fun esegui(file: FileCondiviso): Problema? = try {
        val dati = file.leggi()
        val remoto = when {
            // Appena creato, o svuotato da una scrittura interrotta: ogni telefono ha comunque tutto.
            dati.isEmpty() -> null
            else -> Copia.leggi(dati) ?: if (file.scritturaInterrotta) null else return Problema.NON_VALIDO
        }
        if (remoto?.piuNuova == true) return Problema.APP_VECCHIA

        val unito = repository.modifica { mio ->
            // Prima del salvataggio: ciò che arriva dal file non deve far partire un altro scambio.
            (if (remoto == null) mio else Unione.unisci(mio, remoto.garage)).also { allineato = it.ordinato() }
        }
        // Si riscrive solo se cambia qualcosa: meno caricamenti su Drive.
        if (remoto == null || unito.ordinato() != remoto.garage.ordinato()) {
            file.scritturaInterrotta = true
            file.scrivi(Copia.scrivi(unito, adesso()))
        }
        file.scritturaInterrotta = false
        null
    } catch (e: IOException) {
        fallito(e)
    } catch (e: SecurityException) {
        fallito(e)
    } catch (e: IllegalStateException) {
        // Le app di archiviazione possono lanciare di tutto; l'annullamento di una coroutine invece passa.
        if (e is kotlin.coroutines.cancellation.CancellationException) throw e
        fallito(e)
    } catch (e: IllegalArgumentException) {
        fallito(e)
    } catch (e: UnsupportedOperationException) {
        fallito(e)
    }

    private fun fallito(e: Exception): Problema {
        Log.w("Sync", "File di sincronizzazione non raggiungibile", e)
        allineato = null
        return Problema.NON_RAGGIUNGIBILE
    }
}
