package dev.cantacar.ocr

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dalla foto, o dal PDF, ai dati di un [Documento]. Gira nello scope dell'app: ruotare lo schermo non fa
 * ricominciare la lettura.
 */
class Lettore<T : Any>(private val context: Context, private val scope: CoroutineScope) {

    sealed interface Stato<out T> {
        data object Fermo : Stato<Nothing>
        /** [capovolta]: la foto dritta non si leggeva, si riprova dall'altro verso. */
        data class Leggo(val percento: Int, val capovolta: Boolean = false) : Stato<Nothing>
        /** Finita: il modulo la prende con [preso]. */
        data class Letto<T>(val dati: T) : Stato<T>
        data class Fallito(val motivo: Motivo) : Stato<Nothing>
    }

    enum class Motivo { FOTO_NON_APERTA, POCO_LEGGIBILE }

    private val _stato = MutableStateFlow<Stato<T>>(Stato.Fermo)
    val stato: StateFlow<Stato<T>> = _stato.asStateFlow()

    private var lavoro: Job? = null
    @Volatile private var motore: Motore? = null
    private val unaAllaVolta = Mutex()

    /** Dal thread principale. */
    fun leggi(foto: Foto, documento: Documento<T>) {
        annulla()
        _stato.value = Stato.Leggo(0)
        // Lo stato cambia solo dal thread principale: dopo un annullamento non può arrivare un risultato.
        lavoro = scope.launch(Dispatchers.Main) {
            _stato.value = withContext(Dispatchers.Default) { unaAllaVolta.withLock { esito(foto, documento) } }
        }
    }

    private suspend fun esito(foto: Foto, documento: Documento<T>): Stato<T> = try {
        val dati = leggiTutto(foto, documento)
        when {
            dati == null -> Stato.Fallito(Motivo.FOTO_NON_APERTA)
            !documento.leggibile(dati) -> Stato.Fallito(Motivo.POCO_LEGGIBILE)
            else -> Stato.Letto(dati)
        }
    } catch (_: IOException) {
        Stato.Fallito(Motivo.FOTO_NON_APERTA)
    } catch (_: OutOfMemoryError) {
        Stato.Fallito(Motivo.FOTO_NON_APERTA)
    }

    fun annulla() {
        lavoro?.cancel()
        lavoro = null
        synchronized(this) { motore?.ferma() }
        _stato.value = Stato.Fermo
    }

    fun preso() {
        _stato.value = Stato.Fermo
    }

    /** `null` se dopo [LIMITE_MS] non ha finito: una foto piena di grana o di disegni lo terrebbe occupato per minuti. */
    private fun Motore.paroleInTempo(foto: Grigia): List<Parola>? {
        val scaduto = AtomicBoolean()
        val limite = scope.launch(Dispatchers.Default) {
            delay(LIMITE_MS)
            scaduto.set(true)
            // Solo se è ancora aperto: fermarne uno chiuso farebbe cadere l'app.
            synchronized(this@Lettore) { motore?.ferma() }
        }
        try {
            return parole(foto).takeIf { !scaduto.get() }
        } finally {
            limite.cancel()
        }
    }

    private suspend fun leggiTutto(foto: Foto, documento: Documento<T>): T? {
        val job = currentCoroutineContext()[Job]
        val pagine = foto.pagine(context)
        if (pagine == 0) return null
        var pagina = 0
        var secondoGiro = false
        fun aCheSono(percento: Int) {
            if (job?.isActive == true) _stato.value = Stato.Leggo((pagina * 100 + percento.coerceIn(0, 100)) / pagine, secondoGiro)
        }

        /** Le parole nel verso giusto, con la foto da cui vengono e, se sono già stati letti, i dati. */
        fun Motore.leggi(originale: Grigia): Triple<List<Parola>, Grigia, T> {
            val dritta = documento.prepara(originale)
            job?.ensureActive()
            val lette = if (dritta.soloGrana()) null else paroleInTempo(dritta)
            val parole = lette.orEmpty()
            job?.ensureActive()
            val prima = Triple(parole, dritta, documento.dati(this, parole, dritta))
            if (lette == null || documento.leggibile(prima.third) || giaDritta(parole)) return prima
            secondoGiro = true
            aCheSono(0)
            val altra = dritta.ruotata(180)
            val capovolte = paroleInTempo(altra).orEmpty()
            job?.ensureActive()
            val seconda = Triple(capovolte, altra, documento.dati(this, capovolte, altra))
            secondoGiro = false
            return if (documento.leggibile(seconda.third) || giaDritta(capovolte)) seconda else prima
        }

        val m = Motore(context) { aCheSono(it) }
        synchronized(this) { motore = m }
        try {
            val prima = m.leggi(foto.apri(context) ?: return null)
            if (pagine == 1) return prima.third
            // Un documento di più pagine si legge come un foglio solo, una pagina sotto l'altra.
            val parole = prima.first.toMutableList()
            var altezza = prima.second.altezza
            while (++pagina < pagine) {
                val (altre, dritta, _) = m.leggi(foto.apri(context, pagina) ?: break)
                parole += altre.map { p -> p.copy(zona = p.zona.copy(alto = p.zona.alto + altezza, basso = p.zona.basso + altezza)) }
                altezza += dritta.altezza
            }
            return documento.dati(m, parole, prima.second)
        } finally {
            synchronized(this) {
                motore = null
                m.close()
            }
        }
    }
}

/** Per una pagina. Un telefono ci mette pochi secondi. */
private const val LIMITE_MS = 60_000L

/** Cosa c'è da leggere in una foto: come si prepara e quali dati se ne ricavano. */
interface Documento<T> {
    /** Con il telefono in piano la fotocamera può sbagliare verso: il testo si raddrizza da solo. */
    fun prepara(foto: Grigia): Grigia = foto.pulita().let { if (it.righeOrizzontali()) it else it.ruotata(90) }.let { it.raddrizzata(it.pendenza()) }

    fun leggibile(dati: T): Boolean

    /** Il testo intero resta qui: escono solo i dati richiesti. */
    fun dati(motore: Motore, parole: List<Parola>, foto: Grigia): T
}

object DocumentoLibretto : Documento<DatiLibretto> {
    private val DA_RILEGGERE = setOf(Dato.TARGA, Dato.TELAIO, Dato.MOTORE)

    override fun leggibile(dati: DatiLibretto) = dati.leggibile

    override fun dati(motore: Motore, parole: List<Parola>, foto: Grigia): DatiLibretto {
        val dati = leggiLibretto(parole, LocalDate.now())
        if (!dati.leggibile) return dati
        return dati.copy(
            campi = dati.campi.mapValues { (dato, letto) ->
                val zona = letto.zona
                if (dato in DA_RILEGGERE && zona != null) letto.riletto(dato, motore.sigla(foto, zona)) else letto
            },
        )
    }
}

class DocumentoFattura(private val contesto: Contesto) : Documento<DatiFattura> {
    override fun prepara(foto: Grigia) = super.prepara(foto).senzaFili()
    override fun leggibile(dati: DatiFattura) = dati.leggibile
    override fun dati(motore: Motore, parole: List<Parola>, foto: Grigia) = leggiFattura(parole, contesto)
}
