package dev.cantacar.modulo

import dev.cantacar.calcolo.Lavoro
import dev.cantacar.calcolo.PianoGenerico
import dev.cantacar.calcolo.chiave
import dev.cantacar.data.Fonte
import dev.cantacar.data.Garage
import dev.cantacar.data.OrigineIntervallo
import dev.cantacar.data.StatoIniziale
import dev.cantacar.data.Voce
import java.time.LocalDate

enum class CampoVoce { NOME, INTERVALLO, DATA }

/** Ogni quanto fare un lavoro: modifica una voce del piano o ne aggiunge una personale. */
data class ModuloVoce(
    val nome: String = "",
    val ogniKm: String = "",
    val ogniMesi: String = "",
    val data: String = "",
    /** Facoltativa: chi ha indicato l'intervallo. */
    val fonte: Fonte? = null,
) {

    fun errori(tipoLavoro: String): Map<CampoVoce, Errore> = buildMap {
        if (chiedeNome(tipoLavoro) && nome.isBlank()) put(CampoVoce.NOME, Errore.OBBLIGATORIO)
        if (chiedeData(tipoLavoro)) {
            // Una scadenza può essere già passata o futura: basta che esista.
            ModuloAuto.erroreData(data, null, null)?.let { put(CampoVoce.DATA, it) }
            if (!chiedeIntervallo(tipoLavoro) && data.isEmpty()) put(CampoVoce.DATA, Errore.DATA_NON_VALIDA)
        }
        if (chiedeIntervallo(tipoLavoro) && numero(ogniKm) == null && numero(ogniMesi) == null && data.isEmpty()) {
            put(CampoVoce.INTERVALLO, Errore.SERVE_UN_INTERVALLO)
        }
    }

    /** @param voceId una voce esistente, oppure l'id di un nuovo lavoro personale. */
    fun applica(garage: Garage, autoId: String, voceId: String, adesso: Long): Garage {
        val prima = garage.voci.firstOrNull { it.id == voceId }
        val base = prima ?: Voce(voceId, autoId, Garage.idComponentePrincipale(autoId), Lavoro.PERSONALE)
        val tipo = base.tipoLavoro
        val nuova = base.copy(
            nome = if (chiedeNome(tipo)) nome.trim() else base.nome,
            ogniKm = if (chiedeIntervallo(tipo)) numero(ogniKm) else base.ogniKm,
            ogniMesi = if (chiedeIntervallo(tipo)) numero(ogniMesi) else base.ogniMesi,
            scadenzaFissa = if (chiedeData(tipo)) ModuloAuto.data(data) else base.scadenzaFissa,
            fonte = if (chiedeFonte(tipo)) fonte else base.fonte,
        )
        // Salvare senza cambiare niente non trasforma un valore generico in uno dell'utente; dire chi lo indica sì.
        if (nuova == prima) return garage
        return garage.con(nuova.copy(origine = OrigineIntervallo.UTENTE, updatedAt = adesso))
    }

    fun salva(): List<String> = listOf(nome, ogniKm, ogniMesi, data, fonte?.codice.orEmpty())

    companion object {
        private val gomme = setOf(Lavoro.GOMME_INVERNALI.codice, Lavoro.GOMME_ESTIVE.codice)

        fun leggi(s: List<String>) = ModuloVoce(s[0], s[1], s[2], s[3], Fonte.entries.firstOrNull { it.codice == s.getOrNull(4) })

        fun di(voce: Voce) = ModuloVoce(
            voce.nome.orEmpty(), voce.ogniKm?.toString().orEmpty(), voce.ogniMesi?.toString().orEmpty(), ModuloAuto.cifre(voce.scadenzaFissa), voce.fonte,
        )

        fun chiedeNome(tipoLavoro: String) = tipoLavoro == Lavoro.PERSONALE

        /** Le gomme si ripetono ogni anno e le bombole hanno solo la data del cartellino. */
        fun chiedeIntervallo(tipoLavoro: String) = tipoLavoro !in gomme && tipoLavoro != Lavoro.BOMBOLE_METANO.codice

        fun chiedeData(tipoLavoro: String) = !chiedeIntervallo(tipoLavoro) || tipoLavoro == Lavoro.PERSONALE

        /** Gli obblighi di legge li decide la legge, i lavori personali l'utente. */
        fun chiedeFonte(tipoLavoro: String) =
            chiedeIntervallo(tipoLavoro) && tipoLavoro != Lavoro.PERSONALE && Lavoro.di(tipoLavoro)?.legge != true

        private fun numero(testo: String) = testo.toIntOrNull()?.takeIf { it > 0 }
    }
}

/** Il valore del piano generico per una voce cambiata dall'utente; `null` se non ne esiste uno. */
fun Garage.voceGenerica(voce: Voce, oggi: LocalDate, adesso: Long): Voce? {
    val auto = auto.firstOrNull { it.id == voce.autoId } ?: return null
    val componente = componenti.firstOrNull { it.id == voce.componenteId } ?: return null
    if (voce.tipoLavoro == Lavoro.BOMBOLE_METANO.codice) return null
    val piano = PianoGenerico.voci(auto, componente) + PianoGenerico.gommeStagionali(auto, oggi)
    val generica = piano.firstOrNull { it.tipoLavoro == voce.tipoLavoro } ?: return null
    return voce.copy(
        ogniKm = generica.ogniKm,
        ogniMesi = generica.ogniMesi,
        scadenzaFissa = generica.scadenzaFissa,
        origine = OrigineIntervallo.GENERICO,
        fonte = null,
        updatedAt = adesso,
    )
}

/** Segue o smette di seguire un lavoro, in tutti i moduli in cui compare. Lo storico resta. */
fun Garage.segui(voce: Voce, attiva: Boolean, adesso: Long): Garage = cambiaLavoro(voce) { v ->
    if (v.attiva == attiva || componenti.none { it.id == v.componenteId }) v else v.copy(attiva = attiva, updatedAt = adesso)
}

/** "Non è mai stato fatto" detto dopo: si conta dall'inizio dell'auto o dell'impianto. */
fun Garage.conStatoIniziale(voce: Voce, stato: StatoIniziale, adesso: Long): Garage = cambiaLavoro(voce) { v ->
    if (v.statoIniziale == stato) v else v.copy(statoIniziale = stato, updatedAt = adesso)
}

/** Una voce per ogni lavoro che l'utente ha smesso di seguire. */
fun Garage.nonSeguiti(autoId: String): List<Voce> {
    val sue = voci.filter { v -> v.autoId == autoId && componenti.any { it.id == v.componenteId } }
    val seguite = sue.filter { it.attiva }.mapTo(HashSet()) { it.chiave }
    return sue.filter { it.chiave !in seguite }.distinctBy { it.chiave }
}

private fun Garage.cambiaLavoro(voce: Voce, cambia: (Voce) -> Voce): Garage =
    copy(voci = voci.map { if (it.autoId == voce.autoId && it.chiave == voce.chiave) cambia(it) else it })
