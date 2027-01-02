package dev.cantacar.modulo

import dev.cantacar.data.Cambio
import dev.cantacar.data.Carburante
import dev.cantacar.ocr.Dato
import dev.cantacar.ocr.DatiLibretto
import dev.cantacar.ocr.Letto

/**
 * Quello che il libretto ha detto al modulo. Serve a far controllare i dubbi e a non cancellare di
 * nascosto ciò che l'utente aveva scritto: se era diverso resta il suo, e [avviso] mostra l'altro.
 */
data class DalLibretto(val letti: Map<Dato, Letto> = emptyMap(), val tenuti: Set<Dato> = emptySet()) {

    sealed interface Avviso {
        data object Dubbio : Avviso
        data class Diverso(val valore: String) : Avviso
    }

    /** Cosa dire vicino a un campo, finché vale. Un dubbio corretto a mano sparisce. */
    fun avviso(dato: Dato, modulo: ModuloAuto): Avviso? {
        val letto = letti[dato] ?: return null
        val uguale = modulo.valore(dato).equals(letto.valore, ignoreCase = true)
        return when {
            dato in tenuti -> if (uguale) null else Avviso.Diverso(letto.valore)
            uguale && !letto.sicuro -> Avviso.Dubbio
            else -> null
        }
    }

    /**
     * I campi che restano da scrivere. Gas e cambio non si contano: spesso sul libretto non ci sono, e la
     * domanda si fa comunque.
     */
    fun mancanti(modulo: ModuloAuto): List<Dato> =
        (Dato.entries - Dato.GAS - Dato.CAMBIO - letti.keys).filter { modulo.valore(it).isEmpty() }

    fun salva(): List<String> = letti.flatMap { (dato, letto) ->
        listOf(dato.name, letto.valore, letto.sicuro.toString(), (dato in tenuti).toString())
    }

    companion object {
        fun leggi(salvato: List<String>): DalLibretto {
            val righe = salvato.chunked(4).filter { it.size == 4 }.mapNotNull { r -> Dato.entries.firstOrNull { it.name == r[0] }?.let { it to r } }
            return DalLibretto(
                righe.associate { (dato, r) -> dato to Letto(r[1], r[2].toBoolean()) },
                righe.filter { (_, r) -> r[3].toBoolean() }.map { it.first }.toSet(),
            )
        }
    }
}

/**
 * Riempie il modulo con i dati letti. Con una seconda foto si aggiorna solo ciò che veniva dalla prima:
 * i campi che la nuova non legge restano, e un valore dubbio non ne sostituisce uno sicuro.
 */
fun ModuloAuto.compila(dati: DatiLibretto, prima: DalLibretto = DalLibretto()): Pair<ModuloAuto, DalLibretto> {
    var modulo = this
    val letti = prima.letti.toMutableMap()
    val tenuti = prima.tenuti.toMutableSet()
    for ((dato, nuovo) in dati.campi) {
        val vecchio = prima.letti[dato]
        val attuale = valore(dato)
        val dellUtente = attuale.isNotEmpty() && (dato in tenuti || attuale != vecchio?.valore)
        if (dellUtente) {
            letti[dato] = nuovo
            tenuti += dato
        } else if (vecchio == null || attuale.isEmpty() || nuovo.sicuro || !vecchio.sicuro) {
            letti[dato] = nuovo
            tenuti -= dato
            modulo = modulo.con(dato, nuovo.valore)
        }
    }
    // Il nome che uno darebbe all'auto è quasi sempre il modello.
    val modello = letti[Dato.MODELLO]?.valore
    if (modello != null && (nome.isBlank() || nome == prima.letti[Dato.MODELLO]?.valore)) modulo = modulo.copy(nome = modello)
    return modulo to DalLibretto(letti, tenuti)
}

internal fun ModuloAuto.valore(dato: Dato): String = when (dato) {
    Dato.TARGA -> targa
    Dato.IMMATRICOLAZIONE -> immatricolazione
    Dato.MARCA -> marca
    Dato.MODELLO -> modello
    Dato.TELAIO -> telaio
    Dato.CILINDRATA -> cilindrata
    Dato.POTENZA -> potenzaKw
    Dato.CARBURANTE -> carburante?.codice.orEmpty()
    Dato.GAS -> gas?.name.orEmpty()
    Dato.MOTORE -> codiceMotore
    Dato.CAMBIO -> cambio?.codice.orEmpty()
}

private fun ModuloAuto.con(dato: Dato, valore: String): ModuloAuto = when (dato) {
    Dato.TARGA -> copy(targa = valore)
    Dato.IMMATRICOLAZIONE -> copy(immatricolazione = valore)
    Dato.MARCA -> copy(marca = valore)
    Dato.MODELLO -> copy(modello = valore)
    Dato.TELAIO -> copy(telaio = valore)
    Dato.CILINDRATA -> copy(cilindrata = valore)
    Dato.POTENZA -> copy(potenzaKw = valore)
    Dato.CARBURANTE -> copy(carburante = Carburante.entries.firstOrNull { it.codice == valore } ?: carburante)
    Dato.GAS -> copy(gas = Gas.entries.firstOrNull { it.name == valore } ?: gas)
    Dato.MOTORE -> copy(codiceMotore = valore)
    Dato.CAMBIO -> copy(cambio = Cambio.entries.firstOrNull { it.codice == valore } ?: cambio)
}
