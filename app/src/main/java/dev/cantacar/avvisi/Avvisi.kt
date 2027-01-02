package dev.cantacar.avvisi

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.core.content.edit
import dev.cantacar.MainActivity
import dev.cantacar.R
import dev.cantacar.data.GarageRepository
import dev.cantacar.data.Sync
import dev.cantacar.ui.testo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.DateTimeException
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * Gli avvisi sul telefono: un controllo al giorno con la sveglia di Android, senza rete e senza restare
 * accesi in background. Cosa dire e quando è in [avvisi].
 */
class Avvisi(
    private val context: Context,
    private val repository: GarageRepository,
    private val sync: () -> Sync,
    private val scope: CoroutineScope,
) {
    data class Scelte(
        val scadenze: Boolean,
        val km: Boolean,
        val cadenza: Cadenza = Cadenza.MESE,
        /** Mostrare la riga che propone gli avvisi: solo dopo aver aggiunto un'auto, mai all'avvio. */
        val proposta: Boolean = false,
    ) {
        val accesi: Boolean get() = scadenze || km
    }

    private val prefs: SharedPreferences = context.getSharedPreferences("avvisi", Context.MODE_PRIVATE)
    private val notifiche = context.getSystemService(NotificationManager::class.java)
    private val mutex = Mutex()

    private val _scelte = MutableStateFlow(
        Scelte(prefs.getBoolean(SCADENZE, false), prefs.getBoolean(KM, false), Cadenza.leggi(prefs.getString(CADENZA, null))),
    )
    val scelte: StateFlow<Scelte> = _scelte.asStateFlow()

    /** Da chiamare dopo aver aggiunto un'auto. Se l'utente ha già risposto non si propone più. */
    fun proponi() {
        if (!prefs.getBoolean(RISPOSTO, false)) _scelte.update { it.copy(proposta = true) }
    }

    fun imposta(scadenze: Boolean, km: Boolean) {
        val erano = _scelte.value.accesi
        prefs.edit {
            putBoolean(SCADENZE, scadenze)
            putBoolean(KM, km)
            putBoolean(RISPOSTO, true)
            // Appena accesi si è già dentro l'app: il primo controllo è domani mattina.
            if (!erano) putString(CONTROLLO, LocalDate.now().toString())
        }
        _scelte.update { Scelte(scadenze, km, it.cadenza) }
        if (scadenze || km) creaCanali()
        programma()
    }

    /** Ogni quanto chiedere i km. */
    fun imposta(cadenza: Cadenza) {
        prefs.edit { putString(CADENZA, cadenza.codice) }
        _scelte.update { it.copy(cadenza = cadenza) }
    }

    /** Android non li lascia passare: tutti, oppure uno dei due tipi accesi. */
    fun bloccati(): Boolean {
        val s = _scelte.value
        return s.accesi && (!notifiche.areNotificationsEnabled() || (s.scadenze && spento(SCADENZE)) || (s.km && spento(KM)))
    }

    private fun spento(canale: String) = notifiche.getNotificationChannel(canale)?.importance == NotificationManager.IMPORTANCE_NONE

    /** Rimette la sveglia; con gli avvisi spenti la toglie. Si può chiamare quante volte si vuole. */
    fun programma() {
        val sveglie = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, AvvisiReceiver::class.java).setAction(AvvisiReceiver.CONTROLLA)
        val pending = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (!_scelte.value.accesi) return sveglie.cancel(pending)
        val quando = prossimoControllo(ZonedDateTime.now(), ultimoControllo())
        // RTC senza WAKEUP: se il telefono dorme si aspetta che venga acceso, senza consumare batteria.
        sveglie.setWindow(AlarmManager.RTC, quando.toInstant().toEpochMilli(), FINESTRA, pending)
    }

    private fun ultimoControllo(): LocalDate? = try {
        prefs.getString(CONTROLLO, null)?.let(LocalDate::parse)
    } catch (_: DateTimeException) {
        null
    }

    /** Il controllo del giorno. */
    suspend fun controlla() {
        mutex.withLock {
            val scelte = _scelte.value
            // Se sono bloccati non si segna niente come detto: si dirà quando Android li lascia passare.
            if (scelte.accesi && notifiche.areNotificationsEnabled()) {
                aggiornaDalFile()
                val garage = withTimeoutOrNull(ATTESA) { repository.garage.filterNotNull().first() } ?: return@withLock
                creaCanali()
                val oggi = LocalDate.now()
                val (avvisi, memoria) = garage.avvisi(
                    Memoria.leggi(prefs.getString(MEMORIA, null)),
                    conScadenze = scelte.scadenze && !spento(SCADENZE),
                    conKm = scelte.km && !spento(KM),
                    oggi = oggi,
                    cadenza = scelte.cadenza,
                )
                avvisi.forEach { mostra(it, context.resources.testo(it, garage, oggi), oggi) }
                prefs.edit { putString(MEMORIA, memoria.codifica()) }
            }
            prefs.edit { putString(CONTROLLO, LocalDate.now().toString()) }
        }
        programma()
    }

    /** Un lavoro segnato sull'altro telefono non deve far suonare questo. Senza rete si va avanti lo stesso. */
    private suspend fun aggiornaDalFile() {
        if (!sync().stato.value.attiva) return
        // In un job suo: scaduta l'attesa, una scrittura a metà deve poter finire.
        val giro = scope.launch { sync().ora() }
        withTimeoutOrNull(ATTESA) { giro.join() }
    }

    /** L'utente sta guardando la scheda dell'auto: i suoi avvisi non servono più. */
    fun visti(autoId: String) {
        notifiche.activeNotifications.filter { it.tag?.startsWith("$autoId|") == true }.forEach { notifiche.cancel(it.tag, it.id) }
    }

    @SuppressLint("MissingPermission")
    private fun mostra(avviso: Avviso, testo: TestoAvviso, oggi: LocalDate) {
        // Un avviso nuovo non copre quello di ieri, se è ancora lì. Il tag distingue anche i PendingIntent.
        val tag = "${avviso.auto.id}|$oggi"
        val apri = Intent(context, MainActivity::class.java)
            .setAction(tag)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.AUTO, avviso.auto.id)
            .putExtra(MainActivity.KM, avviso.promemoriaKm)
        val notifica = Notification.Builder(context, if (avviso.promemoriaKm) KM else SCADENZE)
            .setSmallIcon(R.drawable.ic_avviso)
            .setColor(BLU)
            .setContentTitle(testo.titolo)
            .setContentText(testo.breve)
            .setStyle(Notification.BigTextStyle().bigText(testo.lungo))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(context, 0, apri, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .build()
        notifiche.notify(tag, 1, notifica)
    }

    /** Due canali: anche da Android si può spegnere solo il promemoria dei km. */
    private fun creaCanali() {
        val canale = { id: String, nome: Int -> NotificationChannel(id, context.getString(nome), NotificationManager.IMPORTANCE_DEFAULT) }
        notifiche.createNotificationChannels(listOf(canale(SCADENZE, R.string.avvisi_scadenze), canale(KM, R.string.avvisi_km)))
    }

    private companion object {
        const val SCADENZE = "scadenze"
        const val KM = "km"
        const val CADENZA = "cadenza"
        const val RISPOSTO = "risposto"
        const val CONTROLLO = "controllo"
        const val MEMORIA = "memoria"
        const val BLU = 0xFF1F5FA8.toInt()
        const val FINESTRA = 60 * 60 * 1000L

        /** Android concede circa 10 secondi in tutto. */
        const val ATTESA = 4_000L
    }
}
