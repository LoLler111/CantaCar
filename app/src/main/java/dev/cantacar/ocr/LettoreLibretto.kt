package dev.cantacar.ocr

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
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

/** Dalla foto ai dati. Gira nello scope dell'app: ruotare lo schermo non fa ricominciare la lettura. */
class LettoreLibretto(private val context: Context, private val scope: CoroutineScope) {

    sealed interface Stato {
        data object Fermo : Stato
        /** [capovolta]: la foto dritta non si leggeva, si riprova dall'altro verso. */
        data class Leggo(val percento: Int, val capovolta: Boolean = false) : Stato
        /** Finita: il modulo la prende con [preso]. */
        data class Letto(val dati: DatiLibretto) : Stato
        data class Fallito(val motivo: Motivo) : Stato
    }

    enum class Motivo { FOTO_NON_APERTA, POCO_LEGGIBILE }

    private val _stato = MutableStateFlow<Stato>(Stato.Fermo)
    val stato: StateFlow<Stato> = _stato.asStateFlow()

    /** La foto appena scattata, da [ScattoActivity] al modulo: solo in memoria. */
    var scatto: Foto.Scatto? = null

    private var lavoro: Job? = null
    @Volatile private var motore: Motore? = null
    private val unaAllaVolta = Mutex()

    /** Dal thread principale. */
    fun leggi(foto: Foto) {
        annulla()
        _stato.value = Stato.Leggo(0)
        // Lo stato cambia solo dal thread principale: dopo un annullamento non può arrivare un risultato.
        lavoro = scope.launch(Dispatchers.Main) {
            _stato.value = withContext(Dispatchers.Default) { unaAllaVolta.withLock { esito(foto) } }
        }
    }

    private suspend fun esito(foto: Foto): Stato = try {
        val dati = foto.apri(context)?.let { leggi(it) }
        when {
            dati == null -> Stato.Fallito(Motivo.FOTO_NON_APERTA)
            !dati.leggibile -> Stato.Fallito(Motivo.POCO_LEGGIBILE)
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

    private suspend fun leggi(foto: Grigia): DatiLibretto {
        val job = currentCoroutineContext()[Job]
        // Con il telefono in piano la fotocamera può sbagliare verso: il testo si raddrizza da solo.
        val dritta = foto.pulita().let { if (it.righeOrizzontali()) it else it.ruotata(90) }.let { it.raddrizzata(it.pendenza()) }
        fun aCheSono(percento: Int, capovolta: Boolean) {
            if (job?.isActive == true) _stato.value = Stato.Leggo(percento.coerceIn(0, 100), capovolta)
        }
        var secondoGiro = false
        val m = Motore(context) { aCheSono(it, secondoGiro) }
        synchronized(this) { motore = m }
        try {
            job?.ensureActive()
            val parole = m.parole(dritta)
            val prima = m.dati(parole, dritta)
            if (prima.leggibile || giaDritta(parole)) return prima
            job?.ensureActive()
            secondoGiro = true
            aCheSono(0, true)
            val altra = dritta.ruotata(180)
            val capovolta = m.dati(m.parole(altra), altra)
            return if (capovolta.leggibile) capovolta else prima
        } finally {
            synchronized(this) {
                motore = null
                m.close()
            }
        }
    }

    private fun Motore.dati(parole: List<Parola>, foto: Grigia): DatiLibretto {
        val dati = leggiLibretto(parole, LocalDate.now())
        if (!dati.leggibile) return dati
        return dati.copy(
            campi = dati.campi.mapValues { (dato, letto) ->
                val zona = letto.zona
                if (dato in DA_RILEGGERE && zona != null) letto.riletto(dato, sigla(foto, zona)) else letto
            },
        )
    }

    private companion object {
        val DA_RILEGGERE = setOf(Dato.TARGA, Dato.TELAIO, Dato.MOTORE)
    }
}
