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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.cantacar.R
import dev.cantacar.calcolo.Lavoro
import dev.cantacar.calcolo.Motivo
import dev.cantacar.calcolo.Scadenza
import dev.cantacar.calcolo.Stato
import dev.cantacar.calcolo.StimaKm
import dev.cantacar.calcolo.scadenze
import dev.cantacar.data.Auto
import dev.cantacar.data.Garage
import dev.cantacar.data.Voce
import dev.cantacar.modulo.daConfermare
import dev.cantacar.modulo.intervalli
import dev.cantacar.modulo.nonSeguiti
import java.time.LocalDate

/** Quello che si può fare dalla scheda di un'auto. */
class AzioniAuto(
    val km: () -> Unit,
    /** Segna un lavoro fatto, già scelto se non è `null`. */
    val fatto: (Voce?) -> Unit,
    val lavoro: (Voce) -> Unit,
    val verifica: () -> Unit,
    val storico: () -> Unit,
    val intervalli: () -> Unit,
    val nonSeguiti: () -> Unit,
    val nuovoLavoro: () -> Unit,
    val modifica: () -> Unit,
    val aggiungiAuto: () -> Unit,
    val archivia: () -> Unit,
    val elimina: () -> Unit,
    val impostazioni: () -> Unit,
)

/** La scheda dell'auto: cosa fare e quando. [onIndietro] è `null` se è l'unica auto. */
@Composable
fun AutoScreen(garage: Garage, auto: Auto, oggi: LocalDate, onIndietro: (() -> Unit)?, azioni: AzioniAuto, avviso: @Composable () -> Unit) {
    val res = LocalResources.current
    val scadenze = remember(garage, auto.id, oggi) { garage.scadenze(auto.id, oggi).groupBy { it.stato } }
    val nonSeguiti = remember(garage, auto.id) { garage.nonSeguiti(auto.id).size }
    val intervalli = remember(garage, auto.id, oggi) { garage.intervalli(auto.id, oggi) }
    val scaduti = scadenze[Stato.SCADUTO].orEmpty()
    val inScadenza = scadenze[Stato.IN_SCADENZA].orEmpty()
    val altri = scadenze[Stato.IN_ORDINE].orEmpty()
    val daVerificare = scadenze[Stato.DA_VERIFICARE].orEmpty()
    // Se non c'è niente di urgente, in evidenza va il primo dei lavori in ordine.
    val prossimo = altri.firstOrNull().takeIf { scaduti.isEmpty() && inScadenza.isEmpty() }

    Schermata(
        testata = { Testata(auto.nome, res.alimentazione(garage, auto), onIndietro) { Menu(azioni) } },
        avviso = avviso,
    ) {
        item(key = "km") {
            Riquadro {
                val lettura = garage.ultimaLettura(auto.id)
                ConPulsante({ FilledTonalButton(onClick = azioni.km) { Text(stringResource(R.string.azione_aggiorna)) } }) {
                    Column(Modifier.semantics(mergeDescendants = true) {}) {
                        Text(Formati.km(lettura?.km ?: 0), style = MaterialTheme.typography.titleLarge)
                        if (lettura != null) {
                            // Dopo un mese la lettura da sola inganna: accanto c'è la stima.
                            val stima = if (lettura.data.plusMonths(1) <= oggi) StimaKm.di(garage, auto.id)?.circa(oggi) else null
                            val letti = stringResource(R.string.auto_letti, Formati.ilGiorno(lettura.data, oggi))
                            Text(
                                if (stima == null) letti else stringResource(R.string.auto_letti_stima, letti, Formati.km(stima)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        items(scaduti, key = { it.voce.id }) { s ->
            RigaScadenza(s, oggi, onClick = { azioni.lavoro(s.voce) }, onFatto = { azioni.fatto(s.voce) })
        }
        if (inScadenza.isNotEmpty()) {
            item { TitoloSezione(stringResource(R.string.sezione_in_scadenza)) }
            items(inScadenza, key = { it.voce.id }) { s -> RigaScadenza(s, oggi, onClick = { azioni.lavoro(s.voce) }) }
        }
        if (prossimo != null) {
            item { TitoloSezione(stringResource(R.string.sezione_prossimo)) }
            item(key = prossimo.voce.id) { RigaScadenza(prossimo, oggi, inEvidenza = true, onClick = { azioni.lavoro(prossimo.voce) }) }
        }
        if (scaduti.isEmpty() && inScadenza.isEmpty() && altri.isEmpty() && daVerificare.isNotEmpty()) {
            item { Riquadro { Text(stringResource(R.string.auto_senza_date), style = MaterialTheme.typography.bodyLarge) } }
        }
        item(key = "fatto") { PulsanteGrande(stringResource(R.string.azione_segna_fatto), { azioni.fatto(null) }) }
        val seguenti = if (prossimo != null) altri.drop(1) else altri
        if (seguenti.isNotEmpty()) {
            item { TitoloSezione(stringResource(R.string.sezione_piu_avanti)) }
            items(seguenti, key = { it.voce.id }) { s -> RigaScadenza(s, oggi, onClick = { azioni.lavoro(s.voce) }) }
        }
        if (daVerificare.isNotEmpty()) {
            item(key = "verifica") {
                RigaApri(pluralStringResource(R.plurals.auto_da_verificare, daVerificare.size, daVerificare.size), azioni.verifica)
            }
        }
        item(key = "storico") { RigaApri(stringResource(R.string.storico_titolo), azioni.storico) }
        if (intervalli.isNotEmpty()) {
            item(key = "intervalli") {
                val mancano = intervalli.count { it.daConfermare }
                RigaApri(
                    stringResource(R.string.intervalli_titolo), azioni.intervalli,
                    if (mancano > 0) pluralStringResource(R.plurals.intervalli_mancano, mancano, mancano) else null,
                )
            }
        }
        if (nonSeguiti > 0) item(key = "nonSeguiti") { RigaApri(stringResource(R.string.non_seguiti_titolo), azioni.nonSeguiti) }
        item { PulsanteGrande(stringResource(R.string.azione_aggiungi_lavoro), azioni.nuovoLavoro, secondario = true) }
        item { Nota(stringResource(R.string.avvertenza_piano)) }
    }
}

@Composable
private fun Menu(azioni: AzioniAuto) {
    var aperto by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { aperto = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.azione_altro), tint = Color.White)
        }
        DropdownMenu(expanded = aperto, onDismissRequest = { aperto = false }) {
            listOf(
                R.string.azione_modifica_dati to azioni.modifica,
                R.string.azione_aggiungi_auto to azioni.aggiungiAuto,
                R.string.azione_archivia to azioni.archivia,
                R.string.azione_elimina to azioni.elimina,
                R.string.impostazioni to azioni.impostazioni,
            ).forEach { (testo, azione) ->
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
fun RigaScadenza(
    s: Scadenza,
    oggi: LocalDate,
    inEvidenza: Boolean = false,
    onClick: (() -> Unit)? = null,
    onFatto: (() -> Unit)? = null,
) {
    val res = LocalResources.current
    val colori = MaterialTheme.colorScheme
    val (sfondo, testo) = when {
        s.stato == Stato.SCADUTO -> Brand.Rosso to Color.White
        s.stato == Stato.IN_SCADENZA -> Brand.Giallo to Color(0xFF14233A)
        inEvidenza -> colori.primaryContainer to colori.onPrimaryContainer
        else -> cardColor to colori.onSurface
    }
    val scaduto = stringResource(R.string.stato_scaduto)
    // Il colore non basta: chi usa TalkBack sente anche "Scaduto".
    val modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { if (s.stato == Stato.SCADUTO) stateDescription = scaduto }
    val contenuto = @Composable {
        val aFianco = @Composable {
            if (onFatto != null) {
                Button(onFatto, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFFB01624))) {
                    Text(stringResource(R.string.azione_fatto))
                }
            } else if (s.legge) {
                Legge()
            }
        }
        ConPulsante(aFianco, Modifier.padding(16.dp)) {
            Text(res.nome(s.voce), style = MaterialTheme.typography.titleMedium)
            Text(
                res.quando(s, oggi),
                style = MaterialTheme.typography.bodyMedium,
                color = if (sfondo == cardColor) colori.onSurfaceVariant else testo,
            )
            if (s.legge && onFatto != null) Legge(Modifier.padding(top = 6.dp))
        }
    }
    if (onClick != null) {
        Surface(onClick, modifier, color = sfondo, contentColor = testo, shape = MaterialTheme.shapes.medium, content = contenuto)
    } else {
        Surface(modifier, color = sfondo, contentColor = testo, shape = MaterialTheme.shapes.medium, content = contenuto)
    }
}

/** Obbligo di legge, sempre distinto da un consiglio. */
@Composable
fun Legge(modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.etichetta_legge),
        style = MaterialTheme.typography.labelMedium,
        color = Color.White,
        modifier = modifier.background(Brand.BluScuro, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/** I lavori senza una data, ognuno con cosa fare per saperla. */
@Composable
fun VerificaScreen(
    garage: Garage,
    auto: Auto,
    oggi: LocalDate,
    onIndietro: () -> Unit,
    onLavoro: (Voce) -> Unit,
    /** Segna il lavoro come fatto: oggi, oppure in un giorno da scrivere. */
    onFatto: (Voce, oggi: Boolean) -> Unit,
    onIntervallo: (Voce) -> Unit,
) {
    val righe = remember(garage, auto.id, oggi) { garage.scadenze(auto.id, oggi).filter { it.stato == Stato.DA_VERIFICARE } }
    Schermata(testata = { Testata(stringResource(R.string.verifica_titolo), auto.nome, onIndietro) }) {
        items(righe, key = { it.voce.id }) { s ->
            Surface(onClick = { onLavoro(s.voce) }, color = cardColor, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Verifica(s, onFatto, onIntervallo)
                }
            }
        }
        item { Nota(stringResource(R.string.avvertenza_piano)) }
    }
}

/** Cosa manca a un lavoro e i pulsanti per completarlo. */
@Composable
fun Verifica(s: Scadenza, onFatto: (Voce, oggi: Boolean) -> Unit, onIntervallo: (Voce) -> Unit, conNome: Boolean = true) {
    val res = LocalResources.current
    if (conNome) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(res.nome(s.voce), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (s.legge) Legge()
        }
    }
    Text(res.daVerificare(s), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    when (s.motivo) {
        Motivo.NON_LO_SO, Motivo.MANCA_LA_PARTENZA -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ onFatto(s.voce, false) }, Modifier.weight(1f)) { Text(stringResource(R.string.verifica_so_ora)) }
            FilledTonalButton({ onFatto(s.voce, true) }, Modifier.weight(1f)) { Text(stringResource(R.string.verifica_fatto_oggi)) }
        }
        Motivo.SENZA_INTERVALLO, Motivo.SERVE_NUOVA_DATA -> {
            val data = s.motivo == Motivo.SERVE_NUOVA_DATA || s.lavoro == Lavoro.BOMBOLE_METANO
            Button({ onIntervallo(s.voce) }, Modifier.fillMaxWidth()) {
                Text(stringResource(if (data) R.string.verifica_scrivi_scadenza else R.string.verifica_scrivi_intervallo))
            }
        }
        Motivo.MANCANO_I_KM, null -> Unit
    }
}
