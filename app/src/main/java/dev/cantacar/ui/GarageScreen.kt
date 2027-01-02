package dev.cantacar.ui

import android.content.res.Resources
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.cantacar.R
import dev.cantacar.calcolo.Scadenza
import dev.cantacar.calcolo.Stato
import dev.cantacar.calcolo.scadenze
import dev.cantacar.data.Auto
import dev.cantacar.data.Garage
import java.time.LocalDate

/** Prima auto: si parte da qui. */
@Composable
fun BenvenutoScreen(
    onAggiungi: () -> Unit,
    onRipristina: () -> Unit,
    onArchivio: (() -> Unit)?,
    onImpostazioni: () -> Unit,
    avviso: @Composable () -> Unit,
) {
    Schermata(testata = { Testata(stringResource(R.string.app_name)) }, avviso = avviso) {
        item {
            Riquadro {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(132.dp))
                    Text(stringResource(R.string.benvenuto_titolo), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                    Text(
                        stringResource(R.string.benvenuto_testo),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    PulsanteGrande(stringResource(R.string.azione_aggiungi_auto), onAggiungi)
                    TextButton(onRipristina) { Text(stringResource(R.string.benvenuto_ripristina)) }
                }
            }
        }
        if (onArchivio != null) item { RigaApri(stringResource(R.string.azione_archivio), onArchivio) }
        item { RigaApri(stringResource(R.string.impostazioni), onImpostazioni) }
    }
}

/** Due o più auto: prima quella con il lavoro più urgente. */
@Composable
fun GarageScreen(
    garage: Garage,
    auto: List<Auto>,
    oggi: LocalDate,
    onAuto: (String) -> Unit,
    onAggiungi: () -> Unit,
    onArchivio: (() -> Unit)?,
    onImpostazioni: () -> Unit,
    avviso: @Composable () -> Unit,
) {
    val righe = remember(garage, oggi) {
        auto.map { it to garage.scadenze(it.id, oggi) }.sortedWith(
            compareBy<Pair<Auto, List<Scadenza>>, Stato?>(nullsLast()) { it.second.firstOrNull()?.stato }
                .thenBy(nullsLast()) { it.second.firstOrNull()?.dataPrevista }
                .thenBy { it.first.nome.lowercase() },
        )
    }
    Schermata(testata = { Testata(stringResource(R.string.app_name)) }, avviso = avviso) {
        items(righe, key = { it.first.id }) { (auto, scadenze) ->
            RigaAuto(auto, garage.ultimaLettura(auto.id)?.km, scadenze, oggi) { onAuto(auto.id) }
        }
        item { PulsanteGrande(stringResource(R.string.azione_aggiungi_auto), onAggiungi, secondario = true) }
        if (onArchivio != null) item { RigaApri(stringResource(R.string.azione_archivio), onArchivio) }
        item { RigaApri(stringResource(R.string.impostazioni), onImpostazioni) }
    }
}

@Composable
private fun RigaAuto(auto: Auto, km: Int?, scadenze: List<Scadenza>, oggi: LocalDate, onClick: () -> Unit) {
    val res = LocalResources.current
    val urgenti = scadenze.count { it.stato == Stato.SCADUTO || it.stato == Stato.IN_SCADENZA }
    Surface(onClick = onClick, color = cardColor, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(auto.nome, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (km != null) {
                    Text(
                        Formati.km(km),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
            }
            if (urgenti > 0) {
                RigaScadenza(scadenze.first(), oggi)
                if (urgenti > 1) TestoMuto(pluralStringResource(R.plurals.garage_altri, urgenti - 1, urgenti - 1))
            } else {
                TestoMuto(res.prossimo(scadenze.firstOrNull { it.stato == Stato.IN_ORDINE }, oggi))
            }
        }
    }
}

/** Come [Nota], ma allineato al nome dell'auto. */
@Composable
private fun TestoMuto(testo: String) = Text(testo, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

private fun Resources.prossimo(s: Scadenza?, oggi: LocalDate): String {
    if (s == null) return getString(R.string.garage_da_verificare)
    return getString(R.string.garage_prossimo, nome(s.voce).minuscolo(), quando(s, oggi))
}
