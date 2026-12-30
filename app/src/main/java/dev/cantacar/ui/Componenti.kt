package dev.cantacar.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cantacar.R

/** Testata blu con gli angoli arrotondati: logo oppure freccia, titolo e azioni a destra. */
@Composable
fun Testata(
    titolo: String,
    sottotitolo: String? = null,
    onIndietro: (() -> Unit)? = null,
    chiudi: Boolean = false,
    azioni: @Composable RowScope.() -> Unit = {},
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .background(headerColor)
            .statusBarsPadding()
            .heightIn(min = 72.dp)
            .padding(horizontal = 4.dp, vertical = 6.dp),
    ) {
        if (onIndietro != null) {
            IconButton(onClick = onIndietro) {
                Icon(
                    painterResource(if (chiudi) R.drawable.ic_close else R.drawable.ic_arrow_back),
                    stringResource(if (chiudi) R.string.azione_chiudi else R.string.azione_indietro),
                    tint = Color.White,
                )
            }
        } else {
            Spacer(Modifier.width(12.dp))
            Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(56.dp))
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                titolo,
                style = TextStyle(fontFamily = TitleFont, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 32.sp),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            if (sottotitolo != null) {
                Text(sottotitolo, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.9f))
            }
        }
        azioni()
    }
}

/** Testata e sotto un elenco che scorre, largo al massimo quanto si legge bene su un tablet. */
/** Spazio in più in fondo agli elenchi mentre si vede un avviso con "Annulla", per non coprire l'ultimo pulsante. */
val LocalSpazioAvviso = compositionLocalOf { 0.dp }

@Composable
fun Schermata(
    testata: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    stato: LazyListState = rememberLazyListState(),
    /** Riga fissa sotto la testata, fuori dall'elenco: può arrivare a schermata già aperta. */
    avviso: @Composable () -> Unit = {},
    contenuto: LazyListScope.() -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column {
            testata()
            avviso()
            Box(contentAlignment = Alignment.TopCenter, modifier = modifier.fillMaxSize()) {
                LazyColumn(
                    state = stato,
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 16.dp,
                        bottom = 16.dp + LocalSpazioAvviso.current + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
                    content = contenuto,
                )
            }
        }
    }
}

/** Riquadro bianco senza ombra. */
@Composable
fun Riquadro(
    modifier: Modifier = Modifier,
    colore: Color = cardColor,
    contenuto: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(color = colore, contentColor = contenuto, shape = MaterialTheme.shapes.medium, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

/** Un testo con il suo pulsante a destra; con i caratteri molto grandi il pulsante va sotto. */
@Composable
fun ConPulsante(pulsante: @Composable () -> Unit, modifier: Modifier = Modifier, testo: @Composable ColumnScope.() -> Unit) {
    if (LocalDensity.current.fontScale > 1.3f) {
        Column(modifier, Arrangement.spacedBy(8.dp)) {
            Column(content = testo)
            pulsante()
        }
    } else {
        Row(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f), content = testo)
            pulsante()
        }
    }
}

/** Riga che apre un'altra pagina. */
@Composable
fun RigaApri(testo: String, onClick: () -> Unit, sotto: String? = null) {
    Surface(onClick = onClick, color = cardColor, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(testo, style = MaterialTheme.typography.titleMedium)
                if (sotto != null) {
                    Text(sotto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text("›", style = MaterialTheme.typography.titleLarge, modifier = Modifier.clearAndSetSemantics {})
        }
    }
}

/** Un nome con l'interruttore: si tocca tutta la riga. */
@Composable
fun RigaInterruttore(testo: String, acceso: Boolean, onCambia: (Boolean) -> Unit, sotto: String? = null) {
    Surface(color = cardColor, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .toggleable(acceso, role = Role.Switch, onValueChange = onCambia)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(testo, style = MaterialTheme.typography.titleMedium)
                if (sotto != null) {
                    Text(sotto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Switch(checked = acceso, onCheckedChange = null, modifier = Modifier.heightIn(min = 40.dp))
        }
    }
}

@Composable
fun TitoloSezione(testo: String) {
    Text(
        testo,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp).semantics { heading() },
    )
}

@Composable
fun Nota(testo: String, modifier: Modifier = Modifier) {
    Text(
        testo,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 4.dp),
    )
}

@Composable
fun PulsanteGrande(testo: String, onClick: () -> Unit, secondario: Boolean = false, enabled: Boolean = true) {
    val modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
    val testoStile = MaterialTheme.typography.titleMedium
    if (secondario) {
        FilledTonalButton(onClick, modifier, enabled) { Text(testo, style = testoStile) }
    } else {
        Button(onClick, modifier, enabled) { Text(testo, style = testoStile) }
    }
}

/** Domanda a risposta singola, con i pulsanti affiancati e larghi uguali. */
@Composable
fun <T> Scelta(opzioni: List<Pair<T, String>>, scelta: T?, onScelta: (T) -> Unit, modifier: Modifier = Modifier, errore: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup()) {
        for ((valore, testo) in opzioni) {
            val attiva = valore == scelta
            val colori = MaterialTheme.colorScheme
            val forma = MaterialTheme.shapes.small
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = 48.dp)
                    .clip(forma)
                    .background(if (attiva) colori.primary else colori.surfaceContainerHigh)
                    .then(if (errore) Modifier.border(1.5.dp, colori.error, forma) else Modifier)
                    .selectable(selected = attiva, role = Role.RadioButton) { onScelta(valore) }
                    .padding(horizontal = 6.dp, vertical = 8.dp),
            ) {
                Text(
                    testo,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (attiva) colori.onPrimary else colori.onSurface,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
