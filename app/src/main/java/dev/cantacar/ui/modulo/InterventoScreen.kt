package dev.cantacar.ui.modulo

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.cantacar.R
import dev.cantacar.app
import dev.cantacar.calcolo.Lavoro
import dev.cantacar.calcolo.StimaKm
import dev.cantacar.calcolo.chiave
import dev.cantacar.data.Auto
import dev.cantacar.data.Fonte
import dev.cantacar.data.Garage
import dev.cantacar.data.Lettura
import dev.cantacar.data.OrigineLettura
import dev.cantacar.data.Voce
import dev.cantacar.data.contrastoOggi
import dev.cantacar.modulo.CampoIntervento
import dev.cantacar.modulo.CampoVoce
import dev.cantacar.modulo.DallaFattura
import dev.cantacar.modulo.ModuloIntervento
import dev.cantacar.modulo.ModuloVoce
import dev.cantacar.modulo.compila
import dev.cantacar.ocr.DatoFattura
import dev.cantacar.ocr.DocumentoFattura
import dev.cantacar.ocr.Lettore
import dev.cantacar.ocr.QuadroActivity
import dev.cantacar.ocr.ScattoActivity
import dev.cantacar.ui.CampoData
import dev.cantacar.ui.CampoNumero
import dev.cantacar.ui.CampoTesto
import dev.cantacar.ui.Formati
import dev.cantacar.ui.Nota
import dev.cantacar.ui.PulsanteGrande
import dev.cantacar.ui.RigaInterruttore
import dev.cantacar.ui.Riquadro
import dev.cantacar.ui.Scelta
import dev.cantacar.ui.Schermata
import dev.cantacar.ui.Testata
import dev.cantacar.ui.TestoErrore
import dev.cantacar.ui.TitoloSezione
import dev.cantacar.ui.minuscolo
import dev.cantacar.ui.nome
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val InterventoSaver = listSaver<ModuloIntervento, String>(save = { it.salva() }, restore = { ModuloIntervento.leggi(it) })
private val VoceSaver = listSaver<ModuloVoce, String>(save = { it.salva() }, restore = { ModuloVoce.leggi(it) })

/** Un modulo di una pagina: testata con la X, conferma se si esce dopo aver scritto. */
@Composable
private fun ModuloSemplice(
    titolo: String,
    sottotitolo: String,
    modificato: Boolean,
    onChiudi: () -> Unit,
    stato: LazyListState = rememberLazyListState(),
    contenuto: LazyListScope.() -> Unit,
) {
    var conferma by rememberSaveable { mutableStateOf(false) }
    val esci = { if (modificato) conferma = true else onChiudi() }
    BackHandler(onBack = esci)
    if (conferma) ConfermaUscita(onEsci = onChiudi, onResta = { conferma = false })
    Schermata(
        testata = { Testata(titolo, sottotitolo, onIndietro = esci, chiudi = true) },
        modifier = Modifier.imePadding(),
        stato = stato,
        contenuto = contenuto,
    )
}

/**
 * «Lavoro fatto»: nuovo o da correggere.
 *
 * @param iniziale con la data e il lavoro già scelti, oppure l'intervento da modificare.
 * @param onElimina `null` per un intervento nuovo.
 */
@Composable
fun InterventoScreen(
    garage: Garage,
    auto: Auto,
    interventoId: String,
    iniziale: ModuloIntervento,
    oggi: LocalDate,
    salvataggio: Boolean,
    onSalva: (ModuloIntervento) -> Unit,
    onElimina: (() -> Unit)?,
    onChiudi: () -> Unit,
) {
    val res = LocalResources.current
    val partenza = remember { iniziale }
    var m by rememberSaveable(stateSaver = InterventoSaver) { mutableStateOf(partenza) }
    var mostraErrori by rememberSaveable { mutableStateOf(false) }
    // Km e data strani o mancanti che l'utente ha già visto segnalati: se non cambiano, la seconda volta si salva.
    var segnalato by rememberSaveable { mutableStateOf("") }
    val lavori = remember(garage, oggi) { ModuloIntervento.daProporre(garage, auto.id, partenza.lavori, oggi) }
        // Il lavoro da cui si arriva va in cima, senza che le righe si spostino mentre si scelgono.
        .let { voci -> voci.sortedByDescending { it.chiave in partenza.lavori } }
    val errori = m.errori(garage, auto.id, oggi)
    val visibili = if (mostraErrori) errori else emptyMap()
    val contrasto = m.contrasto(garage, auto.id, interventoId)
    val senzaKm = m.servonoIKm(garage, auto.id)
    val daSegnalare = contrasto != null || senzaKm.isNotEmpty()
    val chiaveContrasto = "${m.data}/${m.km}/${senzaKm.map { it.chiave }}"
    val elenco = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val stima = remember(garage, oggi) { StimaKm.di(garage, auto.id) }
    var dalla by rememberSaveable(stateSaver = DallaFatturaSaver) { mutableStateOf(DallaFattura()) }
    var conFattura by rememberSaveable { mutableStateOf(false) }
    val lettore = LocalContext.current.app.fattura
    // Un modulo appena aperto non eredita la lettura di un altro; dopo una rotazione invece continua.
    rememberSaveable { lettore.annulla(); true }
    val lettura by lettore.stato.collectAsState()
    val fonte = rememberFonteFoto(ScattoActivity.Soggetto.FATTURA, pdf = true) {
        lettore.leggi(it, DocumentoFattura(DallaFattura.contesto(garage, auto, interventoId, oggi)))
    }
    LaunchedEffect(lettura) {
        val letto = lettura as? Lettore.Stato.Letto ?: return@LaunchedEffect
        m.compila(letto.dati, lavori, auto.targa, partenza.takeIf { onElimina == null }, dalla).let { (nuovo, d) ->
            m = nuovo
            dalla = d
        }
        lettore.preso()
    }

    ModuloSemplice(
        stringResource(if (onElimina == null) R.string.fatto_titolo else R.string.fatto_modifica), auto.nome, m != partenza,
        {
            lettore.annulla()
            onChiudi()
        },
        elenco,
    ) {
        item(key = "fattura") { RiquadroFattura(lettura, dalla, m, lavori, conFattura, fonte, { conFattura = true }, lettore::annulla) }
        item(key = "data") {
            CampoData(
                m.data, { m = m.copy(data = it) }, stringResource(R.string.lavori_data), errore = testo(visibili[CampoIntervento.DATA]),
                // La data di oggi proposta all'inizio passerebbe per quella della fattura.
                avviso = avviso(dalla, DatoFattura.DATA, m) ?: stringResource(R.string.fattura_data_oggi)
                    .takeIf { dalla.fatta && DatoFattura.DATA !in dalla.letti && onElimina == null && m.data.isNotEmpty() && m.data == partenza.data },
            )
        }
        item(key = "km") {
            // La stima è solo un aiuto: scriverla da soli la farebbe passare per una lettura vera.
            val aiuto = stima?.takeIf { m.data == partenza.data && partenza.data.isNotEmpty() && onElimina == null }
                ?.let { s ->
                    s.circa(oggi)?.let { stringResource(R.string.km_stima, Formati.km(it)) }
                        ?: stringResource(R.string.km_ultima, Formati.km(s.ultima.km), Formati.ilGiorno(s.ultima.data, oggi))
                }
            CampoNumero(m.km, { m = m.copy(km = it) }, stringResource(R.string.lavori_km), avviso = avviso(dalla, DatoFattura.KM, m), aiuto = aiuto)
        }
        item { TitoloSezione(stringResource(R.string.fatto_cosa)) }
        testoErroreLavori(visibili[CampoIntervento.LAVORI] != null)
        items(lavori, key = { it.id }) { voce ->
            RigaInterruttore(res.nome(voce), voce.chiave in m.lavori, { si ->
                m = m.copy(lavori = if (si) m.lavori + voce.chiave else m.lavori - voce.chiave)
            })
        }
        item(key = "altro") { CampoTesto(m.altro, { m = m.copy(altro = it.take(200)) }, stringResource(R.string.fatto_altro)) }
        item { TitoloSezione(stringResource(R.string.fatto_se_vuoi)) }
        item(key = "costo") {
            CampoTesto(
                m.costo, { m = m.copy(costo = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(12)) },
                stringResource(R.string.fatto_costo), errore = testo(visibili[CampoIntervento.COSTO]), avviso = avviso(dalla, DatoFattura.COSTO, m),
                tastiera = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
            )
        }
        item(key = "officina") {
            CampoTesto(m.officina, { m = m.copy(officina = it.take(100)) }, stringResource(R.string.fatto_officina), avviso = avviso(dalla, DatoFattura.OFFICINA, m))
        }
        item(key = "nota") { CampoTesto(m.nota, { m = m.copy(nota = it.take(500)) }, stringResource(R.string.fatto_nota)) }
        item(key = "salva") {
            if (mostraErrori && errori.isNotEmpty()) TestoErrore(stringResource(R.string.modulo_controlla), modifier = Modifier.padding(4.dp))
            if (contrasto != null && segnalato == chiaveContrasto) {
                TestoErrore(
                    stringResource(R.string.fatto_contrasto, Formati.ilGiorno(contrasto.data, oggi).replaceFirstChar { it.uppercase() }, Formati.km(contrasto.km)),
                    modifier = Modifier.padding(4.dp),
                )
            }
            if (senzaKm.isNotEmpty() && segnalato == chiaveContrasto) {
                TestoErrore(stringResource(R.string.fatto_servono_km, senzaKm.joinToString(", ") { res.nome(it).minuscolo() }), modifier = Modifier.padding(4.dp))
            }
            PulsanteGrande(
                stringResource(R.string.azione_salva),
                {
                    focus.clearFocus()
                    when {
                        errori.isNotEmpty() -> {
                            mostraErrori = true
                            val primo = when {
                                CampoIntervento.DATA in errori -> 1
                                CampoIntervento.LAVORI in errori -> 3
                                // Fattura, data, km, titolo, riga dell'errore, lavori, altro, titolo; poi officina, nota e «Salva».
                                else -> 7 + lavori.size
                            }
                            scope.launch { elenco.animateScrollToItem(primo) }
                        }
                        daSegnalare && segnalato != chiaveContrasto -> {
                            segnalato = chiaveContrasto
                            // L'avviso allunga la pagina: con i caratteri grandi finirebbe sotto il bordo.
                            scope.launch { elenco.animateScrollToItem(10 + lavori.size) }
                        }
                        else -> onSalva(m)
                    }
                },
                enabled = !salvataggio && lettura !is Lettore.Stato.Leggo,
            )
        }
        if (onElimina != null) {
            item { TextButton(onElimina) { Text(stringResource(R.string.azione_elimina)) } }
        }
    }
}

/** Sempre presente, anche vuota: così le posizioni dell'elenco non cambiano. */
private fun LazyListScope.testoErroreLavori(visibile: Boolean) {
    item(key = "erroreLavori") { if (visibile) TestoErrore(stringResource(R.string.errore_un_lavoro), modifier = Modifier.padding(4.dp)) }
}

/** Ogni quanto fare un lavoro. [voce] è `null` per aggiungerne uno personale. */
@Composable
fun VoceScreen(auto: Auto, voce: Voce?, salvataggio: Boolean, onSalva: (ModuloVoce) -> Unit, onChiudi: () -> Unit) {
    val res = LocalResources.current
    val tipo = voce?.tipoLavoro ?: Lavoro.PERSONALE
    val partenza = remember { voce?.let(ModuloVoce::di) ?: ModuloVoce() }
    var m by rememberSaveable(stateSaver = VoceSaver) { mutableStateOf(partenza) }
    var mostraErrori by rememberSaveable { mutableStateOf(false) }
    var idea by rememberSaveable { mutableStateOf<Int?>(null) }
    val errori = m.errori(tipo)
    val visibili = if (mostraErrori) errori else emptyMap()

    ModuloSemplice(
        if (voce == null) stringResource(R.string.voce_nuova) else res.nome(voce), auto.nome, m != partenza, onChiudi,
    ) {
        if (voce == null) {
            item {
                Riquadro {
                    Text(stringResource(R.string.voce_cosa), style = MaterialTheme.typography.titleMedium)
                    // "Assicurazione" non sta in un terzo di riga.
                    for (riga in listOf(listOf(R.string.voce_assicurazione), listOf(R.string.voce_bollo, R.string.voce_altro))) Scelta(
                        riga.map { it to stringResource(it) },
                        idea,
                        {
                            idea = it
                            m = if (it == R.string.voce_altro) ModuloVoce(data = m.data) else m.copy(nome = res.getString(it), ogniMesi = "12", ogniKm = "")
                        },
                    )
                }
            }
        }
        if (ModuloVoce.chiedeNome(tipo) && (voce != null || idea != null)) {
            item(key = "nome") {
                CampoTesto(m.nome, { m = m.copy(nome = it.take(60)) }, stringResource(R.string.voce_nome), errore = testo(visibili[CampoVoce.NOME]))
            }
        }
        val pronto = voce != null || idea != null
        if (pronto && ModuloVoce.chiedeData(tipo)) {
            item(key = "data") {
                CampoData(
                    m.data, { m = m.copy(data = it) }, stringResource(R.string.voce_data), errore = testo(visibili[CampoVoce.DATA]),
                    aiuto = when {
                        ModuloVoce.chiedeIntervallo(tipo) -> stringResource(R.string.voce_data_aiuto)
                        tipo == Lavoro.BOMBOLE_METANO.codice -> stringResource(R.string.gas_bombole_aiuto)
                        else -> stringResource(R.string.voce_data_gomme)
                    },
                )
            }
        }
        if (pronto && ModuloVoce.chiedeIntervallo(tipo)) {
            item { Nota(stringResource(if (voce == null) R.string.voce_spiega else R.string.voce_spiega_officina)) }
            item(key = "km") { CampoNumero(m.ogniKm, { m = m.copy(ogniKm = it) }, stringResource(R.string.voce_ogni_km), cifre = 6) }
            item(key = "mesi") {
                CampoNumero(
                    m.ogniMesi, { m = m.copy(ogniMesi = it) }, stringResource(R.string.voce_ogni_mesi), cifre = 3,
                    errore = testo(visibili[CampoVoce.INTERVALLO]),
                    aiuto = stringResource(R.string.voce_spiega).takeIf { voce != null },
                )
            }
        }
        if (ModuloVoce.chiedeFonte(tipo)) {
            item(key = "fonte") {
                Riquadro {
                    Text(stringResource(R.string.voce_fonte), style = MaterialTheme.typography.titleMedium)
                    val fonti = listOf(
                        Fonte.COSTRUTTORE to stringResource(R.string.voce_fonte_costruttore),
                        Fonte.OFFICINA to stringResource(R.string.voce_fonte_officina),
                        Fonte.IO to stringResource(R.string.voce_fonte_io),
                    )
                    // Con i caratteri grandi "Costruttore" non sta in un terzo di riga.
                    for (riga in fonti.chunked(if (LocalDensity.current.fontScale > 1.1f) 1 else 3)) {
                        Scelta(riga, m.fonte, { m = m.copy(fonte = it) })
                    }
                }
            }
        }
        if (pronto) {
            item(key = "salva") {
                PulsanteGrande(
                    stringResource(R.string.azione_salva),
                    { if (errori.isEmpty()) onSalva(m) else mostraErrori = true },
                    enabled = !salvataggio,
                )
            }
        }
    }
}

/** Foglio dal basso «Quanti km ha adesso?». Un numero più basso di una lettura precedente chiede conferma. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoglioKm(
    garage: Garage,
    auto: Auto,
    oggi: LocalDate,
    salvataggio: Boolean,
    onSalva: (km: Int, origine: OrigineLettura) -> Unit,
    onEliminaLettura: (Lettura) -> Unit,
    onChiudi: () -> Unit,
) {
    var testo by rememberSaveable { mutableStateOf("") }
    var segnalato by rememberSaveable { mutableStateOf("") }
    val km = testo.toIntOrNull()
    val contrasto = km?.let { garage.contrastoOggi(auto.id, it, oggi) }
    val avvisa = contrasto != null && segnalato == testo
    val ultima = garage.ultimaLettura(auto.id)
    val stima = StimaKm.di(garage, auto.id)
    // Cambiato a mano dopo averlo letto, non viene più dal quadro.
    var letto by rememberSaveable { mutableStateOf<String?>(null) }
    val quadro = rememberQuadro {
        testo = it.toString()
        letto = testo
    }
    val fuoco = remember { FocusRequester() }
    // La tastiera si apre da sola una volta: tornando dal quadro coprirebbe il numero letto e «Salva».
    var tastieraAperta by rememberSaveable { mutableStateOf(false) }
    val foglio = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Se il telefono gira mentre si legge il quadro, al ritorno il foglio è aperto ma resta fuori dallo schermo.
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(Unit) {
        val controllo = scope.launch {
            delay(600)
            if (foglio.targetValue == SheetValue.Hidden) foglio.show()
        }
        onPauseOrDispose { controllo.cancel() }
    }
    ModalBottomSheet(onDismissRequest = onChiudi, sheetState = foglio) {
        // Prima che la finestra del foglio sia attiva Android ignora la richiesta e la tastiera non si apre.
        val finestra = LocalWindowInfo.current
        val tastiera = LocalSoftwareKeyboardController.current
        LaunchedEffect(finestra) {
            if (tastieraAperta) return@LaunchedEffect
            snapshotFlow { finestra.isWindowFocused }.first { it }
            fuoco.requestFocus()
            tastiera?.show()
            tastieraAperta = true
        }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.km_titolo), style = MaterialTheme.typography.titleLarge)
            CampoNumero(
                testo, { testo = it }, stringResource(R.string.lavori_km), Modifier.focusRequester(fuoco),
                dentroRiquadro = true, stile = MaterialTheme.typography.headlineMedium,
            )
            if (quadro != null) {
                FilledTonalButton({ quadro(QuadroActivity.Contratto.Auto(ultima?.km, stima?.kmAl(oggi))) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.km_dal_quadro), textAlign = TextAlign.Center)
                }
            }
            val frasi = buildList {
                if (avvisa) {
                    add(stringResource(R.string.km_contrasto, Formati.ilGiorno(contrasto.data, oggi).replaceFirstChar { it.uppercase() }, Formati.km(contrasto.km)))
                    if (contrasto.origine == OrigineLettura.INTERVENTO) add(stringResource(R.string.km_contrasto_intervento))
                } else if (ultima != null) {
                    add(stringResource(R.string.km_ultima, Formati.km(ultima.km), Formati.ilGiorno(ultima.data, oggi)))
                    val circa = stima?.circa(oggi)
                    if (circa != null) add(stringResource(R.string.km_stima, Formati.km(circa)))
                }
            }
            TestoErrore(frasi.joinToString(" "), errore = avvisa)
            if (avvisa && contrasto.origine != OrigineLettura.INTERVENTO) {
                TextButton({ onEliminaLettura(contrasto) }) { Text(stringResource(R.string.km_elimina_lettura)) }
            }
            PulsanteGrande(
                stringResource(if (avvisa) R.string.km_salva_stesso else R.string.azione_salva),
                { if (contrasto != null && !avvisa) segnalato = testo else km?.let { onSalva(it, if (testo == letto) OrigineLettura.FOTO else OrigineLettura.MANO) } },
                enabled = km != null && !salvataggio,
            )
        }
    }
}
