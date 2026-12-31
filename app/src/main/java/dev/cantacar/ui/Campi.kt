package dev.cantacar.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/**
 * Campo pieno e arrotondato, senza la linea sotto. [errore] ferma il modulo; [avviso] segnala in giallo
 * un valore insolito ma ammesso; [aiuto] si vede quando non c'è niente di più importante da dire.
 */
@Composable
fun CampoTesto(
    valore: String,
    onValore: (String) -> Unit,
    etichetta: String,
    modifier: Modifier = Modifier,
    errore: String? = null,
    avviso: String? = null,
    aiuto: String? = null,
    tastiera: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
    trasformazione: VisualTransformation = VisualTransformation.None,
    dentroRiquadro: Boolean = false,
    stile: TextStyle = LocalTextStyle.current,
) {
    val colori = MaterialTheme.colorScheme
    val forma = MaterialTheme.shapes.medium
    val sfondo = if (dentroRiquadro) colori.surfaceContainerHigh else cardColor
    val interazioni = remember { MutableInteractionSource() }
    val attivo by interazioni.collectIsFocusedAsState()
    val bordo = when {
        errore != null -> colori.error
        avviso != null -> Brand.Giallo
        attivo -> colori.primary
        else -> null
    }
    Column(modifier) {
        TextField(
            value = valore,
            onValueChange = onValore,
            label = { Text(etichetta) },
            singleLine = true,
            textStyle = stile,
            isError = errore != null,
            keyboardOptions = tastiera,
            visualTransformation = trasformazione,
            interactionSource = interazioni,
            shape = forma,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = sfondo,
                unfocusedContainerColor = sfondo,
                errorContainerColor = sfondo,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                errorIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .then(if (bordo != null) Modifier.border(2.dp, bordo, forma) else Modifier),
        )
        (errore ?: avviso ?: aiuto)?.let { TestoErrore(it, errore != null, Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp)) }
    }
}

@Composable
fun TestoErrore(testo: String, errore: Boolean = true, modifier: Modifier = Modifier) {
    Text(
        testo,
        style = MaterialTheme.typography.bodySmall,
        color = if (errore) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/** Solo cifre, con i punti delle migliaia a video se [migliaia]. */
@Composable
fun CampoNumero(
    valore: String,
    onValore: (String) -> Unit,
    etichetta: String,
    modifier: Modifier = Modifier,
    cifre: Int = 7,
    migliaia: Boolean = true,
    errore: String? = null,
    avviso: String? = null,
    aiuto: String? = null,
    dentroRiquadro: Boolean = false,
    stile: TextStyle = LocalTextStyle.current,
) = CampoTesto(
    valore = valore,
    onValore = { onValore(soloCifre(it).trimStart('0').ifEmpty { if ('0' in it) "0" else "" }.take(cifre)) },
    etichetta = etichetta,
    modifier = modifier,
    errore = errore,
    avviso = avviso,
    aiuto = aiuto,
    tastiera = tastieraNumeri,
    trasformazione = if (migliaia) PuntiMigliaia else VisualTransformation.None,
    dentroRiquadro = dentroRiquadro,
    stile = stile,
)

/** Una data scritta con la tastiera numerica: le barre compaiono da sole. */
@Composable
fun CampoData(
    valore: String,
    onValore: (String) -> Unit,
    etichetta: String,
    modifier: Modifier = Modifier,
    errore: String? = null,
    avviso: String? = null,
    aiuto: String? = null,
    dentroRiquadro: Boolean = false,
) = CampoTesto(
    valore = valore,
    onValore = { onValore(soloCifre(it).take(8)) },
    etichetta = etichetta,
    modifier = modifier,
    errore = errore,
    avviso = avviso,
    aiuto = aiuto,
    tastiera = tastieraNumeri,
    trasformazione = BarreData,
    dentroRiquadro = dentroRiquadro,
)

/** Le sigle del libretto: maiuscole, senza spazi né trattini. */
fun sigla(testo: String): String = testo.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }

val tastieraSigle = KeyboardOptions(
    capitalization = KeyboardCapitalization.Characters,
    autoCorrectEnabled = false,
    keyboardType = KeyboardType.Ascii,
    imeAction = ImeAction.Next,
)
private val tastieraNumeri = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next)

private fun soloCifre(testo: String) = testo.filter { it in '0'..'9' }
