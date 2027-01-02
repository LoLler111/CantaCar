package dev.cantacar.data

import android.util.AtomicFile
import android.util.Log
import org.json.JSONException
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/** Un file che si sostituisce per intero o per niente. Interfaccia solo per i test in JVM. */
interface FileAtomico {
    /** @throws FileNotFoundException se il file non c'è ancora. */
    @Throws(IOException::class)
    fun leggi(): ByteArray

    @Throws(IOException::class)
    fun scrivi(dati: ByteArray)
}

class FileAtomicoAndroid(file: File) : FileAtomico {
    private val atomic = AtomicFile(file)

    override fun leggi(): ByteArray = atomic.readFully()

    override fun scrivi(dati: ByteArray) {
        val out = atomic.startWrite()
        try {
            out.write(dati)
            atomic.finishWrite(out)
        } catch (e: IOException) {
            atomic.failWrite(out)
            throw e
        }
    }
}

/**
 * I dati su un solo file JSON. Non è thread-safe: le chiamate le serializza [GarageRepository].
 *
 * Se il file non si legge del tutto l'originale si mette da parte prima che venga riscritto. Un errore
 * di lettura del disco invece non si nasconde: far partire l'app vuota porterebbe a sovrascrivere i dati.
 */
class GarageFile(private val file: File, private val atomico: FileAtomico = FileAtomicoAndroid(file)) {

    @Throws(IOException::class)
    fun leggi(): Garage {
        val testo = try {
            atomico.leggi().decodeToString()
        } catch (e: FileNotFoundException) {
            return Garage()
        }
        return try {
            val letto = GarageJson.decode(testo)
            if (letto.perdite > 0 || letto.version > GarageJson.VERSION) copiaDaParte()
            letto.garage
        } catch (e: JSONException) {
            spostaDaParte()
            Garage()
        }
    }

    @Throws(IOException::class)
    fun scrivi(garage: Garage) = atomico.scrivi(GarageJson.encode(garage).toByteArray())

    private fun copiaDaParte() {
        // Lo stesso file riletto a ogni avvio dà lo stesso nome: una copia sola.
        val copia = File(file.parentFile, "${file.name}.parziale-${file.lastModified()}")
        if (copia.exists()) return
        try {
            file.copyTo(copia)
            Log.w(TAG, "${file.name} letto solo in parte, copia in ${copia.name}")
        } catch (e: IOException) {
            copia.delete()
            Log.e(TAG, "Copia di ${file.name} non riuscita", e)
        }
    }

    /** Rinominare non richiede spazio libero, a differenza di una copia. */
    private fun spostaDaParte() {
        val copia = File(file.parentFile, "${file.name}.illeggibile-${file.lastModified()}")
        if (!file.renameTo(copia)) throw IOException("${file.name} illeggibile e impossibile da mettere da parte")
        Log.w(TAG, "${file.name} illeggibile, spostato in ${copia.name}")
    }

    private companion object {
        const val TAG = "GarageFile"
    }
}
