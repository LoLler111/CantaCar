package dev.cantacar.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cantacar.R
import dev.cantacar.data.Auto
import dev.cantacar.data.Garage

/**
 * Elenco delle auto. Nella fase 1 mostra solo nome e km; scadenze e inserimento arrivano con la fase 3.
 *
 * @param garage `null` finché i dati non sono stati letti.
 * @param onAggiungiProva solo nelle build di debug.
 */
@Composable
fun GarageScreen(garage: Garage?, onAggiungiProva: (() -> Unit)?) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column {
            Header()
            if (garage == null) return@Column
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 16.dp,
                    bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (garage.auto.isEmpty()) item { Vuoto() }
                items(garage.auto, key = { it.id }) { auto -> RigaAuto(auto, garage.ultimaLettura(auto.id)?.km) }
                if (onAggiungiProva != null) {
                    item {
                        FilledTonalButton(onClick = onAggiungiProva, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.debug_add_car))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .background(headerColor)
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
    ) {
        Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(68.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            text = stringResource(R.string.app_name),
            style = TextStyle(fontFamily = TitleFont, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 38.sp),
            color = Color.White,
        )
    }
}

@Composable
private fun RigaAuto(auto: Auto, km: Int?) {
    Surface(color = cardColor, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(auto.nome, style = MaterialTheme.typography.titleLarge)
            if (km != null) {
                Text(
                    stringResource(R.string.km, km),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Vuoto() {
    Column(Modifier.padding(horizontal = 4.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.garage_empty_title), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.garage_empty_text),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
