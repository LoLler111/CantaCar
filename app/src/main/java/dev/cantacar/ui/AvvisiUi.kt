package dev.cantacar.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.cantacar.R
import dev.cantacar.app
import dev.cantacar.avvisi.Avviso
import dev.cantacar.avvisi.Cadenza
import dev.cantacar.avvisi.TestoAvviso
import dev.cantacar.calcolo.Scadenza
import dev.cantacar.calcolo.StimaKm
import dev.cantacar.data.Garage
import dev.cantacar.data.attive
import java.time.LocalDate

private const val RIGHE = 5

/** Le parole di un avviso: solo date e km precisi, perché può restare sullo schermo per giorni. */
fun Resources.testo(avviso: Avviso, garage: Garage, oggi: LocalDate): TestoAvviso {
    val auto = avviso.auto
    if (avviso.promemoriaKm) {
        val ultima = garage.ultimaLettura(auto.id)
        val stima = StimaKm.di(garage, auto.id)?.circa(oggi)
        val frase = listOfNotNull(
            ultima?.let { getString(R.string.km_ultima, Formati.km(it.km), Formati.ilGiorno(it.data, oggi)) },
            stima?.let { getString(R.string.km_stima, Formati.km(it)) },
        ).joinToString(" ")
        return TestoAvviso(getString(R.string.avviso_km, auto.nome), frase, frase)
    }
    val nome = { s: Scadenza -> if (s.legge) getString(R.string.avviso_legge, nome(s.voce)) else nome(s.voce) }
    val sola = avviso.scadenze.singleOrNull()
    if (sola != null) {
        val quando = quando(sola, oggi, preciso = false).replaceFirstChar { it.uppercase() }
        return TestoAvviso(getString(R.string.avviso_uno, auto.nome, nome(sola)), quando, quando)
    }
    val righe = avviso.scadenze.take(RIGHE).map { getString(R.string.avviso_riga, nome(it), quando(it, oggi, preciso = false)) }
    val altri = avviso.scadenze.size - righe.size
    return TestoAvviso(
        getString(R.string.avviso_molti, auto.nome, avviso.scadenze.size),
        avviso.scadenze.joinToString(", ") { nome(it) },
        (righe + listOfNotNull(if (altri > 0) getQuantityString(R.plurals.avviso_altri, altri, altri) else null)).joinToString("\n"),
    )
}

/** Accende o spegne gli avvisi; se serve chiede il permesso di Android, solo qui. */
@Composable
fun rememberImpostaAvvisi(): (scadenze: Boolean, km: Boolean) -> Unit {
    val context = LocalContext.current
    val permesso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concesso ->
        if (!concesso) Toast.makeText(context, R.string.avvisi_negati, Toast.LENGTH_LONG).show()
    }
    return { scadenze, km ->
        val prima = context.app.avvisi.scelte.value
        context.app.avvisi.imposta(scadenze, km)
        val accende = (scadenze && !prima.scadenze) || (km && !prima.km)
        if (accende && Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permesso.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/** Dopo la prima auto: una riga, mai una finestra. Chiusa o accettata, non torna più. */
@Composable
fun RigaAvvisi(garage: Garage, imposta: (Boolean, Boolean) -> Unit) {
    val scelte by LocalContext.current.app.avvisi.scelte.collectAsState()
    if (!scelte.proposta || garage.attive.isEmpty()) return
    RigaProposta(
        stringResource(R.string.avvisi_proposta), stringResource(R.string.avvisi_proposta_sotto),
        onClick = null, onChiudi = { imposta(false, false) },
        pulsante = stringResource(R.string.avvisi_attiva), onPulsante = { imposta(true, true) },
    )
}

/** Gli interruttori nelle Impostazioni. */
@Composable
fun SezioneAvvisi(imposta: (Boolean, Boolean) -> Unit) {
    val context = LocalContext.current
    val scelte by context.app.avvisi.scelte.collectAsState()
    // Il blocco si cambia fuori dall'app: si rilegge ogni volta che si torna.
    var giro by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        giro++
        onPauseOrDispose {}
    }
    val bloccati = remember(giro, scelte) { context.app.avvisi.bloccati() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TitoloSezione(stringResource(R.string.avvisi_sezione))
        RigaInterruttore(
            stringResource(R.string.avvisi_scadenze), scelte.scadenze, { imposta(it, scelte.km) }, stringResource(R.string.avvisi_scadenze_sotto),
        )
        RigaInterruttore(stringResource(R.string.avvisi_km), scelte.km, { imposta(scelte.scadenze, it) }, stringResource(R.string.avvisi_km_sotto))
        if (scelte.km) {
            Riquadro {
                Text(stringResource(R.string.avvisi_km_ogni), style = MaterialTheme.typography.titleMedium)
                val cadenze = listOf(
                    Cadenza.DUE_SETTIMANE to stringResource(R.string.avvisi_km_due_settimane),
                    Cadenza.MESE to stringResource(R.string.avvisi_km_mese),
                    Cadenza.TRE_MESI to stringResource(R.string.avvisi_km_tre_mesi),
                )
                // Con i caratteri grandi "2 settimane" non sta in un terzo di riga.
                for (riga in cadenze.chunked(if (LocalDensity.current.fontScale > 1.1f) 1 else 3)) {
                    Scelta(riga, scelte.cadenza, { context.app.avvisi.imposta(it) }, Modifier.padding(top = 8.dp))
                }
            }
        }
        if (bloccati) {
            RigaApri(stringResource(R.string.avvisi_bloccati), { context.apriImpostazioniAvvisi() }, stringResource(R.string.avvisi_bloccati_sotto))
        }
    }
}

private fun Context.apriImpostazioniAvvisi() = try {
    startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
} catch (e: ActivityNotFoundException) {
    Log.w("Avvisi", "Impostazioni non apribili", e)
    Unit
}
