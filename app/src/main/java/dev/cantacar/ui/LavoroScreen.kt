package dev.cantacar.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.cantacar.R
import dev.cantacar.calcolo.Lavoro
import dev.cantacar.calcolo.Motivo
import dev.cantacar.calcolo.Stato
import dev.cantacar.calcolo.interventiDi
import dev.cantacar.calcolo.scadenze
import dev.cantacar.data.Auto
import dev.cantacar.data.Garage
import dev.cantacar.data.Intervento
import dev.cantacar.data.OrigineIntervallo
import dev.cantacar.data.RigaStorico
import dev.cantacar.data.Voce
import dev.cantacar.data.storico
import dev.cantacar.modulo.ModuloVoce
import dev.cantacar.modulo.nonSeguiti
import java.time.LocalDate

class AzioniLavoro(
    val fatto: (Voce, oggi: Boolean) -> Unit,
    val intervallo: (Voce) -> Unit,
    val tornaGenerico: (Voce) -> Unit,
    val segui: (Voce, Boolean) -> Unit,
    val maiFatto: (Voce) -> Unit,
    val elimina: (Voce) -> Unit,
    val intervento: (Intervento) -> Unit,
)

/** Un lavoro da vicino: quando, perché, ogni quanto e le volte precedenti. */
@Composable
fun LavoroScreen(garage: Garage, auto: Auto, voce: Voce, oggi: LocalDate, onIndietro: () -> Unit, azioni: AzioniLavoro) {
    val res = LocalResources.current
    val s = remember(garage, voce.id, oggi) { garage.scadenze(auto.id, oggi).firstOrNull { x -> x.voci.any { it.id == voce.id } } }
    val volte = remember(garage, voce.id) {
        garage.interventiDi(voce).map { RigaStorico(it.data, it.km, it) }
            .sortedWith(compareByDescending<RigaStorico, LocalDate?>(nullsFirst()) { it.data }.thenByDescending { it.km ?: -1 })
    }
    Schermata(testata = { Testata(res.nome(voce), auto.nome, onIndietro) }) {
        if (s != null && s.stato != Stato.DA_VERIFICARE) {
            item {
                Riquadro(Modifier.semantics(mergeDescendants = true) {}) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Sotto(stringResource(R.string.lavoro_prossima), Modifier.weight(1f))
                        if (s.legge) Legge()
                    }
                    Text(res.traguardo(s, oggi), style = MaterialTheme.typography.headlineSmall)
                    Sotto(res.dettaglio(s, garage, oggi))
                }
            }
            item {
                Riquadro(Modifier.semantics(mergeDescendants = true) {}) {
                    Text(stringResource(R.string.lavoro_calcolo), style = MaterialTheme.typography.titleMedium)
                    Sotto(res.comeSiCalcola(s, garage))
                }
            }
            item { PulsanteGrande(stringResource(R.string.azione_segna_fatto), { azioni.fatto(s.voce, true) }) }
        } else if (s != null) {
            item {
                Riquadro {
                    Verifica(s, azioni.fatto, azioni.intervallo, conNome = false)
                    // Per le scadenze di legge "mai fatto" non aggiunge niente a "non lo so".
                    if (s.motivo == Motivo.NON_LO_SO && !s.legge) {
                        TextButton({ azioni.maiFatto(s.voce) }) { Text(stringResource(R.string.lavoro_mai_fatto)) }
                    }
                }
            }
        }
        if (s != null) {
            item { Intervallo(s.voce, oggi, azioni) }
        }
        item {
            RigaInterruttore(
                stringResource(R.string.lavoro_segui), s != null, { azioni.segui(voce, it) },
                stringResource(R.string.lavoro_segui_no).takeIf { s == null },
            )
        }
        if (volte.isNotEmpty()) {
            item { TitoloSezione(stringResource(R.string.lavoro_precedenti)) }
            items(volte, key = { it.intervento!!.id }) { riga -> RigaIntervento(riga, garage) { azioni.intervento(it) } }
        } else if (voce.tipoLavoro == Lavoro.PERSONALE) {
            item { TextButton({ azioni.elimina(voce) }) { Text(stringResource(R.string.lavoro_elimina)) } }
        }
        item { Nota(stringResource(R.string.avvertenza_piano)) }
    }
}

@Composable
private fun Intervallo(voce: Voce, oggi: LocalDate, azioni: AzioniLavoro) {
    val res = LocalResources.current
    val soloData = !ModuloVoce.chiedeIntervallo(voce.tipoLavoro)
    Riquadro {
        ConPulsante({ FilledTonalButton({ azioni.intervallo(voce) }) { Text(stringResource(R.string.azione_modifica)) } }) {
            val ogni = res.intervallo(voce)
            Text(
                when {
                    ogni.isNotEmpty() -> stringResource(R.string.lavoro_ogni, ogni)
                    voce.scadenzaFissa != null -> stringResource(R.string.quando_data, Formati.ilGiorno(voce.scadenzaFissa, oggi))
                    else -> stringResource(if (soloData) R.string.lavoro_nessuna_data else R.string.lavoro_nessun_intervallo)
                },
                style = MaterialTheme.typography.titleMedium,
            )
            if (ogni.isNotEmpty() || voce.scadenzaFissa != null) Sotto(res.origine(voce))
        }
        if (voce.origine == OrigineIntervallo.UTENTE && voce.tipoLavoro != Lavoro.PERSONALE && voce.tipoLavoro != Lavoro.BOMBOLE_METANO.codice) {
            TextButton({ azioni.tornaGenerico(voce) }) { Text(stringResource(R.string.lavoro_torna_generico)) }
        }
    }
}

@Composable
private fun Sotto(testo: String, modifier: Modifier = Modifier) {
    Text(testo, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Una riga dello storico. Il montaggio di un impianto si corregge in «Modifica i dati», non qui. */
@Composable
private fun RigaIntervento(riga: RigaStorico, garage: Garage, onClick: (Intervento) -> Unit) {
    val res = LocalResources.current
    val forma = MaterialTheme.shapes.medium
    val contenuto = @Composable {
        Column(Modifier.padding(16.dp)) {
            Text(res.titolo(riga, garage), style = MaterialTheme.typography.titleMedium)
            Sotto(sottotitolo(riga))
            val note = listOfNotNull(riga.intervento?.officina, riga.intervento?.nota).joinToString(". ")
            if (note.isNotEmpty()) Sotto(note)
        }
    }
    val intervento = riga.intervento
    if (intervento != null) {
        Surface({ onClick(intervento) }, Modifier.fillMaxWidth(), color = cardColor, shape = forma, content = contenuto)
    } else {
        Surface(Modifier.fillMaxWidth(), color = cardColor, shape = forma, content = contenuto)
    }
}

/** Tutti i lavori fatti, per anno, con il totale speso. */
@Composable
fun StoricoScreen(garage: Garage, auto: Auto, onIndietro: () -> Unit, onIntervento: (Intervento) -> Unit) {
    val anni = remember(garage, auto.id) { garage.storico(auto.id) }
    Schermata(testata = { Testata(stringResource(R.string.storico_titolo), auto.nome, onIndietro) }) {
        if (anni.isEmpty()) item { Riquadro { Text(stringResource(R.string.storico_vuoto), style = MaterialTheme.typography.bodyLarge) } }
        for (anno in anni) {
            item(key = "anno-${anno.anno}") {
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) { TitoloSezione(anno.anno?.toString() ?: stringResource(R.string.storico_senza_data)) }
                    if (anno.costoCentesimi > 0) {
                        Text(Formati.euro(anno.costoCentesimi), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(end = 4.dp))
                    }
                }
            }
            items(anno.righe, key = { it.intervento?.id ?: it.impianto!!.id }) { RigaIntervento(it, garage, onIntervento) }
        }
    }
}

/** I lavori spenti dall'utente, da riaccendere. */
@Composable
fun NonSeguitiScreen(garage: Garage, auto: Auto, onIndietro: () -> Unit, onSegui: (Voce) -> Unit) {
    val res = LocalResources.current
    val voci = remember(garage, auto.id) { garage.nonSeguiti(auto.id) }
    Schermata(testata = { Testata(stringResource(R.string.non_seguiti_titolo), auto.nome, onIndietro) }) {
        item { Nota(stringResource(R.string.non_seguiti_testo)) }
        items(voci, key = { it.id }) { voce -> RigaInterruttore(res.nome(voce), false, { onSegui(voce) }) }
    }
}
