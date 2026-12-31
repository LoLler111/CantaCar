package dev.cantacar

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import dev.cantacar.ui.App
import dev.cantacar.ui.CantaCarTheme
import dev.cantacar.ui.RigaAggiornamento
import dev.cantacar.ui.Richiesta
import dev.cantacar.ui.Testata
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var richiesta by mutableStateOf<Richiesta?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Finita la schermata di avvio blu (Theme.CantaCar.Launch), torna lo sfondo normale.
        setTheme(R.style.Theme_CantaCar)
        // Intestazione sempre blu: icone di sistema chiare in alto.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        val app = app
        // Dopo una rotazione o dalle app recenti l'intent è quello vecchio: già servito.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) leggi(intent)
        setContent {
            CantaCarTheme {
                val garage by app.garage.garage.collectAsState()
                val versione by app.updater.available.collectAsState()
                when (val dati = garage) {
                    // Il file si sta ancora leggendo: stessa testata, senza contenuto.
                    null -> Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        Testata(stringResource(R.string.app_name))
                    }
                    else -> App(dati, app.garage, richiesta, { richiesta = null }) { RigaAggiornamento(versione) { apri(it.apkUrl) } }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        leggi(intent)
    }

    private fun leggi(intent: Intent) {
        richiesta = Richiesta(intent.getStringExtra(AUTO) ?: return, intent.getBooleanExtra(KM, false))
    }

    override fun onStart() {
        super.onStart()
        app.updater.checkOnStart()
        app.sync.allApertura()
        // Android la toglie se si forza l'arresto dell'app: riaprirla la rimette.
        app.avvisi.programma()
        app.scegliendoFile = false
        if (!app.aperta) {
            app.aperta = true
            app.appScope.launch { app.copie.nuovoAvvio() }
        }
    }

    override fun onStop() {
        super.onStop()
        // Ruotare lo schermo o scegliere un file non è un nuovo avvio.
        if (!isChangingConfigurations && !app.scegliendoFile) app.aperta = false
    }

    /** Scarica e installa il browser, con le conferme di Android: l'app non installa niente. */
    private fun apri(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.aggiornamento_nessun_browser, Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        /** Extra degli avvisi: l'auto da aprire e se chiedere i km. */
        const val AUTO = "auto"
        const val KM = "km"
    }
}
