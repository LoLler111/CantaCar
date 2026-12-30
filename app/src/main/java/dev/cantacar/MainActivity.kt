package dev.cantacar

import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.cantacar.data.Garage
import dev.cantacar.data.GarageRepository
import dev.cantacar.modulo.ModuloAuto
import dev.cantacar.ui.AutoScreen
import dev.cantacar.ui.BenvenutoScreen
import dev.cantacar.ui.CantaCarTheme
import dev.cantacar.ui.GarageScreen
import dev.cantacar.ui.Testata
import dev.cantacar.ui.VerificaScreen
import dev.cantacar.ui.modulo.ModuloScreen
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalDate

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // Finita la schermata di avvio blu (Theme.CantaCar.Launch), torna lo sfondo normale.
        setTheme(R.style.Theme_CantaCar)
        // Intestazione sempre blu: icone di sistema chiare in alto.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        val repository = app.garage
        setContent {
            CantaCarTheme {
                val garage by repository.garage.collectAsState()
                when (val dati = garage) {
                    // Il file si sta ancora leggendo: stessa testata, senza contenuto.
                    null -> Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        Testata(stringResource(R.string.app_name))
                    }
                    else -> App(dati, repository)
                }
            }
        }
    }
}

/** Dove si trova l'utente. Le schermate sono poche e l'indietro è sempre lo stesso: basta un valore. */
private enum class Pagina { CASA, AUTO, VERIFICA, NUOVA, MODIFICA }

@Composable
private fun App(garage: Garage, repository: GarageRepository) {
    var pagina by rememberSaveable { mutableStateOf(Pagina.CASA) }
    var autoId by rememberSaveable { mutableStateOf<String?>(null) }
    var salvataggio by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val erroreSalvataggio = stringResource(R.string.errore_salvataggio)
    val oggi = oggi()

    val attive = garage.auto.filter { !it.archiviata && it.eliminataIl == null }
    // Con una sola auto la casa è la sua scheda.
    val sola = attive.singleOrNull()
    val auto = attive.firstOrNull { it.id == autoId } ?: sola

    fun vai(a: Pagina, id: String? = autoId) {
        autoId = id
        pagina = a
    }

    fun salva(modulo: ModuloAuto, id: String) {
        if (salvataggio) return
        salvataggio = true
        scope.launch {
            try {
                repository.modifica { modulo.applica(it, id, oggi, System.currentTimeMillis()) }
                vai(Pagina.AUTO, id)
            } catch (e: IOException) {
                Log.e("CantaCar", "Auto non salvata", e)
                Toast.makeText(context, erroreSalvataggio, Toast.LENGTH_LONG).show()
            } finally {
                salvataggio = false
            }
        }
    }

    val stati = rememberSaveableStateHolder()
    when {
        pagina == Pagina.NUOVA -> {
            // L'id nasce con il modulo: premere due volte non crea due auto.
            val id = rememberSaveable { Garage.nuovoId() }
            ModuloScreen(null, null, oggi, salvataggio, { salva(it, id) }, { vai(if (autoId == null) Pagina.CASA else Pagina.AUTO) })
        }
        pagina == Pagina.MODIFICA && auto != null -> ModuloScreen(
            iniziale = remember { ModuloAuto.di(garage, auto.id) },
            kmAttuali = garage.ultimaLettura(auto.id)?.km ?: 0,
            oggi = oggi,
            salvataggio = salvataggio,
            onSalva = { salva(it, auto.id) },
            onChiudi = { vai(Pagina.AUTO) },
        )
        pagina == Pagina.VERIFICA && auto != null -> {
            BackHandler { vai(Pagina.AUTO) }
            VerificaScreen(garage, auto, oggi) { vai(Pagina.AUTO) }
        }
        auto != null && (sola != null || pagina == Pagina.AUTO) -> {
            val indietro = { vai(Pagina.CASA, null) }.takeIf { sola == null }
            BackHandler(enabled = indietro != null) { indietro?.invoke() }
            // Tornando da un'altra pagina l'elenco resta dov'era.
            stati.SaveableStateProvider(auto.id) {
                AutoScreen(
                    garage, auto, oggi, indietro,
                    onVerifica = { vai(Pagina.VERIFICA, auto.id) },
                    onModifica = { vai(Pagina.MODIFICA, auto.id) },
                    onAggiungi = { vai(Pagina.NUOVA) },
                )
            }
        }
        attive.isEmpty() -> BenvenutoScreen { vai(Pagina.NUOVA) }
        else -> stati.SaveableStateProvider("garage") {
            GarageScreen(garage, attive, oggi, onAuto = { vai(Pagina.AUTO, it) }, onAggiungi = { vai(Pagina.NUOVA, null) })
        }
    }
}

/** La data di oggi, riletta ogni volta che si torna sull'app: può restare aperta per giorni. */
@Composable
private fun oggi(): LocalDate {
    var oggi by remember { mutableStateOf(LocalDate.now()) }
    LifecycleResumeEffect(Unit) {
        oggi = LocalDate.now()
        onPauseOrDispose {}
    }
    return oggi
}
