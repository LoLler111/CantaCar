package dev.cantacar

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.cantacar.data.GarageDiProva
import dev.cantacar.ui.CantaCarTheme
import dev.cantacar.ui.GarageScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // Finita la schermata di avvio blu (Theme.CantaCar.Launch), torna lo sfondo normale.
        setTheme(R.style.Theme_CantaCar)
        // Intestazione sempre blu: icone di sistema chiare in alto.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        val app = app
        setContent {
            CantaCarTheme {
                val garage by app.garage.garage.collectAsState()
                GarageScreen(
                    garage = garage,
                    onAggiungiProva = if (BuildConfig.DEBUG) {
                        { app.appScope.launch { app.garage.modifica { GarageDiProva.aggiungi(it, System.currentTimeMillis()) } } }
                    } else {
                        null
                    },
                )
            }
        }
    }
}
