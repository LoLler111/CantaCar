package dev.cantacar.avvisi

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.cantacar.app
import kotlinx.coroutines.launch

/** Il controllo del giorno. Dopo un riavvio o un aggiornamento dell'app rimette la sveglia, che Android toglie. */
class AvvisiReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.app
        if (intent.action != CONTROLLA) return app.avvisi.programma()
        val risultato = goAsync()
        app.appScope.launch {
            try {
                app.avvisi.controlla()
            } finally {
                risultato.finish()
            }
        }
    }

    companion object {
        const val CONTROLLA = "dev.cantacar.CONTROLLA"
    }
}
