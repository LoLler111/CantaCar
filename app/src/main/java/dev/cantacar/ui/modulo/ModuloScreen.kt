package dev.cantacar.ui.modulo

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.cantacar.R
import dev.cantacar.app
import dev.cantacar.calcolo.Lavoro
import dev.cantacar.data.Cambio
import dev.cantacar.data.Carburante
import dev.cantacar.modulo.Campo
import dev.cantacar.modulo.DalLibretto
import dev.cantacar.modulo.Errore
import dev.cantacar.modulo.Gas
import dev.cantacar.modulo.ModuloAuto
import dev.cantacar.modulo.Passo
import dev.cantacar.modulo.Risposta
import dev.cantacar.modulo.UltimaVolta
import dev.cantacar.modulo.compila
import dev.cantacar.ocr.Dato
import dev.cantacar.ocr.DocumentoLibretto
import dev.cantacar.ocr.Lettore
import dev.cantacar.ocr.ScattoActivity
import dev.cantacar.ui.Brand
import dev.cantacar.ui.CampoData
import dev.cantacar.ui.CampoNumero
import dev.cantacar.ui.CampoTesto
import dev.cantacar.ui.Nota
import dev.cantacar.ui.PulsanteGrande
import dev.cantacar.ui.Riquadro
import dev.cantacar.ui.Scelta
import dev.cantacar.ui.Schermata
import dev.cantacar.ui.Testata
import dev.cantacar.ui.TestoErrore
import dev.cantacar.ui.TitoloSezione
import dev.cantacar.ui.dataEKm
import dev.cantacar.ui.minuscolo
import dev.cantacar.ui.nome
import dev.cantacar.ui.sigla
import dev.cantacar.ui.tastieraSigle
import kotlinx.coroutines.launch
import java.time.LocalDate

private val ModuloSaver = listSaver<ModuloAuto, String>(save = { it.salva() }, restore = { ModuloAuto.leggi(it) })

/**
 * Aggiunge un'auto in tre passi oppure ne modifica i dati (due passi: gli ultimi lavori sono storico).
 *
 * @param iniziale il modulo compilato dell'auto da modificare, `null` se è nuova.
 * @param kmAttuali l'ultima lettura dell'auto da modificare.
 */
@Composable
fun ModuloScreen(
    iniziale: ModuloAuto?,
    kmAttuali: Int?,
    oggi: LocalDate,
    salvataggio: Boolean,
    onSalva: (ModuloAuto) -> Unit,
    onChiudi: () -> Unit,
) {
    val nuova = iniziale == null
    val passi = if (nuova) Passo.entries else listOf(Passo.DATI, Passo.USO)
    val partenza = remember { iniziale ?: ModuloAuto() }
    var modulo by rememberSaveable(stateSaver = ModuloSaver) { mutableStateOf(partenza) }
    var indice by rememberSaveable { mutableStateOf(0) }
    var mostraErrori by rememberSaveable { mutableStateOf(false) }
    var confermaUscita by rememberSaveable { mutableStateOf(false) }
    var dal by rememberSaveable(stateSaver = DalLibrettoSaver) { mutableStateOf(DalLibretto()) }
    val lettore = LocalContext.current.app.libretto
    // Un modulo appena aperto non eredita la lettura di un altro; dopo una rotazione invece continua.
    rememberSaveable { lettore.annulla(); true }
    val lettura by lettore.stato.collectAsState()
    val fonte = rememberFonteFoto(ScattoActivity.Soggetto.LIBRETTO) { lettore.leggi(it, DocumentoLibretto) }
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    // Uno stato per passo: ogni passo si apre dall'inizio.
    val elenco = passi.map { rememberLazyListState() }[indice]
    val passo = passi[indice]
    val lavori = remember(modulo.copy(lavori = emptyMap()), passo) {
        if (passo == Passo.LAVORI) modulo.lavoriDaChiedere(oggi) else emptyList()
    }
    val errori = modulo.errori(passo, oggi, kmAttuali)
    val conErrori = errori.isNotEmpty() || lavori.any { modulo.errore(it, oggi) != null }

    fun vai(a: Int) {
        focus.clearFocus()
        mostraErrori = false
        indice = a
    }

    fun esci() {
        lettore.annulla()
        onChiudi()
    }

    fun indietro() {
        if (indice > 0) vai(indice - 1) else if (modulo != partenza) confermaUscita = true else esci()
    }

    fun avanti() {
        if (conErrori) {
            mostraErrori = true
            focus.clearFocus()
            // Il pulsante sta in fondo: si porta in vista il primo campo da correggere.
            val primo = errori.keys.minOfOrNull { posizione(it, modulo, nuova) }
                ?: (1 + lavori.indexOfFirst { modulo.errore(it, oggi) != null })
            scope.launch { elenco.animateScrollToItem(primo) }
        } else if (indice < passi.lastIndex) {
            vai(indice + 1)
        } else {
            onSalva(modulo)
        }
    }

    LaunchedEffect(lettura) {
        val letto = lettura as? Lettore.Stato.Letto ?: return@LaunchedEffect
        modulo.compila(letto.dati, dal).let { (m, d) ->
            modulo = m
            dal = d
        }
        lettore.preso()
    }

    BackHandler { indietro() }
    if (confermaUscita) ConfermaUscita(onEsci = ::esci, onResta = { confermaUscita = false })

    val titolo = when (passo) {
        Passo.DATI -> if (nuova) R.string.modulo_nuova else R.string.azione_modifica_dati
        Passo.USO -> R.string.modulo_uso
        Passo.LAVORI -> R.string.modulo_lavori
    }
    Schermata(
        testata = {
            Testata(
                stringResource(titolo),
                stringResource(R.string.modulo_passo, indice + 1, passi.size),
                onIndietro = ::indietro,
                chiudi = indice == 0,
            )
        },
        modifier = Modifier.imePadding(),
        stato = elenco,
    ) {
        val visibili = if (mostraErrori) errori else emptyMap()
        when (passo) {
            Passo.DATI -> {
                item(key = "libretto") { RiquadroLibretto(lettura, dal, modulo, fonte, lettore::annulla) }
                dati(modulo, visibili, nuova, dal) { modulo = it }
            }
            Passo.USO -> uso(modulo, visibili, dal) { modulo = it }
            Passo.LAVORI -> lavori(modulo, lavori, oggi, mostraErrori) { modulo = it }
        }
        item(key = "avanti") {
            if (mostraErrori && conErrori) TestoErrore(stringResource(R.string.modulo_controlla), modifier = Modifier.padding(4.dp))
            PulsanteGrande(
                stringResource(
                    when {
                        indice < passi.lastIndex -> R.string.azione_avanti
                        nuova -> R.string.modulo_crea_piano
                        else -> R.string.azione_salva
                    },
                ),
                onClick = ::avanti,
                enabled = !salvataggio && lettura !is Lettore.Stato.Leggo,
            )
        }
    }
}

/** A che punto dell'elenco sta un campo: segue l'ordine di [dati], [uso] e [impianto]. */
private fun posizione(campo: Campo, m: ModuloAuto, nuova: Boolean): Int {
    // Dopo la domanda sul gas: quando, poi collaudo, km e nota se montato dopo, poi le bombole.
    val finoAlMontaggio = if (m.gasDiFabbrica == false) 5 else 2
    return when (campo) {
        Campo.GAS -> 0
        // Prima del nome c'è il riquadro del libretto.
        Campo.NOME, Campo.GAS_QUANDO -> 1
        Campo.CARBURANTE, Campo.GAS_DATA -> 2
        Campo.KM, Campo.GAS_KM -> 3
        Campo.IMMATRICOLAZIONE -> if (nuova) 6 else 5
        Campo.BOMBOLE -> finoAlMontaggio
        Campo.GOMME -> when {
            !m.chiediGas -> 0
            m.gas == null || m.gas == Gas.NO -> 1
            else -> finoAlMontaggio + if (m.gas == Gas.METANO) 1 else 0
        }
    }
}

@Composable
internal fun ConfermaUscita(onEsci: () -> Unit, onResta: () -> Unit) {
    AlertDialog(
        onDismissRequest = onResta,
        title = { Text(stringResource(R.string.modulo_annulla_titolo)) },
        text = { Text(stringResource(R.string.modulo_annulla_testo)) },
        confirmButton = { TextButton(onClick = onResta) { Text(stringResource(R.string.modulo_annulla_no)) } },
        dismissButton = { TextButton(onClick = onEsci) { Text(stringResource(R.string.modulo_annulla_si)) } },
    )
}

@Composable
internal fun testo(errore: Errore?): String? = errore?.let {
    stringResource(
        when (it) {
            Errore.OBBLIGATORIO -> R.string.errore_obbligatorio
            Errore.SCEGLI -> R.string.errore_scegli
            Errore.DATA_NON_VALIDA -> R.string.errore_data_non_valida
            Errore.DATA_FUTURA -> R.string.errore_data_futura
            Errore.PRIMA_DELL_IMMATRICOLAZIONE -> R.string.errore_prima_immatricolazione
            Errore.PIU_DEI_KM_ATTUALI -> R.string.errore_piu_km
            Errore.SERVE_DATA_O_KM -> R.string.errore_data_o_km
            Errore.SERVE_UN_LAVORO -> R.string.errore_un_lavoro
            Errore.COSTO_NON_VALIDO -> R.string.errore_costo
            Errore.SERVE_UN_INTERVALLO -> R.string.errore_intervallo
        },
    )
}

/** Una domanda con la sua spiegazione e le risposte affiancate. */
@Composable
private fun <T> Domanda(
    titolo: String,
    opzioni: List<Pair<T, String>>,
    scelta: T?,
    onScelta: (T) -> Unit,
    aiuto: String? = null,
    errore: String? = null,
    avviso: String? = null,
) {
    Riquadro(if (avviso != null) Modifier.border(2.dp, Brand.Giallo, MaterialTheme.shapes.medium) else Modifier) {
        Text(titolo, style = MaterialTheme.typography.titleMedium)
        if (aiuto != null) {
            Text(aiuto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // Al massimo tre risposte per riga, due con i caratteri grandi: le parole non si spezzano.
        val perRiga = if (LocalDensity.current.fontScale > 1.3f) 2 else 3
        for (riga in opzioni.chunked(perRiga)) Scelta(riga, scelta, onScelta, Modifier.padding(top = 6.dp), errore != null)
        (errore ?: avviso)?.let { TestoErrore(it, errore != null) }
    }
}

private fun LazyListScope.dati(
    m: ModuloAuto,
    errori: Map<Campo, Errore>,
    nuova: Boolean,
    dal: DalLibretto,
    cambia: (ModuloAuto) -> Unit,
) {
    item(key = "nome") {
        CampoTesto(
            m.nome, { cambia(m.copy(nome = it.take(40))) }, stringResource(R.string.campo_nome),
            errore = testo(errori[Campo.NOME]), aiuto = stringResource(R.string.campo_nome_aiuto),
        )
    }
    item(key = "carburante") {
        Domanda(
            stringResource(R.string.campo_carburante),
            Carburante.entries.map { it to stringResource(it.nome) },
            m.carburante,
            { cambia(m.copy(carburante = it)) },
            aiuto = stringResource(R.string.campo_carburante_aiuto),
            errore = testo(errori[Campo.CARBURANTE]),
            avviso = avviso(dal, Dato.CARBURANTE, m),
        )
    }
    if (nuova) {
        item(key = "km") {
            CampoNumero(m.km, { cambia(m.copy(km = it)) }, stringResource(R.string.campo_km), errore = testo(errori[Campo.KM]))
        }
    }
    item { TitoloSezione(stringResource(R.string.modulo_dal_libretto)) }
    item { Nota(stringResource(R.string.modulo_codici)) }
    item(key = "immatricolazione") {
        CampoData(
            m.immatricolazione, { cambia(m.copy(immatricolazione = it)) }, stringResource(R.string.campo_immatricolazione),
            errore = testo(errori[Campo.IMMATRICOLAZIONE]), aiuto = stringResource(R.string.campo_data_formato),
            avviso = avviso(dal, Dato.IMMATRICOLAZIONE, m),
        )
    }
    item(key = "marca") {
        Affiancati(
            { CampoTesto(m.marca, { cambia(m.copy(marca = it.take(40))) }, stringResource(R.string.campo_marca), it, avviso = avviso(dal, Dato.MARCA, m)) },
            { CampoTesto(m.modello, { cambia(m.copy(modello = it.take(40))) }, stringResource(R.string.campo_modello), it, avviso = avviso(dal, Dato.MODELLO, m)) },
        )
    }
    item(key = "targa") {
        CampoTesto(
            m.targa, { cambia(m.copy(targa = sigla(it).take(12))) }, stringResource(R.string.campo_targa), tastiera = tastieraSigle,
            avviso = avviso(dal, Dato.TARGA, m) ?: stringResource(R.string.campo_targa_avviso).takeIf { m.targa.length >= 5 && ModuloAuto.targaInsolita(m.targa) },
        )
    }
    item(key = "telaio") {
        CampoTesto(
            m.telaio, { cambia(m.copy(telaio = sigla(it).take(20))) }, stringResource(R.string.campo_telaio), tastiera = tastieraSigle,
            avviso = avviso(dal, Dato.TELAIO, m) ?: stringResource(R.string.campo_telaio_avviso, m.telaio.length).takeIf { ModuloAuto.telaioInsolito(m.telaio) },
        )
    }
    item(key = "motore") {
        Affiancati(
            { CampoNumero(m.cilindrata, { v -> cambia(m.copy(cilindrata = v)) }, stringResource(R.string.campo_cilindrata), it, cifre = 5, avviso = avviso(dal, Dato.CILINDRATA, m)) },
            { CampoNumero(m.potenzaKw, { v -> cambia(m.copy(potenzaKw = v)) }, stringResource(R.string.campo_potenza), it, cifre = 4, avviso = avviso(dal, Dato.POTENZA, m)) },
        )
    }
    item(key = "codice") {
        CampoTesto(
            m.codiceMotore, { cambia(m.copy(codiceMotore = sigla(it).take(20))) }, stringResource(R.string.campo_motore),
            tastiera = tastieraSigle, avviso = avviso(dal, Dato.MOTORE, m),
        )
    }
}

@Composable
private fun Affiancati(primo: @Composable (Modifier) -> Unit, secondo: @Composable (Modifier) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        primo(Modifier.weight(1f))
        secondo(Modifier.weight(1f))
    }
}

private fun LazyListScope.uso(m: ModuloAuto, errori: Map<Campo, Errore>, dal: DalLibretto, cambia: (ModuloAuto) -> Unit) {
    if (m.chiediGas) {
        item(key = "gas") {
            Domanda(
                stringResource(R.string.gas_domanda),
                listOf(
                    Gas.NO to stringResource(R.string.gas_no),
                    Gas.GPL to stringResource(R.string.gas_gpl),
                    Gas.METANO to stringResource(R.string.gas_metano),
                ),
                m.gas,
                { cambia(m.copy(gas = it)) },
                aiuto = stringResource(R.string.gas_aiuto),
                errore = testo(errori[Campo.GAS]),
                avviso = avviso(dal, Dato.GAS, m),
            )
        }
        if (m.gas == Gas.GPL || m.gas == Gas.METANO) impianto(m, errori, cambia)
    }
    item(key = "gomme") {
        Domanda(
            stringResource(R.string.gomme_domanda),
            listOf(true to stringResource(R.string.risposta_si), false to stringResource(R.string.risposta_no)),
            m.gomme,
            { cambia(m.copy(gomme = it)) },
            aiuto = stringResource(R.string.gomme_aiuto),
            errore = testo(errori[Campo.GOMME]),
        )
    }
    item(key = "annui") {
        CampoNumero(
            m.kmAnnui, { cambia(m.copy(kmAnnui = it)) }, stringResource(R.string.campo_km_annui), cifre = 6,
            aiuto = stringResource(R.string.campo_km_annui_aiuto),
        )
    }
    item(key = "cambio") {
        Domanda(
            stringResource(R.string.campo_cambio),
            listOf(
                Cambio.MANUALE to stringResource(R.string.cambio_manuale),
                Cambio.AUTOMATICO to stringResource(R.string.cambio_automatico),
            ),
            m.cambio,
            { cambia(m.copy(cambio = it)) },
            avviso = avviso(dal, Dato.CAMBIO, m),
        )
    }
}

private fun LazyListScope.impianto(m: ModuloAuto, errori: Map<Campo, Errore>, cambia: (ModuloAuto) -> Unit) {
    item(key = "quando") {
        Domanda(
            stringResource(R.string.gas_quando),
            listOf(true to stringResource(R.string.gas_fabbrica), false to stringResource(R.string.gas_dopo)),
            m.gasDiFabbrica,
            { cambia(m.copy(gasDiFabbrica = it)) },
            errore = testo(errori[Campo.GAS_QUANDO]),
        )
    }
    if (m.gasDiFabbrica == false) {
        item(key = "collaudo") {
            CampoData(m.gasData, { cambia(m.copy(gasData = it)) }, stringResource(R.string.gas_data), errore = testo(errori[Campo.GAS_DATA]))
        }
        item(key = "montaggio") {
            CampoNumero(m.gasKm, { cambia(m.copy(gasKm = it)) }, stringResource(R.string.gas_km), errore = testo(errori[Campo.GAS_KM]))
        }
        item { Nota(stringResource(R.string.gas_spiega)) }
    }
    if (m.gas == Gas.METANO) {
        item(key = "bombole") {
            CampoData(
                m.bombole, { cambia(m.copy(bombole = it)) }, stringResource(R.string.gas_bombole),
                errore = testo(errori[Campo.BOMBOLE]), aiuto = stringResource(R.string.gas_bombole_aiuto),
            )
        }
    }
}

private fun LazyListScope.lavori(
    m: ModuloAuto,
    lavori: List<Lavoro>,
    oggi: LocalDate,
    mostraErrori: Boolean,
    cambia: (ModuloAuto) -> Unit,
) {
    item { Nota(stringResource(R.string.lavori_spiega)) }
    items(lavori, key = { it.codice }) { lavoro ->
        val volta = m.ultimaVolta(lavoro)
        // Il lavoro completo più vicino, qui sopra: spesso si fanno lo stesso giorno.
        val simile = lavori.takeWhile { it != lavoro }.lastOrNull { l ->
            val v = m.ultimaVolta(l)
            v.risposta == Risposta.FATTO && v.data.length == 8 && m.errore(l, oggi) == null
        }
        UnLavoro(
            lavoro = lavoro,
            volta = volta,
            errore = if (mostraErrori) m.errore(lavoro, oggi) else null,
            simile = simile?.let { it to m.ultimaVolta(it) },
            onCambia = { cambia(m.copy(lavori = m.lavori + (lavoro.codice to it))) },
        )
    }
}

@Composable
private fun UnLavoro(
    lavoro: Lavoro,
    volta: UltimaVolta,
    errore: Errore?,
    simile: Pair<Lavoro, UltimaVolta>?,
    onCambia: (UltimaVolta) -> Unit,
) {
    Riquadro {
        Text(stringResource(lavoro.nome), style = MaterialTheme.typography.titleMedium)
        Scelta(
            listOf(
                Risposta.FATTO to stringResource(R.string.lavori_fatto),
                Risposta.MAI_FATTO to stringResource(R.string.lavori_mai),
                Risposta.NON_LO_SO to stringResource(R.string.lavori_non_so),
            ),
            volta.risposta,
            { onCambia(volta.copy(risposta = it)) },
            Modifier.padding(top = 6.dp),
        )
        if (volta.risposta != Risposta.FATTO) return@Riquadro
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            CampoData(
                volta.data, { onCambia(volta.copy(data = it)) }, stringResource(R.string.lavori_data), Modifier.weight(1f),
                dentroRiquadro = true,
            )
            CampoNumero(
                volta.km, { onCambia(volta.copy(km = it)) }, stringResource(R.string.lavori_km), Modifier.weight(1f),
                dentroRiquadro = true,
            )
        }
        testo(errore)?.let { TestoErrore(it) }
        if (simile != null && volta.data.isEmpty() && volta.km.isEmpty()) {
            val (altro, quando) = simile
            TextButton(onClick = { onCambia(quando) }) {
                val nome = stringResource(altro.nome).minuscolo()
                Text(stringResource(R.string.lavori_come_prima, nome, dataEKm(ModuloAuto.data(quando.data), quando.km.toIntOrNull())))
            }
        }
    }
}
