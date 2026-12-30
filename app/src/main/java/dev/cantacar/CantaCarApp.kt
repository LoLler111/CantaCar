package dev.cantacar

import android.app.Application
import android.content.Context
import dev.cantacar.data.GarageFile
import dev.cantacar.data.GarageRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import java.io.File

/** Contenitore delle dipendenze (DI manuale, niente framework). */
class CantaCarApp : Application() {

    val appScope = CoroutineScope(SupervisorJob())

    val garage: GarageRepository by lazy {
        GarageRepository(GarageFile(File(filesDir, "garage.json")), appScope)
    }

    override fun onCreate() {
        super.onCreate()
        // Avvia subito la lettura in background, così i dati sono pronti al primo frame utile.
        garage
    }
}

val Context.app: CantaCarApp get() = applicationContext as CantaCarApp
