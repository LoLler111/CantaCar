package dev.cantacar.ui.modulo

import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.cantacar.R
import dev.cantacar.app
import dev.cantacar.calcolo.Lavoro
import dev.cantacar.calcolo.chiave
import dev.cantacar.data.Cambio
import dev.cantacar.data.Carburante
import dev.cantacar.data.Voce
import dev.cantacar.modulo.DalLibretto
import dev.cantacar.modulo.DallaFattura
import dev.cantacar.modulo.Gas
import dev.cantacar.modulo.ModuloAuto
import dev.cantacar.modulo.ModuloIntervento
import dev.cantacar.ocr.DatiFattura
import dev.cantacar.ocr.DatiLibretto
import dev.cantacar.ocr.Dato
import dev.cantacar.ocr.DatoFattura
import dev.cantacar.ocr.Foto
import dev.cantacar.ocr.Lettore.Motivo
import dev.cantacar.ocr.Lettore.Stato
import dev.cantacar.ocr.QuadroActivity
import dev.cantacar.ocr.ScattoActivity
import dev.cantacar.ui.Formati
import dev.cantacar.ui.Riquadro
import dev.cantacar.ui.TestoErrore
import dev.cantacar.ui.nome

internal val DalLibrettoSaver = listSaver<DalLibretto, String>(save = { it.salva() }, restore = { DalLibretto.leggi(it) })
internal val DallaFatturaSaver = listSaver<DallaFattura, String>(save = { it.salva() }, restore = { DallaFattura.leggi(it) })

/** Da dove prendere la foto. [fotocamera] manca sui dispositivi che non ce l'hanno, [pdf] se non ha senso. */
internal class FonteFoto(val fotocamera: (() -> Unit)?, val galleria: () -> Unit, val pdf: (() -> Unit)?)

@Composable
internal fun rememberFonteFoto(cosa: ScattoActivity.Soggetto, pdf: Boolean = false, onFoto: (Foto) -> Unit): FonteFoto {
    val app = LocalContext.current.app
    val fotocamera = rememberLauncherForActivityResult(ScattoActivity.Contratto()) { fatta ->
        val scatto = app.scatto
        app.scatto = null
        if (fatta && scatto != null) onFoto(scatto)
    }
    // Il selettore di Android mostra solo la foto scelta: nessun permesso sulla galleria.
    val galleria = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onFoto(Foto.Galleria(uri))
    }
    val documento = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onFoto(Foto.Pdf(uri))
    }
    fun <T> ActivityResultLauncher<T>.apri(input: T) {
        app.scegliendoFile = true
        try {
            launch(input)
        } catch (_: ActivityNotFoundException) {
            app.scegliendoFile = false
            Toast.makeText(app, R.string.scansione_nessuna_galleria, Toast.LENGTH_LONG).show()
        }
    }
    val ceFotocamera = remember { app.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    return FonteFoto(
        fotocamera = if (ceFotocamera) ({ fotocamera.apri(cosa) }) else null,
        galleria = { galleria.apri(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        pdf = if (pdf) ({ documento.apri(arrayOf("application/pdf")) }) else null,
    )
}

/** Apre la lettura dei km dal quadro strumenti. `null` sui dispositivi senza fotocamera. */
@Composable
internal fun rememberQuadro(onLetto: (Int) -> Unit): ((QuadroActivity.Contratto.Auto) -> Unit)? {
    val app = LocalContext.current.app
    val quadro = rememberLauncherForActivityResult(QuadroActivity.Contratto()) { km -> km?.let(onLetto) }
    val ceFotocamera = remember { app.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    return if (!ceFotocamera) null else { auto ->
        app.scegliendoFile = true
        quadro.launch(auto)
    }
}

/** In cima al modulo: scansiona, a che punto è la lettura, cosa ha trovato. */
@Composable
internal fun RiquadroLibretto(stato: Stato<DatiLibretto>, dal: DalLibretto, modulo: ModuloAuto, fonte: FonteFoto, onAnnulla: () -> Unit) {
    val fatto = dal.letti.isNotEmpty()
    Riquadro {
        Text(
            stringResource(
                when {
                    stato is Stato.Leggo -> if (stato.capovolta) R.string.scansione_riprovo else R.string.scansione_leggo
                    fatto -> R.string.scansione_fatta
                    else -> R.string.scansione_titolo
                },
            ),
            style = MaterialTheme.typography.titleMedium,
        )
        if (stato is Stato.Leggo) {
            LinearProgressIndicator(progress = { stato.percento / 100f }, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp))
            TextButton(onClick = onAnnulla) { Text(stringResource(R.string.azione_annulla)) }
            return@Riquadro
        }
        Text(
            if (fatto) riassunto(dal, modulo) else stringResource(R.string.scansione_testo),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (stato is Stato.Fallito) {
            TestoErrore(
                stringResource(
                    when (stato.motivo) {
                        Motivo.FOTO_NON_APERTA -> R.string.scansione_non_aperta
                        Motivo.POCO_LEGGIBILE -> R.string.scansione_poco_leggibile
                    },
                ),
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Pulsanti(fonte, fatto)
    }
}

/**
 * In cima a «Lavoro fatto». Finché non serve è un pulsante solo: quasi sempre un lavoro si segna senza fattura.
 */
@Composable
internal fun RiquadroFattura(
    stato: Stato<DatiFattura>,
    dalla: DallaFattura,
    modulo: ModuloIntervento,
    lavori: List<Voce>,
    aperto: Boolean,
    fonte: FonteFoto,
    onApri: () -> Unit,
    onAnnulla: () -> Unit,
) {
    val fermo = stato is Stato.Fermo || stato is Stato.Letto
    if (!aperto && !dalla.fatta && fermo) {
        FilledTonalButton(onApri, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.fattura_apri), textAlign = TextAlign.Center) }
        return
    }
    val res = LocalResources.current
    Riquadro {
        Text(
            stringResource(
                when {
                    stato is Stato.Leggo -> if (stato.capovolta) R.string.scansione_riprovo else R.string.fattura_leggo
                    dalla.fatta -> R.string.fattura_fatta
                    else -> R.string.fattura_titolo
                },
            ),
            style = MaterialTheme.typography.titleMedium,
        )
        if (stato is Stato.Leggo) {
            LinearProgressIndicator(progress = { stato.percento / 100f }, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp))
            TextButton(onClick = onAnnulla) { Text(stringResource(R.string.azione_annulla)) }
            return@Riquadro
        }
        val righe = if (!dalla.fatta) listOf(stringResource(R.string.fattura_testo)) else buildList {
            val riconosciuti = lavori.filter { it.chiave in dalla.lavori }.map { res.nome(it) }
            add(if (riconosciuti.isEmpty()) stringResource(R.string.fattura_nessun_lavoro) else stringResource(R.string.fattura_lavori, riconosciuti.joinToString(", ")))
            val altri = dalla.nonSeguiti.mapNotNull { Lavoro.di(it) }.map { stringResource(it.nome) }
            if (altri.isNotEmpty()) add(stringResource(R.string.fattura_non_seguiti, altri.joinToString(", ")))
            val mancanti = dalla.mancanti(modulo).map { stringResource(it.nome) }
            if (mancanti.isNotEmpty()) add(stringResource(R.string.fattura_mancano, mancanti.joinToString(", ")))
            add(stringResource(R.string.fattura_controlla))
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (riga in righe) Text(riga, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            dalla.altraTarga?.let { TestoErrore(stringResource(R.string.fattura_altra_targa, it)) }
            if (stato is Stato.Fallito) {
                TestoErrore(
                    stringResource(
                        when (stato.motivo) {
                            Motivo.FOTO_NON_APERTA -> R.string.fattura_non_aperta
                            Motivo.POCO_LEGGIBILE -> R.string.fattura_poco_leggibile
                        },
                    ),
                )
            }
        }
        Pulsanti(fonte, dalla.fatta)
    }
}

@Composable
private fun Pulsanti(fonte: FonteFoto, fatto: Boolean) {
    @Composable
    fun fotocamera(modifier: Modifier) {
        val apri = fonte.fotocamera ?: return
        val testo = stringResource(if (fatto) R.string.scansione_altra_foto else R.string.scansione_fotocamera)
        val forma = modifier.heightIn(min = 48.dp)
        if (fatto) {
            FilledTonalButton(apri, forma) { Text(testo, textAlign = TextAlign.Center) }
        } else {
            Button(apri, forma) { Text(testo, textAlign = TextAlign.Center) }
        }
    }

    @Composable
    fun galleria(modifier: Modifier) {
        FilledTonalButton(fonte.galleria, modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.scansione_galleria), textAlign = TextAlign.Center)
        }
    }

    @Composable
    fun pdf(modifier: Modifier) {
        FilledTonalButton(fonte.pdf ?: return, modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.fattura_pdf)) }
    }
    if (LocalDensity.current.fontScale > 1.3f) {
        Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
            fotocamera(Modifier.fillMaxWidth())
            galleria(Modifier.fillMaxWidth())
            pdf(Modifier.fillMaxWidth())
        }
    } else if (fonte.pdf != null) {
        // In tre su una riga «Fotocamera» andrebbe a capo.
        Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
            fotocamera(Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                galleria(Modifier.weight(1f))
                pdf(Modifier.weight(1f))
            }
        }
    } else {
        Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
            fotocamera(Modifier.weight(1f))
            galleria(Modifier.weight(1f))
        }
    }
}

@Composable
private fun riassunto(dal: DalLibretto, modulo: ModuloAuto): String {
    val mancanti = dal.mancanti(modulo).map { stringResource(it.nome) }
    val controlla = stringResource(R.string.scansione_controlla)
    return if (mancanti.isEmpty()) controlla else controlla + " " + stringResource(R.string.scansione_mancano, mancanti.joinToString(", "))
}

/** Cosa dire sotto un campo letto dal libretto: un dubbio, oppure un valore diverso da quello scritto. */
@Composable
internal fun avviso(dal: DalLibretto, dato: Dato, modulo: ModuloAuto): String? = when (val a = dal.avviso(dato, modulo)) {
    null -> null
    DalLibretto.Avviso.Dubbio -> stringResource(R.string.scansione_dubbio)
    is DalLibretto.Avviso.Diverso -> stringResource(R.string.scansione_diverso, aVideo(dato, a.valore))
}

@Composable
private fun aVideo(dato: Dato, valore: String): String = when (dato) {
    Dato.IMMATRICOLAZIONE -> valore.replace(Regex("(..)(..)(....)"), "$1/$2/$3")
    Dato.CARBURANTE -> Carburante.entries.firstOrNull { it.codice == valore }?.let { stringResource(it.nome) } ?: valore
    Dato.GAS -> stringResource(if (valore == Gas.GPL.name) R.string.gas_gpl else R.string.gas_metano)
    Dato.CAMBIO -> stringResource(if (valore == Cambio.MANUALE.codice) R.string.cambio_manuale else R.string.cambio_automatico)
    else -> valore
}

private val Dato.nome: Int
    get() = when (this) {
        Dato.TARGA -> R.string.campo_targa
        Dato.IMMATRICOLAZIONE -> R.string.campo_immatricolazione
        Dato.MARCA -> R.string.campo_marca
        Dato.MODELLO -> R.string.campo_modello
        Dato.TELAIO -> R.string.campo_telaio
        Dato.CILINDRATA -> R.string.campo_cilindrata
        Dato.POTENZA -> R.string.campo_potenza
        Dato.CARBURANTE -> R.string.campo_carburante
        Dato.GAS -> R.string.gas_gpl
        Dato.MOTORE -> R.string.campo_motore
        Dato.CAMBIO -> R.string.campo_cambio
    }

/** Cosa dire sotto un campo letto dalla fattura. */
@Composable
internal fun avviso(dalla: DallaFattura, dato: DatoFattura, modulo: ModuloIntervento): String? = when (val a = dalla.avviso(dato, modulo)) {
    null -> null
    DallaFattura.Avviso.Dubbio -> stringResource(R.string.scansione_dubbio)
    is DallaFattura.Avviso.Diverso -> stringResource(
        R.string.fattura_diverso,
        when (dato) {
            DatoFattura.DATA -> a.valore.replace(Regex("(..)(..)(....)"), "$1/$2/$3")
            DatoFattura.KM -> a.valore.toIntOrNull()?.let(Formati::km) ?: a.valore
            DatoFattura.COSTO, DatoFattura.OFFICINA -> a.valore
        },
    )
}

private val DatoFattura.nome: Int
    get() = when (this) {
        DatoFattura.DATA -> R.string.fattura_dato_data
        DatoFattura.KM -> R.string.fattura_dato_km
        DatoFattura.COSTO -> R.string.fattura_dato_totale
        DatoFattura.OFFICINA -> R.string.fattura_dato_officina
    }
