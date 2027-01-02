package dev.cantacar.modulo

import dev.cantacar.calcolo.chiave
import dev.cantacar.data.Auto
import dev.cantacar.data.Garage
import dev.cantacar.data.Voce
import dev.cantacar.data.senzaIntervento
import dev.cantacar.ocr.Contesto
import dev.cantacar.ocr.DatiFattura
import dev.cantacar.ocr.DatoFattura
import dev.cantacar.ocr.Letto
import java.time.LocalDate

/**
 * Quello che la fattura ha detto al modulo «Lavoro fatto». Come per il libretto: i dubbi si fanno controllare e ciò
 * che ha scritto l'utente resta, con accanto quello che c'è sulla carta.
 */
data class DallaFattura(
    val letti: Map<DatoFattura, Letto> = emptyMap(),
    val tenuti: Set<DatoFattura> = emptySet(),
    /** Le chiavi dei lavori riconosciuti tra quelli dell'auto. */
    val lavori: Set<String> = emptySet(),
    /** I codici dei lavori riconosciuti che questa auto non segue. */
    val nonSeguiti: Set<String> = emptySet(),
    /** La targa sulla fattura, se non è quella di questa auto. */
    val altraTarga: String? = null,
    val fatta: Boolean = false,
) {
    sealed interface Avviso {
        data object Dubbio : Avviso
        data class Diverso(val valore: String) : Avviso
    }

    /** Cosa dire vicino a un campo, finché vale. Un dubbio corretto a mano sparisce. */
    fun avviso(dato: DatoFattura, modulo: ModuloIntervento): Avviso? {
        val letto = letti[dato] ?: return null
        val uguale = uguali(dato, modulo.valore(dato), letto.valore)
        return when {
            dato in tenuti -> if (uguale) null else Avviso.Diverso(letto.valore)
            uguale && !letto.sicuro -> Avviso.Dubbio
            else -> null
        }
    }

    /** Ciò che la fattura non ha detto e che non c'è ancora. La data già pronta con oggi va controllata: conta come mancante. */
    fun mancanti(modulo: ModuloIntervento): List<DatoFattura> =
        (DatoFattura.entries - letti.keys).filter { it == DatoFattura.DATA || modulo.valore(it).isBlank() }

    fun salva(): List<String> = listOf(
        fatta.toString(), altraTarga.orEmpty(), lavori.joinToString("\n"), nonSeguiti.joinToString("\n"),
    ) + letti.flatMap { (dato, letto) -> listOf(dato.name, letto.valore, letto.sicuro.toString(), (dato in tenuti).toString()) }

    companion object {
        fun leggi(s: List<String>): DallaFattura {
            fun insieme(testo: String) = testo.split('\n').filter { it.isNotEmpty() }.toSet()
            val righe = s.drop(4).chunked(4).filter { it.size == 4 }.mapNotNull { r -> DatoFattura.entries.firstOrNull { it.name == r[0] }?.let { it to r } }
            return DallaFattura(
                righe.associate { (dato, r) -> dato to Letto(r[1], r[2].toBoolean()) },
                righe.filter { (_, r) -> r[3].toBoolean() }.map { it.first }.toSet(),
                insieme(s[2]), insieme(s[3]), s[1].ifEmpty { null }, s[0].toBoolean(),
            )
        }

        /** Ciò che l'app sa già e che aiuta a non prendere per buona una lettura impossibile. */
        fun contesto(garage: Garage, auto: Auto, interventoId: String, oggi: LocalDate): Contesto {
            val altri = garage.senzaIntervento(interventoId, 0L)
            val ultima = altri.lettureDi(auto.id).maxByOrNull { it.data }
            return Contesto(
                oggi = oggi,
                dal = auto.immatricolazione,
                officine = altri.interventi.mapNotNull { it.officina }.distinct(),
                kmCredibili = { data, km ->
                    altri.letturaInContrasto(auto.id, data ?: oggi, km) == null && (ultima == null || km <= ultima.km + OLTRE)
                },
            )
        }

        /** Come per il quadro strumenti: di più, dall'ultima lettura, è quasi sempre una cifra letta male. */
        private const val OLTRE = 50_000
    }
}

/**
 * Riempie «Lavoro fatto» con i dati letti.
 *
 * @param iniziale il modulo appena aperto, se è nuovo: la data di oggi proposta dall'app non l'ha scritta l'utente.
 * @param seguiti i lavori che il modulo propone.
 */
fun ModuloIntervento.compila(
    dati: DatiFattura,
    seguiti: List<Voce>,
    targa: String?,
    iniziale: ModuloIntervento? = null,
    prima: DallaFattura = DallaFattura(),
): Pair<ModuloIntervento, DallaFattura> {
    var modulo = this
    val letti = prima.letti.toMutableMap()
    val tenuti = prima.tenuti.toMutableSet()
    for ((dato, nuovo) in dati.campi) {
        val vecchio = prima.letti[dato]
        val attuale = valore(dato)
        val proposto = iniziale != null && vecchio == null && attuale == iniziale.valore(dato)
        val dellUtente = attuale.isNotBlank() && !proposto && (dato in tenuti || attuale != vecchio?.valore)
        if (dellUtente) {
            letti[dato] = nuovo
            tenuti += dato
        } else if (vecchio == null || attuale.isBlank() || nuovo.sicuro || !vecchio.sicuro) {
            letti[dato] = nuovo
            tenuti -= dato
            modulo = modulo.con(dato, nuovo.valore)
        }
    }
    val riconosciuti = seguiti.filter { it.tipoLavoro in dati.lavori }.map { it.chiave }.toSet()
    // Un lavoro tolto a mano dopo la prima foto non torna con la seconda.
    modulo = modulo.copy(lavori = modulo.lavori + (riconosciuti - (prima.lavori - lavori)))
    val altra = dati.targa?.takeIf { t -> !targa.isNullOrBlank() && diverse(t, targa.uppercase().filter { it.isLetterOrDigit() }) }
    return modulo to DallaFattura(
        letti, tenuti, prima.lavori + riconosciuti, prima.nonSeguiti + (dati.lavori - seguiti.map { it.tipoLavoro }.toSet()),
        altra ?: prima.altraTarga.takeIf { dati.targa == null }, fatta = true,
    )
}

/** Uno o due caratteri possono essere letti male: con tre è un'altra targa. */
private fun diverse(a: String, b: String) = a.length != b.length || a.zip(b).count { (x, y) -> x != y } >= 3

/** «330,8» e «330,80» sono lo stesso costo. */
private fun uguali(dato: DatoFattura, a: String, b: String) =
    if (dato == DatoFattura.COSTO) ModuloIntervento.centesimi(a) == ModuloIntervento.centesimi(b) else a.trim().equals(b, ignoreCase = true)

private fun ModuloIntervento.valore(dato: DatoFattura): String = when (dato) {
    DatoFattura.DATA -> data
    DatoFattura.KM -> km
    DatoFattura.COSTO -> costo
    DatoFattura.OFFICINA -> officina
}

private fun ModuloIntervento.con(dato: DatoFattura, valore: String): ModuloIntervento = when (dato) {
    DatoFattura.DATA -> copy(data = valore)
    DatoFattura.KM -> copy(km = valore)
    DatoFattura.COSTO -> copy(costo = valore)
    DatoFattura.OFFICINA -> copy(officina = valore)
}
