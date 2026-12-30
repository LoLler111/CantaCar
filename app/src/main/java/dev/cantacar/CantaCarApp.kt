package dev.cantacar

import android.app.Application
import android.content.Context
import dev.cantacar.data.GarageFile
import dev.cantacar.data.GarageRepository
import dev.cantacar.data.senzaCestinoScaduto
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

    val updater: AppUpdater by lazy { AppUpdater(appScope, cacheDir) }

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
