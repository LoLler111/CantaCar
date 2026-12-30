package dev.cantacar.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.cantacar.R
import dev.cantacar.data.Auto
import dev.cantacar.data.Garage
import dev.cantacar.data.archiviate
import dev.cantacar.data.cestino
import dev.cantacar.data.giorniNelCestino
import dev.cantacar.update.AppRelease

/** Auto vendute e auto eliminate da poco. */
@Composable
fun ArchivioScreen(
    garage: Garage,
    adesso: Long,
    onIndietro: () -> Unit,
    onStorico: (Auto) -> Unit,
    onRimetti: (Auto) -> Unit,
    onRipristina: (Auto) -> Unit,
    onPerSempre: (Auto) -> Unit,
) {
    var daEliminare by rememberSaveable { mutableStateOf<String?>(null) }
    garage.cestino.firstOrNull { it.id == daEliminare }?.let { auto ->
        AlertDialog(
            onDismissRequest = { daEliminare = null },
            title = { Text(stringResource(R.string.cestino_domanda, auto.nome)) },
            text = { Text(stringResource(R.string.cestino_domanda_testo)) },
            confirmButton = {
                TextButton({
                    daEliminare = null
                    onPerSempre(auto)
                }) { Text(stringResource(R.string.cestino_per_sempre)) }
            },
            dismissButton = { TextButton({ daEliminare = null }) { Text(stringResource(R.string.azione_annulla)) } },
        )
    }
    Schermata(testata = { Testata(stringResource(R.string.azione_archivio), onIndietro = onIndietro) }) {
        if (garage.archiviate.isEmpty() && garage.cestino.isEmpty()) item { Nota(stringResource(R.string.archivio_vuoto)) }
        if (garage.archiviate.isNotEmpty()) {
            item { TitoloSezione(stringResource(R.string.archivio_sezione)) }
            item { Nota(stringResource(R.string.archivio_testo)) }
            items(garage.archiviate, key = { it.id }) { auto ->
                Riquadro {
                    Text(auto.nome, style = MaterialTheme.typography.titleLarge)
                    garage.ultimaLettura(auto.id)?.let { Text(Formati.km(it.km), style = MaterialTheme.typography.bodyMedium) }
                    DuePulsanti(R.string.storico_titolo, { onStorico(auto) }, R.string.archivio_rimetti, { onRimetti(auto) })
                }
            }
        }
        if (garage.cestino.isNotEmpty()) {
            item { TitoloSezione(stringResource(R.string.cestino_sezione)) }
            item { Nota(stringResource(R.string.cestino_testo)) }
            items(garage.cestino, key = { it.id }) { auto ->
                Riquadro {
                    Text(auto.nome, style = MaterialTheme.typography.titleLarge)
                    val giorni = giorniNelCestino(auto, adesso)
                    Text(pluralStringResource(R.plurals.cestino_giorni, giorni, giorni), style = MaterialTheme.typography.bodyMedium)
                    DuePulsanti(R.string.cestino_ripristina, { onRipristina(auto) }, R.string.cestino_per_sempre, { daEliminare = auto.id })
                }
            }
        }
    }
}

@Composable
private fun DuePulsanti(primo: Int, onPrimo: () -> Unit, secondo: Int, onSecondo: () -> Unit) {
    FlowRow(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onPrimo) { Text(stringResource(primo)) }
        TextButton(onSecondo) { Text(stringResource(secondo)) }
    }
}

/** Riga «Nuova versione», come in CantaCard: il download parte solo se si tocca, e lo fa il browser. */
@Composable
fun RigaAggiornamento(versione: AppRelease?, onClick: (AppRelease) -> Unit) {
    if (versione == null) return
    val colori = MaterialTheme.colorScheme
    Surface(
        onClick = { onClick(versione) },
        color = colori.primaryContainer,
        contentColor = colori.onPrimaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
    ) {
        Row(Modifier.padding(14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_system_update), contentDescription = null, modifier = Modifier.size(24.dp))
            Column {
                Text(stringResource(R.string.aggiornamento_titolo, versione.version), style = MaterialTheme.typography.titleSmall)
                val context = LocalContext.current
                Text(
                    if (versione.apkSize > 0) {
                        stringResource(R.string.aggiornamento_tocca, Formatter.formatShortFileSize(context, versione.apkSize))
                    } else {
                        stringResource(R.string.aggiornamento_tocca_senza_peso)
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
