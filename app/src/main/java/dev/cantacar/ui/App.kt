package dev.cantacar.ui

import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.cantacar.R
import dev.cantacar.app
import dev.cantacar.calcolo.chiave
import dev.cantacar.data.Auto
import dev.cantacar.data.Garage
import dev.cantacar.data.GarageRepository
import dev.cantacar.data.Intervento
import dev.cantacar.data.StatoIniziale
import dev.cantacar.data.Voce
import dev.cantacar.data.archivia
import dev.cantacar.data.archiviate
import dev.cantacar.data.attive
import dev.cantacar.data.cestina
import dev.cantacar.data.cestino
import dev.cantacar.data.conKm
import dev.cantacar.data.eliminaPerSempre
import dev.cantacar.data.ripristina
import dev.cantacar.data.senzaIntervento
import dev.cantacar.data.senzaLettura
import dev.cantacar.data.senzaVoce
import dev.cantacar.data.togliDalCestino
import dev.cantacar.modulo.ModuloAuto
import dev.cantacar.modulo.ModuloIntervento
import dev.cantacar.modulo.conStatoIniziale
import dev.cantacar.modulo.confermaIntervallo
import dev.cantacar.modulo.segui
import dev.cantacar.modulo.voceGenerica
import dev.cantacar.ui.modulo.FoglioKm
import dev.cantacar.ui.modulo.InterventoScreen
import dev.cantacar.ui.modulo.ModuloScreen
import dev.cantacar.ui.modulo.VoceScreen
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.time.LocalDate

private enum class Tipo {
    AUTO, NUOVA_AUTO, MODIFICA_AUTO, VERIFICA, LAVORO, NON_SEGUITI, INTERVALLI, STORICO, ARCHIVIO, IMPOSTAZIONI,

    /** Un lavoro fatto nuovo: [Pagina.arg] è il lavoro già scelto, [Pagina.oggi] se la data è oggi. */
    FATTO,

    /** Un intervento già salvato. */
    INTERVENTO,

    /** L'intervallo di una voce; senza [Pagina.arg] un nuovo lavoro personale. */
    VOCE,
}

private data class Pagina(
    val tipo: Tipo,
    val autoId: String = "",
    val arg: String = "",
    val oggi: Boolean = false,
    /**
     * Diversa a ogni apertura. Dopo che Android ha salvato lo stato (fotocamera, altra app) `removeState` non lo cancella
     * più: con una chiave fissa il modulo dopo ripartirebbe con i dati e l'id di quello prima, e lo sovrascriverebbe.
     */
    val chiave: String = Garage.nuovoId(),
)

private val PercorsoSaver = listSaver<List<Pagina>, String>(
    save = { pagine -> pagine.flatMap { listOf(it.tipo.name, it.autoId, it.arg, it.oggi.toString(), it.chiave) } },
    restore = { testi ->
        // Salvato da una versione con pagine fatte in un altro modo: si riparte dalla casa.
        testi.chunked(5).map { p -> Tipo.entries.firstOrNull { it.name == p[0] }?.takeIf { p.size == 5 }?.let { Pagina(it, p[1], p[2], p[3].toBoolean(), p[4]) } }
            .let { pagine -> if (null in pagine) emptyList() else pagine.filterNotNull() }
    },
)

/** Le pagine in cui si scrive qualcosa. */
private val MODULI = setOf(Tipo.NUOVA_AUTO, Tipo.MODIFICA_AUTO, Tipo.FATTO, Tipo.INTERVENTO, Tipo.VOCE)

/** Cosa aprire dopo aver toccato un avviso: la scheda dell'auto, con [km] anche il foglio dei km. */
data class Richiesta(val autoId: String, val km: Boolean)

private const val ANNULLA_MS = 10_000L

/**
 * Le schermate e i passaggi tra una e l'altra. In fondo al percorso c'è sempre la casa: il benvenuto
 * senza auto, la scheda con una sola, il garage con due o più.
 */
@Composable
fun App(
    garage: Garage,
    repository: GarageRepository,
    /** L'avviso appena toccato, o `null`. */
    richiesta: Richiesta?,
    onRichiesta: () -> Unit,
    aggiornamento: @Composable () -> Unit,
) {
    var percorso by rememberSaveable(stateSaver = PercorsoSaver) { mutableStateOf(emptyList()) }
    var kmDi by rememberSaveable { mutableStateOf<String?>(null) }
    var salvataggio by remember { mutableStateOf(false) }
    val stati = rememberSaveableStateHolder()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val res = LocalResources.current
    val oggi = oggi()
    val adesso = { System.currentTimeMillis() }
    val dati = rememberAzioniDati()
    val impostaAvvisi = rememberImpostaAvvisi()

    fun vai(pagina: Pagina) {
        // Un doppio tocco non apre due volte la stessa pagina.
        if (percorso.lastOrNull()?.copy(chiave = pagina.chiave) != pagina) percorso = percorso + pagina
    }

    fun indietro() {
        // La pagina chiusa si dimentica: riaprirla comincia da capo.
        percorso.lastOrNull()?.let { stati.removeState(it.chiave) }
        percorso = percorso.dropLast(1)
    }

    fun aCasa() {
        percorso.forEach { stati.removeState(it.chiave) }
        percorso = emptyList()
    }

    /** Salva e poi, se c'è un [messaggio], offre "Annulla" per 10 secondi. */
    fun esegui(messaggio: String? = null, annulla: ((Garage) -> Garage)? = null, dopo: () -> Unit = {}, cambia: (Garage) -> Garage) {
        if (salvataggio) return
        salvataggio = true
        scope.launch {
            try {
                repository.modifica(cambia)
                dopo()
            } catch (e: IOException) {
                Log.e("CantaCar", "Modifica non salvata", e)
                Toast.makeText(context, R.string.errore_salvataggio, Toast.LENGTH_LONG).show()
                return@launch
            } finally {
                salvataggio = false
            }
            if (messaggio == null) return@launch
            snackbar.currentSnackbarData?.dismiss()
            val scelta = withTimeoutOrNull(ANNULLA_MS) {
                snackbar.showSnackbar(messaggio, annulla?.let { res.getString(R.string.azione_annulla) }, duration = SnackbarDuration.Indefinite)
            }
            if (scelta == SnackbarResult.ActionPerformed && annulla != null) esegui(cambia = annulla)
        }
    }

    val impostazioni = { vai(Pagina(Tipo.IMPOSTAZIONI)) }
    val avviso = @Composable {
        Column {
            aggiornamento()
            RigaAvvisi(garage, impostaAvvisi)
            RigaCopia(garage, dati, impostazioni)
        }
    }
    val archivio = { vai(Pagina(Tipo.ARCHIVIO)) }.takeIf { garage.archiviate.isNotEmpty() || garage.cestino.isNotEmpty() }

    LaunchedEffect(richiesta) {
        val auto = garage.attive.firstOrNull { it.id == richiesta?.autoId }
        if (richiesta != null) onRichiesta()
        if (auto == null) return@LaunchedEffect
        // Con un modulo aperto si resta lì: ciò che si stava scrivendo non si perde.
        if (percorso.none { it.tipo in MODULI }) {
            aCasa()
            if (garage.attive.size > 1) vai(Pagina(Tipo.AUTO, auto.id))
        }
        if (richiesta?.km == true) kmDi = auto.id
    }

    @Composable
    fun scheda(auto: Auto, onIndietro: (() -> Unit)?, avviso: @Composable () -> Unit) {
        LifecycleResumeEffect(auto.id) {
            context.app.avvisi.visti(auto.id)
            onPauseOrDispose {}
        }
        AutoScreen(
            garage, auto, oggi, onIndietro,
            AzioniAuto(
                km = { kmDi = auto.id },
                fatto = { vai(Pagina(Tipo.FATTO, auto.id, it?.chiave.orEmpty(), oggi = true)) },
                lavoro = { vai(Pagina(Tipo.LAVORO, auto.id, it.id)) },
                verifica = { vai(Pagina(Tipo.VERIFICA, auto.id)) },
                storico = { vai(Pagina(Tipo.STORICO, auto.id)) },
                intervalli = { vai(Pagina(Tipo.INTERVALLI, auto.id)) },
                nonSeguiti = { vai(Pagina(Tipo.NON_SEGUITI, auto.id)) },
                nuovoLavoro = { vai(Pagina(Tipo.VOCE, auto.id)) },
                modifica = { vai(Pagina(Tipo.MODIFICA_AUTO, auto.id)) },
                aggiungiAuto = { vai(Pagina(Tipo.NUOVA_AUTO)) },
                archivia = {
                    esegui(res.getString(R.string.auto_archiviata, auto.nome), { it.archivia(auto.id, false, adesso()) }, ::aCasa) {
                        it.archivia(auto.id, true, adesso())
                    }
                },
                elimina = {
                    esegui(res.getString(R.string.auto_cestinata, auto.nome), { it.togliDalCestino(auto.id, adesso()) }, ::aCasa) {
                        it.cestina(auto.id, adesso())
                    }
                },
                impostazioni = impostazioni,
            ),
            avviso,
        )
    }

    @Composable
    fun casa() {
        val attive = garage.attive
        val sola = attive.singleOrNull()
        when {
            attive.isEmpty() -> BenvenutoScreen({ vai(Pagina(Tipo.NUOVA_AUTO)) }, dati.ripristina, archivio, impostazioni, avviso)
            sola != null -> scheda(sola, null, avviso)
            else -> GarageScreen(garage, attive, oggi, { vai(Pagina(Tipo.AUTO, it)) }, { vai(Pagina(Tipo.NUOVA_AUTO)) }, archivio, impostazioni, avviso)
        }
    }

    @Composable
    fun pagina(p: Pagina) {
        val auto = garage.auto.firstOrNull { it.id == p.autoId }
        val voce = garage.voci.firstOrNull { it.id == p.arg && it.autoId == p.autoId }
        val intervento = garage.interventi.firstOrNull { it.id == p.arg && it.autoId == p.autoId }
        val fatto = { v: Voce, inData: Boolean -> vai(Pagina(Tipo.FATTO, p.autoId, v.chiave, inData)) }
        val intervallo = { v: Voce -> vai(Pagina(Tipo.VOCE, p.autoId, v.id)) }
        val apri = { i: Intervento -> vai(Pagina(Tipo.INTERVENTO, p.autoId, i.id)) }
        when {
            p.tipo == Tipo.NUOVA_AUTO -> {
                // L'id nasce con il modulo: premere due volte non crea due auto.
                val id = rememberSaveable { Garage.nuovoId() }
                val apriAuto = {
                    context.app.avvisi.proponi()
                    aCasa()
                    vai(Pagina(Tipo.AUTO, id))
                }
                ModuloScreen(null, null, oggi, salvataggio, { m -> esegui(dopo = apriAuto) { m.applica(it, id, oggi, adesso()) } }, ::indietro)
            }
            p.tipo == Tipo.ARCHIVIO -> ArchivioScreen(
                garage, remember(garage) { adesso() }, ::indietro,
                onStorico = { vai(Pagina(Tipo.STORICO, it.id)) },
                onRimetti = { a -> esegui { it.archivia(a.id, false, adesso()) } },
                onRipristina = { a -> esegui { it.togliDalCestino(a.id, adesso()) } },
                onPerSempre = { a -> esegui { it.eliminaPerSempre(a.id, adesso()) } },
            )
            p.tipo == Tipo.IMPOSTAZIONI -> ImpostazioniScreen(garage, dati, impostaAvvisi, ::indietro) { vai(Pagina(Tipo.ARCHIVIO)) }
            auto == null -> Sparita(::indietro)
            p.tipo == Tipo.AUTO -> scheda(auto, ::indietro) {}
            p.tipo == Tipo.MODIFICA_AUTO -> ModuloScreen(
                remember { ModuloAuto.di(garage, auto.id) }, garage.ultimaLettura(auto.id)?.km ?: 0, oggi, salvataggio,
                { m -> esegui(dopo = ::indietro) { m.applica(it, auto.id, oggi, adesso()) } }, ::indietro,
            )
            p.tipo == Tipo.VERIFICA -> VerificaScreen(garage, auto, oggi, ::indietro, { vai(Pagina(Tipo.LAVORO, auto.id, it.id)) }, fatto, intervallo)
            p.tipo == Tipo.STORICO -> StoricoScreen(garage, auto, ::indietro, apri)
            p.tipo == Tipo.INTERVALLI -> IntervalliScreen(
                garage, auto, oggi, ::indietro, { v -> esegui { it.confermaIntervallo(v, adesso()) } }, intervallo,
            )
            p.tipo == Tipo.NON_SEGUITI -> NonSeguitiScreen(garage, auto, ::indietro) { v -> esegui { it.segui(v, true, adesso()) } }
            p.tipo == Tipo.FATTO -> {
                val id = rememberSaveable { Garage.nuovoId() }
                val iniziale = ModuloIntervento(
                    data = if (p.oggi) ModuloAuto.cifre(oggi) else "",
                    lavori = setOf(p.arg).filter { it.isNotEmpty() }.toSet(),
                )
                InterventoScreen(garage, auto, id, iniziale, oggi, salvataggio, { m ->
                    esegui(res.getString(R.string.fatto_salvato), { it.senzaIntervento(id, adesso()) }, ::indietro) {
                        m.applica(it, auto.id, id, adesso())
                    }
                }, null, ::indietro)
            }
            p.tipo == Tipo.INTERVENTO && intervento != null -> InterventoScreen(
                garage, auto, intervento.id, ModuloIntervento.di(garage, intervento), oggi, salvataggio,
                onSalva = { m -> esegui(dopo = ::indietro) { m.applica(it, auto.id, intervento.id, adesso()) } },
                onElimina = {
                    esegui(res.getString(R.string.fatto_eliminato), { it.ripristina(intervento, adesso()) }, ::indietro) {
                        it.senzaIntervento(intervento.id, adesso())
                    }
                },
                onChiudi = ::indietro,
            )
            p.tipo == Tipo.VOCE && (voce != null || p.arg.isEmpty()) -> {
                val id = voce?.id ?: rememberSaveable { Garage.nuovoId() }
                // La scheda torna dov'era: senza conferma un lavoro nuovo può restare fuori vista.
                val messaggio = if (voce == null) res.getString(R.string.voce_aggiunta) else null
                VoceScreen(auto, voce, salvataggio, { m -> esegui(messaggio, { it.senzaVoce(id, adesso()) }, ::indietro) { m.applica(it, auto.id, id, adesso()) } }, ::indietro)
            }
            p.tipo == Tipo.LAVORO && voce != null -> LavoroScreen(
                garage, auto, voce, oggi, ::indietro,
                AzioniLavoro(
                    fatto = fatto,
                    intervallo = intervallo,
                    tornaGenerico = { v -> esegui { g -> g.voceGenerica(v, oggi, adesso())?.let(g::con) ?: g } },
                    segui = { v, attiva -> esegui { it.segui(v, attiva, adesso()) } },
                    maiFatto = { v ->
                        esegui(res.getString(R.string.lavoro_mai_salvato), { it.conStatoIniziale(v, StatoIniziale.NON_LO_SO, adesso()) }) {
                            it.conStatoIniziale(v, StatoIniziale.MAI_FATTO, adesso())
                        }
                    },
                    elimina = { v ->
                        val tornaVoce = { g: Garage -> g.con(v.copy(updatedAt = adesso())).copy(eliminati = g.eliminati - v.id) }
                        esegui(res.getString(R.string.lavoro_eliminato), tornaVoce, ::indietro) { it.senzaVoce(v.id, adesso()) }
                    },
                    intervento = apri,
                ),
            )
            else -> Sparita(::indietro)
        }
    }

    Box(Modifier.fillMaxSize()) {
        BackHandler(enabled = percorso.isNotEmpty(), onBack = ::indietro)
        // Con una sola auto la sua scheda è la casa: niente freccia per tornare a un garage vuoto.
        val ultima = percorso.lastOrNull()?.takeIf { it.tipo != Tipo.AUTO || garage.attive.size > 1 }
        LaunchedEffect(ultima == null && percorso.isNotEmpty()) { if (ultima == null) percorso = emptyList() }
        val chiave = ultima?.chiave ?: "casa"
        // Tornando su una pagina ancora aperta l'elenco è dov'era.
        CompositionLocalProvider(LocalSpazioAvviso provides if (snackbar.currentSnackbarData != null) 72.dp else 0.dp) {
            stati.SaveableStateProvider(chiave) { if (ultima == null) casa() else pagina(ultima) }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding())
    }

    DialogoRipristino(garage)

    garage.auto.firstOrNull { it.id == kmDi }?.let { auto ->
        FoglioKm(
            garage, auto, oggi, salvataggio,
            onSalva = { km, origine ->
                esegui(dopo = { kmDi = null }) { it.conKm(auto.id, km, oggi, adesso(), origine) }
            },
            onEliminaLettura = { lettura -> esegui { it.senzaLettura(lettura.id, adesso()) } },
            onChiudi = { kmDi = null },
        )
    }
}

/** L'elemento della pagina non c'è più, per esempio dopo un "Annulla": si torna indietro da soli. */
@Composable
private fun Sparita(onIndietro: () -> Unit) = LaunchedEffect(Unit) { onIndietro() }

/** La data di oggi, riletta ogni volta che si torna sull'app: può restare aperta per giorni. */
@Composable
private fun oggi(): LocalDate {
    var oggi by remember { mutableStateOf(LocalDate.now()) }
    LifecycleResumeEffect(Unit) {
        oggi = LocalDate.now()
        onPauseOrDispose {}
    }
    return oggi
}
