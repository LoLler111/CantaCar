package dev.cantacar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.cantacar.R
import dev.cantacar.data.Auto
import dev.cantacar.data.Garage
import dev.cantacar.data.Voce
import dev.cantacar.modulo.daConfermare
import dev.cantacar.modulo.intervalli
import java.time.LocalDate

/** Tutti gli intervalli in fila: si confermano o si correggono con il libretto di manutenzione in mano. */
@Composable
fun IntervalliScreen(
    garage: Garage,
    auto: Auto,
    oggi: LocalDate,
    onIndietro: () -> Unit,
    onConferma: (Voce) -> Unit,
    onCambia: (Voce) -> Unit,
) {
    val voci = remember(garage, auto.id, oggi) { garage.intervalli(auto.id, oggi) }
    val mancano = voci.count { it.daConfermare }
    Schermata(testata = { Testata(stringResource(R.string.intervalli_titolo), auto.nome, onIndietro) }) {
        item(key = "stato") {
            Riquadro {
                Text(
                    if (mancano == 0) stringResource(R.string.intervalli_finito) else pluralStringResource(R.plurals.intervalli_mancano, mancano, mancano),
                    style = MaterialTheme.typography.titleMedium,
                )
                Testo(stringResource(R.string.intervalli_spiega))
            }
        }
        items(voci, key = { it.tipoLavoro }) { RigaIntervallo(it, onConferma, onCambia) }
        item { Nota(stringResource(R.string.intervalli_esclusi)) }
        item { Nota(stringResource(R.string.avvertenza_piano)) }
    }
}

@Composable
private fun RigaIntervallo(voce: Voce, onConferma: (Voce) -> Unit, onCambia: (Voce) -> Unit) {
    val res = LocalResources.current
    val nome = res.nome(voce)
    val ogni = res.intervallo(voce)
    Riquadro {
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(nome, style = MaterialTheme.typography.titleMedium)
            if (ogni.isEmpty()) {
                Testo(res.senzaIntervallo(voce))
            } else {
                Text(stringResource(R.string.lavoro_ogni, ogni), style = MaterialTheme.typography.bodyLarge)
                Testo(if (voce.daConfermare) stringResource(R.string.intervalli_da_confermare) else res.origine(voce))
            }
        }
        // Con TalkBack i pulsanti sono tutti uguali: ognuno dice anche di quale lavoro è.
        val descrivi = { testo: String -> Modifier.semantics { contentDescription = "$testo, $nome" } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ogni.isEmpty()) {
                val testo = stringResource(R.string.verifica_scrivi_intervallo)
                FilledTonalButton({ onCambia(voce) }, descrivi(testo)) { Text(testo) }
            } else {
                val cambia = stringResource(R.string.intervalli_cambia)
                FilledTonalButton({ onCambia(voce) }, descrivi(cambia)) { Text(cambia) }
                // Per ultimo: quando sparisce, sotto il dito non arriva un altro pulsante.
                if (voce.daConfermare) {
                    val vaBene = stringResource(R.string.intervalli_va_bene)
                    Button({ onConferma(voce) }, descrivi(vaBene)) { Text(vaBene) }
                }
            }
        }
    }
}

@Composable
private fun Testo(testo: String) {
    Text(testo, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
