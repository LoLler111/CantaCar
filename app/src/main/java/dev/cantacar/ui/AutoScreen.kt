package dev.cantacar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.cantacar.R
import dev.cantacar.calcolo.Scadenza
import dev.cantacar.calcolo.Stato
import dev.cantacar.calcolo.scadenze
import dev.cantacar.data.Auto
import dev.cantacar.data.Garage
import java.time.LocalDate

/** La scheda dell'auto: cosa fare e quando. [onIndietro] è `null` se è l'unica auto. */
@Composable
fun AutoScreen(
    garage: Garage,
    auto: Auto,
    oggi: LocalDate,
    onIndietro: (() -> Unit)?,
    onVerifica: () -> Unit,
    onModifica: () -> Unit,
    onAggiungi: () -> Unit,
) {
    val res = LocalResources.current
    val scadenze = remember(garage, auto.id, oggi) { garage.scadenze(auto.id, oggi).groupBy { it.stato } }
    val scaduti = scadenze[Stato.SCADUTO].orEmpty()
    val inScadenza = scadenze[Stato.IN_SCADENZA].orEmpty()
    val altri = scadenze[Stato.IN_ORDINE].orEmpty()
    val daVerificare = scadenze[Stato.DA_VERIFICARE].orEmpty()
    // Se non c'è niente di urgente, in evidenza va il primo dei lavori in ordine.
    val prossimo = altri.firstOrNull().takeIf { scaduti.isEmpty() && inScadenza.isEmpty() }

    Schermata(
        testata = {
            Testata(auto.nome, res.alimentazione(garage, auto), onIndietro) { Menu(onModifica, onAggiungi) }
        },
    ) {
        garage.ultimaLettura(auto.id)?.let { lettura ->
            item {
                Riquadro(Modifier.semantics(mergeDescendants = true) {}) {
                    Text(Formati.km(lettura.km), style = MaterialTheme.typography.titleLarge)
                    Text(
                        stringResource(R.string.auto_letti, Formati.ilGiorno(lettura.data, oggi)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(scaduti, key = { it.voce.id }) { RigaScadenza(it, oggi) }
        if (inScadenza.isNotEmpty()) {
            item { TitoloSezione(stringResource(R.string.sezione_in_scadenza)) }
            items(inScadenza, key = { it.voce.id }) { RigaScadenza(it, oggi) }
        }
        if (prossimo != null) {
            item { TitoloSezione(stringResource(R.string.sezione_prossimo)) }
            item(key = prossimo.voce.id) { RigaScadenza(prossimo, oggi, inEvidenza = true) }
        }
        val seguenti = if (prossimo != null) altri.drop(1) else altri
        if (seguenti.isNotEmpty()) {
            item { TitoloSezione(stringResource(R.string.sezione_piu_avanti)) }
            items(seguenti, key = { it.voce.id }) { RigaScadenza(it, oggi) }
        }
        if (scaduti.isEmpty() && inScadenza.isEmpty() && altri.isEmpty() && daVerificare.isNotEmpty()) {
            item { Riquadro { Text(stringResource(R.string.auto_senza_date), style = MaterialTheme.typography.bodyLarge) } }
        }
        if (daVerificare.isNotEmpty()) {
            item {
                Surface(onClick = onVerifica, color = cardColor, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            pluralStringResource(R.plurals.auto_da_verificare, daVerificare.size, daVerificare.size),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Text("›", style = MaterialTheme.typography.titleLarge, modifier = Modifier.clearAndSetSemantics {})
                    }
                }
            }
        }
        item { Nota(stringResource(R.string.avvertenza_piano)) }
    }
}

@Composable
private fun Menu(onModifica: () -> Unit, onAggiungi: () -> Unit) {
    var aperto by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { aperto = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.azione_altro), tint = Color.White)
        }
        DropdownMenu(expanded = aperto, onDismissRequest = { aperto = false }) {
            for ((testo, azione) in listOf(R.string.azione_modifica_dati to onModifica, R.string.azione_aggiungi_auto to onAggiungi)) {
                DropdownMenuItem(
                    text = { Text(stringResource(testo)) },
                    onClick = {
                        aperto = false
                        azione()
                    },
                )
            }
        }
    }
}

/** Un lavoro e quando farlo: rosso solo se scaduto, giallo se in scadenza. */
@Composable
fun RigaScadenza(s: Scadenza, oggi: LocalDate, inEvidenza: Boolean = false) {
    val res = LocalResources.current
    val colori = MaterialTheme.colorScheme
    val (sfondo, testo) = when {
        s.stato == Stato.SCADUTO -> Brand.Rosso to Color.White
        s.stato == Stato.IN_SCADENZA -> Brand.Giallo to Color(0xFF14233A)
        inEvidenza -> colori.primaryContainer to colori.onPrimaryContainer
        else -> cardColor to colori.onSurface
    }
    val scaduto = stringResource(R.string.stato_scaduto)
    Riquadro(
        // Il colore non basta: chi usa TalkBack sente anche "Scaduto".
        modifier = Modifier.semantics(mergeDescendants = true) { if (s.stato == Stato.SCADUTO) stateDescription = scaduto },
        colore = sfondo,
        contenuto = testo,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(res.nome(s.voce), style = MaterialTheme.typography.titleMedium)
                Text(
                    res.quando(s, oggi),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (sfondo == cardColor) colori.onSurfaceVariant else testo,
                )
            }
            if (s.legge) Legge()
        }
    }
}

/** Obbligo di legge, sempre distinto da un consiglio. */
@Composable
fun Legge() {
    Text(
        stringResource(R.string.etichetta_legge),
        style = MaterialTheme.typography.labelMedium,
        color = Color.White,
        modifier = Modifier.background(Brand.BluScuro, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/** I lavori senza una data, ognuno con cosa fare per saperla. */
@Composable
fun VerificaScreen(garage: Garage, auto: Auto, oggi: LocalDate, onIndietro: () -> Unit) {
    val res = LocalResources.current
    val righe = remember(garage, auto.id, oggi) { garage.scadenze(auto.id, oggi).filter { it.stato == Stato.DA_VERIFICARE } }
    Schermata(testata = { Testata(stringResource(R.string.verifica_titolo), auto.nome, onIndietro) }) {
        items(righe, key = { it.voce.id }) { s ->
            Riquadro(Modifier.semantics(mergeDescendants = true) {}) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(res.nome(s.voce), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (s.legge) Legge()
                }
                Text(
                    res.daVerificare(s),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item { Nota(stringResource(R.string.avvertenza_piano)) }
    }
}
