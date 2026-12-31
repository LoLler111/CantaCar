package dev.cantacar.ui

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import dev.cantacar.BuildConfig
import dev.cantacar.CantaCarApp
import dev.cantacar.R
import dev.cantacar.app
import dev.cantacar.data.Copia
import dev.cantacar.data.Garage
import dev.cantacar.data.Problema
import dev.cantacar.data.Ripristino
import dev.cantacar.data.Sync
import dev.cantacar.data.archiviate
import dev.cantacar.data.attive
import dev.cantacar.data.cestino
import dev.cantacar.data.modificheDopo
import dev.cantacar.data.senzaCestino
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Copia, ripristino e sincronizzazione: ogni comando apre il selettore di file di Android. */
class AzioniDati(val salva: () -> Unit, val ripristina: () -> Unit, val creaFileSync: () -> Unit, val usaFileSync: () -> Unit)

private const val ZIP = "application/zip"

// Alcune app di archiviazione non riconoscono lo zip e lo indicano come file generico.
private val APRIBILI = arrayOf(ZIP, "application/x-zip-compressed", "application/octet-stream")

/**
 * Registra i selettori di file. Il lavoro gira nello scope dell'app: finisce anche se lo schermo ruota o
 * si cambia pagina.
 */
@Composable
fun rememberAzioniDati(): AzioniDati {
    val app = LocalContext.current.app
    val salva = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ZIP)) { uri ->
        if (uri != null) app.conMessaggio { if (app.copie.salva(uri)) R.string.copia_salvata else R.string.copia_non_salvata }
    }
    val ripristina = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            app.conMessaggio {
                val copia = app.copie.leggi(uri)
                if (copia == null) R.string.copia_non_valida else R.string.copia_vuota.takeIf { copia.vuota }
            }
        }
    }
    val attiva = { uri: android.net.Uri? ->
        if (uri != null) {
            app.conMessaggio {
                when (app.sync.attiva(uri)) {
                    Sync.Attivazione.OK -> {
                        app.avvisi.proponi()
                        R.string.sync_attivata
                    }
                    Sync.Attivazione.PIU_TARDI -> R.string.sync_non_raggiungibile
                    Sync.Attivazione.NON_VALIDO -> R.string.sync_non_valido
                    Sync.Attivazione.APP_VECCHIA -> R.string.sync_app_vecchia
                    Sync.Attivazione.SENZA_PERMESSO -> R.string.sync_senza_permesso
                }
            }
        }
    }
    val crea = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ZIP), attiva)
    val usa = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), attiva)
    fun <T> ActivityResultLauncher<T>.apri(input: T) {
        app.scegliendoFile = true
        try {
            launch(input)
        } catch (_: ActivityNotFoundException) {
            // Raro: l'app «File» del telefono è disattivata.
            app.scegliendoFile = false
            Toast.makeText(app, R.string.copia_nessun_selettore, Toast.LENGTH_LONG).show()
        }
    }
    return AzioniDati(
        salva = { salva.apri(app.getString(R.string.copia_nome_file, LocalDate.now().toString())) },
        ripristina = { ripristina.apri(APRIBILI) },
        creaFileSync = { crea.apri(app.getString(R.string.sync_nome_file)) },
        usaFileSync = { usa.apri(APRIBILI) },
    )
}

private fun CantaCarApp.conMessaggio(azione: suspend () -> Int?) {
    appScope.launch(Dispatchers.Main) { azione()?.let { Toast.makeText(this@conMessaggio, it, Toast.LENGTH_LONG).show() } }
}

/**
 * Riga in cima alla casa: invita a salvare una copia se ci sono modifiche non salvate. Con la
 * sincronizzazione attiva non compare, a meno che non si sia fermata.
 */
@Composable
fun RigaCopia(garage: Garage, azioni: AzioniDati, onImpostazioni: () -> Unit) {
    val app = LocalContext.current.app
    val sync by app.sync.stato.collectAsState()
    val salvatoFino by app.copie.salvatoFino.collectAsState()
    val invito by app.copie.invito.collectAsState()
    if (garage.attive.isEmpty() && garage.archiviate.isEmpty()) return
    val modifiche = garage.modificheDopo(salvatoFino)
    if (modifiche == 0 || invito <= salvatoFino) return
    if (sync.attiva) {
        if (sync.ferma(System.currentTimeMillis())) {
            RigaProposta(stringResource(R.string.sync_ferma), stringResource(R.string.sync_ferma_sotto), onImpostazioni, app.copie::chiudiInvito)
        }
        return
    }
    RigaProposta(
        stringResource(R.string.copia_salva), testoModifiche(modifiche, salvatoFino), onImpostazioni, app.copie::chiudiInvito,
        stringResource(R.string.azione_salva), azioni.salva,
    )
}

/** Senza rete per qualche giorno è normale; un file sbagliato o di un'app più nuova invece non si risolve da solo. */
internal fun Sync.Stato.ferma(adesso: Long): Boolean = when (problema) {
    null -> false
    Problema.NON_RAGGIUNGIBILE -> adesso - ultima > 3L * 24 * 60 * 60 * 1000
    Problema.NON_VALIDO, Problema.APP_VECCHIA -> true
}

@Composable
private fun testoModifiche(modifiche: Int, salvatoFino: Long): String = when {
    modifiche == 0 -> stringResource(R.string.copia_a_posto)
    salvatoFino == 0L -> stringResource(R.string.copia_mai)
    else -> pluralStringResource(R.plurals.copia_modifiche, modifiche, modifiche)
}

/** Una riga in cima alla casa che propone qualcosa e si può chiudere. */
@Composable
fun RigaProposta(titolo: String, sotto: String, onClick: (() -> Unit)?, onChiudi: () -> Unit, pulsante: String? = null, onPulsante: () -> Unit = {}) {
    Surface(
        onClick = onClick ?: onPulsante,
        color = cardColor,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            ConPulsante(
                pulsante = { if (pulsante != null) FilledTonalButton(onPulsante) { Text(pulsante) } },
                modifier = Modifier.weight(1f),
            ) {
                Text(titolo, style = MaterialTheme.typography.titleMedium)
                Text(sotto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onChiudi) {
                Icon(
                    painterResource(R.drawable.ic_close), stringResource(R.string.azione_chiudi),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
fun ImpostazioniScreen(
    garage: Garage,
    azioni: AzioniDati,
    onAvvisi: (Boolean, Boolean) -> Unit,
    onIndietro: () -> Unit,
    onArchivio: () -> Unit,
) {
    val app = LocalContext.current.app
    val sync by app.sync.stato.collectAsState()
    val salvatoFino by app.copie.salvatoFino.collectAsState()
    var mostraSync by rememberSaveable { mutableStateOf(false) }
    val haAuto = garage.attive.isNotEmpty() || garage.archiviate.isNotEmpty()
    Schermata(testata = { Testata(stringResource(R.string.impostazioni), onIndietro = onIndietro) }) {
        item { SezioneAvvisi(onAvvisi) }
        item { TitoloSezione(stringResource(R.string.dati_sezione)) }
        if (haAuto) {
            item {
                val stato = if (sync.attiva) stringResource(R.string.copia_dove) else testoModifiche(garage.modificheDopo(salvatoFino), salvatoFino)
                RigaApri(stringResource(R.string.copia_salva), azioni.salva, stato)
            }
        }
        item { RigaApri(stringResource(R.string.copia_ripristina), azioni.ripristina, stringResource(R.string.copia_ripristina_sotto)) }
        item { RigaApri(stringResource(R.string.sync_titolo), { mostraSync = true }, riassunto(sync)) }
        if (garage.archiviate.isNotEmpty() || garage.cestino.isNotEmpty()) {
            item { RigaApri(stringResource(R.string.azione_archivio), onArchivio) }
        }
        item { TitoloSezione(stringResource(R.string.info_sezione)) }
        item { Nota(stringResource(R.string.info_versione, BuildConfig.VERSION_NAME)) }
        item { Nota(stringResource(R.string.avvertenza_piano)) }
    }
    if (mostraSync) DialogoSync(sync, azioni) { mostraSync = false }
}

@Composable
private fun riassunto(s: Sync.Stato): String = when {
    !s.attiva -> stringResource(R.string.sync_spenta)
    s.inCorso -> stringResource(R.string.sync_in_corso)
    s.problema != null -> stringResource(testo(s.problema))
    s.ultima > 0 -> stringResource(R.string.sync_ultima, quantoFa(s.ultima))
    else -> stringResource(R.string.sync_mai)
}

private fun testo(problema: Problema): Int = when (problema) {
    Problema.NON_RAGGIUNGIBILE -> R.string.sync_non_raggiungibile
    Problema.NON_VALIDO -> R.string.sync_non_valido
    Problema.APP_VECCHIA -> R.string.sync_app_vecchia
}

@Composable
private fun DialogoSync(s: Sync.Stato, azioni: AzioniDati, onChiudi: () -> Unit) {
    val app = LocalContext.current.app
    AlertDialog(
        onDismissRequest = onChiudi,
        title = { Text(stringResource(if (s.attiva) R.string.sync_titolo_attiva else R.string.sync_titolo_spenta)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                if (s.attiva) {
                    s.file?.let { Text(stringResource(R.string.sync_file, it)) }
                    Text(riassunto(s), color = if (s.problema != null && !s.inCorso) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                } else {
                    Text(stringResource(R.string.sync_spiega))
                }
                Text(stringResource(R.string.sync_nota), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (s.attiva) {
                    TextButton(
                        { app.conMessaggio { app.sync.ora()?.let(::testo) ?: R.string.sync_fatta } },
                        enabled = !s.inCorso,
                    ) { Text(stringResource(R.string.sync_ora)) }
                    TextButton({
                        onChiudi()
                        app.conMessaggio {
                            app.sync.disattiva()
                            R.string.sync_disattivata
                        }
                    }) { Text(stringResource(R.string.sync_disattiva)) }
                } else {
                    TextButton({
                        onChiudi()
                        azioni.creaFileSync()
                    }) { Text(stringResource(R.string.sync_crea)) }
                    TextButton({
                        onChiudi()
                        azioni.usaFileSync()
                    }) { Text(stringResource(R.string.sync_usa)) }
                }
                TextButton(onChiudi) { Text(stringResource(R.string.azione_chiudi)) }
            }
        },
    )
}

/** Dopo aver letto una copia: cosa contiene e come rimetterla. */
@Composable
fun DialogoRipristino(garage: Garage) {
    val app = LocalContext.current.app
    val pronta by app.copie.daRipristinare.collectAsState()
    val sync by app.sync.stato.collectAsState()
    val copia = pronta ?: return
    val vuoto = garage.auto.isEmpty()
    AlertDialog(
        onDismissRequest = { app.copie.daRipristinare.value = null },
        title = { Text(stringResource(R.string.ripristino_titolo)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Text(contenuto(copia))
                if (copia.piuNuova) Text(stringResource(R.string.ripristino_piu_nuova), color = MaterialTheme.colorScheme.error)
                if (copia.perdite > 0) Text(stringResource(R.string.ripristino_perdite), color = MaterialTheme.colorScheme.error)
                if (!vuoto) Text(stringResource(R.string.ripristino_scelta))
                if (!vuoto && sync.attiva) Text(stringResource(R.string.ripristino_sync))
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton({ app.ripristina(copia, Ripristino.AGGIUNGI) }) {
                    Text(stringResource(if (vuoto) R.string.ripristino_conferma else R.string.ripristino_aggiungi))
                }
                if (!vuoto) {
                    TextButton({ app.ripristina(copia, Ripristino.SOSTITUISCI) }) { Text(stringResource(R.string.ripristino_sostituisci)) }
                }
                TextButton({ app.copie.daRipristinare.value = null }) { Text(stringResource(R.string.azione_annulla)) }
            }
        },
    )
}

private fun CantaCarApp.ripristina(copia: Copia.Contenuto, modo: Ripristino) = conMessaggio {
    try {
        avvisi.proponi()
        if (copie.ripristina(copia, modo)) R.string.ripristino_fatto else R.string.ripristino_niente
    } catch (_: IOException) {
        R.string.errore_salvataggio
    }
}

@Composable
private fun contenuto(copia: Copia.Contenuto): String {
    val nomi = copia.garage.senzaCestino().auto.joinToString(", ") { it.nome }
    val giorno = copia.salvataIl?.let { data("d MMMM yyyy", it) } ?: return stringResource(R.string.ripristino_contiene, nomi)
    return stringResource(R.string.ripristino_contiene_del, giorno, nomi)
}

/** "adesso", "5 minuti fa", "2 ore fa", poi la data. */
@Composable
private fun quantoFa(istante: Long): String {
    val minuti = ((System.currentTimeMillis() - istante).coerceAtLeast(0L) / 60_000L).toInt()
    return when {
        minuti < 1 -> stringResource(R.string.sync_adesso)
        minuti < 60 -> pluralStringResource(R.plurals.sync_minuti, minuti, minuti)
        minuti < 24 * 60 -> pluralStringResource(R.plurals.sync_ore, minuti / 60, minuti / 60)
        else -> data("d MMMM, HH:mm", istante)
    }
}

private fun data(formato: String, istante: Long): String =
    DateTimeFormatter.ofPattern(formato, Locale.ITALIAN).format(Instant.ofEpochMilli(istante).atZone(ZoneId.systemDefault()))
