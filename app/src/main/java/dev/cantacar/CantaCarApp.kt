package dev.cantacar

import android.app.Application
import android.content.Context
import dev.cantacar.avvisi.Avvisi
import dev.cantacar.data.Copie
import dev.cantacar.data.GarageFile
import dev.cantacar.data.GarageRepository
import dev.cantacar.data.Sync
import dev.cantacar.data.senzaCestinoScaduto
import dev.cantacar.ocr.DatiFattura
import dev.cantacar.ocr.DatiLibretto
import dev.cantacar.ocr.Foto
import dev.cantacar.ocr.Lettore
import dev.cantacar.update.AppUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/** Contenitore delle dipendenze (DI manuale, niente framework). */
class CantaCarApp : Application() {

    val appScope = CoroutineScope(SupervisorJob())

    val garage: GarageRepository by lazy {
        GarageRepository(GarageFile(File(filesDir, "garage.json")), appScope)
    }

    val copie: Copie by lazy { Copie(this, garage) }

    val sync: Sync by lazy { Sync(this, garage, copie, appScope) }

    val avvisi: Avvisi by lazy { Avvisi(this, garage, { sync }, appScope) }

    val updater: AppUpdater by lazy { AppUpdater(appScope, cacheDir) }

    val libretto: Lettore<DatiLibretto> by lazy { Lettore(this, appScope) }

    val fattura: Lettore<DatiFattura> by lazy { Lettore(this, appScope) }

    /** La foto appena scattata, da `ScattoActivity` al modulo: solo in memoria. */
    var scatto: Foto.Scatto? = null

    /** La schermata è visibile: tornare sull'app conta come un nuovo avvio per l'invito alla copia. */
    var aperta = false

    /** Aperto il selettore di file o la fotocamera: tornare da lì non è un nuovo avvio. */
    var scegliendoFile = false

    override fun onCreate() {
        super.onCreate()
        // Avvia subito la lettura in background, così i dati sono pronti al primo frame utile.
        garage
        appScope.launch {
            try {
                garage.modifica { it.senzaCestinoScaduto(System.currentTimeMillis()) }
            } catch (_: IOException) {
                // Non è urgente: si riprova al prossimo avvio.
            }
        }
    }
}

val Context.app: CantaCarApp get() = applicationContext as CantaCarApp
