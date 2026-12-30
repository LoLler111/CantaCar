package dev.cantacar.data

/**
 * Unione tra i dati del telefono e quelli di un file. Kotlin puro. Il risultato va sia sul telefono sia
 * nel file, così due telefoni arrivano agli stessi dati.
 *
 * 1. Stesso id: vince la modifica più recente, a parità il telefono.
 * 2. Un'eliminazione vince se è successiva all'ultima modifica. Per un'auto contano anche le modifiche ai
 *    suoi km, lavori e scadenze: eliminarla su un telefono non cancella ciò che si è segnato dopo sull'altro.
 * 3. La stessa auto aggiunta a mano su due telefoni resta doppia: unirle da soli mischierebbe due storici.
 */
object Unione {

    fun unisci(mio: Garage, suo: Garage): Garage {
        val eliminati = HashMap(mio.eliminati)
        suo.eliminati.forEach { (id, il) -> eliminati[id] = maxOf(il, eliminati[id] ?: 0L) }

        val modifiche = HashMap<String, Long>()
        for (garage in listOf(mio, suo)) {
            garage.auto.forEach { modifiche.merge(it.id, it.updatedAt, ::maxOf) }
            garage.parti().forEach { (autoId, e) -> modifiche.merge(autoId, e.updatedAt, ::maxOf) }
        }
        fun eliminato(id: String, modificato: Long) = eliminati[id]?.let { it >= modificato } ?: false

        val auto = mio.auto.unito(suo.auto).filter { !eliminato(it.id, modifiche.getValue(it.id)) }
        val perId = auto.associateBy { it.id }
        fun <T : Elemento> List<T>.vivi(autoId: (T) -> String) = filter { autoId(it) in perId && !eliminato(it.id, it.updatedAt) }

        val componenti = mio.componenti.unito(suo.componenti).filter { it.autoId in perId }.mapNotNull { c ->
            val suaAuto = perId.getValue(c.autoId)
            // Quello principale segue sempre la sua auto.
            if (c.id == Garage.idComponentePrincipale(suaAuto.id)) Garage.componentePrincipale(suaAuto) else c.takeIf { !eliminato(it.id, it.updatedAt) }
        }
        val idComponenti = componenti.mapTo(HashSet()) { it.id }
        val voci = mio.voci.unito(suo.voci).vivi { it.autoId }.mapNotNull { v ->
            when (v.componenteId) {
                in idComponenti -> v
                // Impianto tolto: il lavoro si spegne, ma dà ancora il nome allo storico.
                in eliminati -> if (v.attiva) v.copy(attiva = false) else v
                else -> null
            }
        }
        val letture = mio.letture.unito(suo.letture).vivi { it.autoId }
        val interventi = mio.interventi.unito(suo.interventi).vivi { it.autoId }

        val vivi = perId.keys + idComponenti + (voci + letture + interventi).map { it.id }
        return Garage(auto, letture, componenti, voci, interventi, eliminati - vivi)
    }

    private fun <T : Elemento> List<T>.unito(altri: List<T>): List<T> {
        val perId = altri.associateBy { it.id }
        val miei = mapTo(HashSet()) { it.id }
        return map { mio -> perId[mio.id]?.takeIf { it.updatedAt > mio.updatedAt } ?: mio } + altri.filter { it.id !in miei }
    }
}

/** Tutto ciò che appartiene a un'auto, con l'id dell'auto. */
fun Garage.parti(): List<Pair<String, Elemento>> =
    letture.map { it.autoId to it } + componenti.map { it.autoId to it } + voci.map { it.autoId to it } + interventi.map { it.autoId to it }

/** Lo stesso garage in un ordine fisso: due garage con gli stessi dati diventano uguali. */
fun Garage.ordinato(): Garage = Garage(
    auto.sortedBy { it.id }, letture.sortedBy { it.id }, componenti.sortedBy { it.id }, voci.sortedBy { it.id }, interventi.sortedBy { it.id }, eliminati,
)
