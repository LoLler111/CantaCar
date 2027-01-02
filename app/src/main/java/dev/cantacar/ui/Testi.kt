package dev.cantacar.ui

import android.content.res.Resources
import androidx.annotation.StringRes
import dev.cantacar.R
import dev.cantacar.calcolo.Lavoro
import dev.cantacar.calcolo.Motivo
import dev.cantacar.calcolo.SOGLIA_KM
import dev.cantacar.calcolo.Scadenza
import dev.cantacar.calcolo.Stato
import dev.cantacar.calcolo.StimaKm
import dev.cantacar.calcolo.chiave
import dev.cantacar.data.Auto
import dev.cantacar.data.Carburante
import dev.cantacar.data.Fonte
import dev.cantacar.data.Garage
import dev.cantacar.data.OrigineIntervallo
import dev.cantacar.data.RigaStorico
import dev.cantacar.data.TipoComponente
import dev.cantacar.data.Voce
import java.time.LocalDate
import kotlin.math.roundToInt

/** Le frasi sulle scadenze, senza Compose: serviranno uguali anche agli avvisi. */

val Carburante.nome: Int
    @StringRes get() = when (this) {
        Carburante.BENZINA -> R.string.carburante_benzina
        Carburante.DIESEL -> R.string.carburante_diesel
        Carburante.IBRIDA -> R.string.carburante_ibrida
        Carburante.ELETTRICA -> R.string.carburante_elettrica
        Carburante.ALTRO -> R.string.carburante_altro
    }

val Lavoro.nome: Int
    @StringRes get() = when (this) {
        Lavoro.OLIO_MOTORE -> R.string.lavoro_olio_motore
        Lavoro.FILTRO_ARIA -> R.string.lavoro_filtro_aria
        Lavoro.DISTRIBUZIONE -> R.string.lavoro_distribuzione
        Lavoro.LIQUIDO_RAFFREDDAMENTO -> R.string.lavoro_liquido_raffreddamento
        Lavoro.CANDELE -> R.string.lavoro_candele
        Lavoro.FILTRO_GASOLIO -> R.string.lavoro_filtro_gasolio
        Lavoro.FILTRO_ABITACOLO -> R.string.lavoro_filtro_abitacolo
        Lavoro.LIQUIDO_FRENI -> R.string.lavoro_liquido_freni
        Lavoro.PASTIGLIE_GOMME -> R.string.lavoro_pastiglie_gomme
        Lavoro.OLIO_CAMBIO -> R.string.lavoro_olio_cambio
        Lavoro.REVISIONE -> R.string.lavoro_revisione
        Lavoro.SERBATOIO_GPL -> R.string.lavoro_serbatoio_gpl
        Lavoro.BOMBOLE_METANO -> R.string.lavoro_bombole_metano
        Lavoro.FILTRI_GPL -> R.string.lavoro_filtri_gpl
        Lavoro.FILTRO_GPL_LIQUIDO -> R.string.lavoro_filtro_gpl_liquido
        Lavoro.VALVOLE_GPL -> R.string.lavoro_valvole_gpl
        Lavoro.RIDUTTORE_GPL -> R.string.lavoro_riduttore_gpl
        Lavoro.GOMME_INVERNALI -> R.string.lavoro_gomme_invernali
        Lavoro.GOMME_ESTIVE -> R.string.lavoro_gomme_estive
    }

fun Resources.nome(voce: Voce): String =
    voce.nome ?: getString(Lavoro.di(voce.tipoLavoro)?.nome ?: R.string.lavoro_senza_nome)

/** "Benzina con GPL" */
fun Resources.alimentazione(garage: Garage, auto: Auto): String {
    val carburante = getString(auto.carburante.nome)
    val gas = when (garage.componenti.firstOrNull { it.autoId == auto.id && (it.tipo == TipoComponente.GPL || it.tipo == TipoComponente.METANO) }?.tipo) {
        TipoComponente.GPL -> R.string.gas_gpl
        TipoComponente.METANO -> R.string.gas_metano
        else -> return carburante
    }
    // "Benzina con metano": in mezzo alla frase, la sigla resta maiuscola.
    return getString(R.string.auto_con_gas, carburante, getString(gas).let { if (it.all(Char::isUpperCase)) it else it.lowercase() })
}

/**
 * "entro il 20 gennaio, tra 21 giorni", "a 73.000 km, circa a marzo". Vuota se è da verificare.
 * Negli avvisi, che restano sullo schermo per giorni, [preciso] è `false`: niente "domani" o "tra 21 giorni".
 */
fun Resources.quando(s: Scadenza, oggi: LocalDate, preciso: Boolean = true): String = when {
    s.stato == Stato.DA_VERIFICARE -> ""
    s.vinconoIKm -> quandoKm(s, oggi)
    s.data != null -> quandoData(s, s.data, oggi, preciso)
    else -> ""
}

private fun Resources.quandoKm(s: Scadenza, oggi: LocalDate): String {
    val km = Formati.km(s.km ?: return "")
    val mancanti = s.kmMancanti ?: return ""
    val stimata = s.dataStimata
    return when {
        mancanti < 0 -> getString(R.string.quando_km_passati, km, Formati.km(-mancanti))
        s.aggiornaKm -> getString(R.string.quando_km_forse, km)
        mancanti == 0 -> getString(R.string.quando_km_adesso, km)
        stimata == null || (s.stato == Stato.IN_SCADENZA && mancanti <= SOGLIA_KM) ->
            getString(R.string.quando_km, km, Formati.km(mancanti))
        else -> getString(R.string.quando_km_circa, km, Formati.nelMese(maxOf(stimata, oggi), oggi))
    }
}

private fun Resources.quandoData(s: Scadenza, data: LocalDate, oggi: LocalDate, preciso: Boolean): String {
    val giorni = s.giorniMancanti ?: 0
    return when {
        giorni < 0 -> getString(R.string.quando_data_passata, Formati.ilGiorno(data, oggi))
        !preciso -> getString(R.string.quando_data, Formati.ilGiorno(data, oggi))
        giorni == 0L -> getString(R.string.quando_oggi)
        giorni == 1L -> getString(R.string.quando_domani)
        s.stato == Stato.IN_SCADENZA -> getString(R.string.quando_data_tra, Formati.ilGiorno(data, oggi), giorni)
        else -> getString(R.string.quando_data, Formati.ilGiorno(data, oggi))
    }
}

/** Cosa fare per un lavoro senza scadenza. */
fun Resources.daVerificare(s: Scadenza): String {
    val cosa = when (s.motivo) {
        Motivo.NON_LO_SO -> getString(if (s.legge) R.string.verifica_non_so_legge else R.string.verifica_non_so, intervallo(s.voce))
        Motivo.SENZA_INTERVALLO -> senzaIntervallo(s.voce)
        Motivo.MANCA_LA_PARTENZA -> getString(if (s.voce.ogniMesi != null) R.string.verifica_manca_data else R.string.verifica_manca_km)
        Motivo.SERVE_NUOVA_DATA -> getString(R.string.verifica_nuova_data)
        Motivo.MANCANO_I_KM -> getString(R.string.verifica_mancano_km)
        null -> ""
    }
    val ultima = s.partenza?.takeIf { it.daIntervento }?.let { dataEKm(it.data, it.km) }
    return if (ultima.isNullOrEmpty()) cosa else getString(R.string.verifica_ultima, ultima) + " " + cosa
}

/** Dove trovare l'intervallo che manca. */
fun Resources.senzaIntervallo(voce: Voce): String = getString(
    when (Lavoro.di(voce.tipoLavoro)) {
        Lavoro.BOMBOLE_METANO -> R.string.verifica_cartellino
        Lavoro.DISTRIBUZIONE -> R.string.verifica_chiedi_distribuzione
        else -> R.string.verifica_chiedi
    },
)

fun dataEKm(data: LocalDate?, km: Int?): String =
    listOfNotNull(data?.let(Formati::breve), km?.let(Formati::km)).joinToString(", ")

/** "15.000 km o 12 mesi" */
fun Resources.intervallo(voce: Voce): String {
    val km = voce.ogniKm?.let(Formati::km)
    val mesi = voce.ogniMesi?.let { getQuantityString(R.plurals.mesi, it, it) }
    return if (km != null && mesi != null) getString(R.string.intervallo_o, km, mesi) else km ?: mesi.orEmpty()
}

/** Titolo grande della prossima volta: "a 73.000 km" o "entro il 20 gennaio". */
fun Resources.traguardo(s: Scadenza, oggi: LocalDate): String = when {
    s.vinconoIKm && s.km != null -> getString(R.string.quando_km_breve, Formati.km(s.km))
    s.data != null -> getString(R.string.quando_data, Formati.ilGiorno(s.data, oggi))
    else -> ""
}

/** "Mancano 1.600 km: circa a marzo, con i tuoi 25 km al giorno. Oppure entro…, se arriva prima." */
fun Resources.dettaglio(s: Scadenza, garage: Garage, oggi: LocalDate): String {
    val frasi = mutableListOf<String>()
    if (s.vinconoIKm && s.km != null) {
        val mancanti = s.kmMancanti ?: 0
        val quanto = getString(if (mancanti < 0) R.string.lavoro_passati else R.string.lavoro_mancano, Formati.km(kotlin.math.abs(mancanti)))
        val media = StimaKm.di(garage, s.voce.autoId)?.kmAlGiorno?.roundToInt() ?: 0
        frasi += when {
            mancanti < 0 || s.dataStimata == null -> "$quanto."
            s.aggiornaKm -> getString(R.string.quando_km_forse, Formati.km(s.km)).replaceFirstChar { it.uppercase() } + "."
            media > 0 -> getString(R.string.lavoro_stima_media, quanto, Formati.nelMese(s.dataStimata, oggi), media)
            else -> getString(R.string.lavoro_stima, quanto, Formati.nelMese(s.dataStimata, oggi))
        }
        if (s.data != null && mancanti >= 0) frasi += getString(R.string.lavoro_oppure_data, Formati.ilGiorno(s.data, oggi))
    } else if (s.data != null) {
        val giorni = (s.giorniMancanti ?: 0).toInt()
        frasi += when {
            giorni < 0 -> getString(R.string.lavoro_scaduto_da)
            giorni == 0 -> getString(R.string.lavoro_scade_oggi)
            else -> getQuantityString(R.plurals.lavoro_tra_giorni, giorni, giorni)
        }
        if (s.km != null && giorni >= 0) frasi += getString(R.string.lavoro_oppure_km, Formati.km(s.km))
    }
    return frasi.joinToString(" ")
}

/** Da dove viene la scadenza, sempre spiegato. */
fun Resources.comeSiCalcola(s: Scadenza, garage: Garage): String {
    val voce = s.voce
    val ogni = intervallo(voce)
    if (voce.scadenzaFissa != null) {
        return if (voce.ogniMesi == null) getString(R.string.calcolo_data) else getString(R.string.calcolo_data_ripete, ogni)
    }
    val partenza = s.partenza
    val quando = partenza?.let { dataEKm(it.data, it.km) }.orEmpty()
    return when {
        partenza?.daIntervento == true ->
            getString(if (s.lavoro?.aFineMese == true) R.string.calcolo_revisione else R.string.calcolo_ultima, quando, ogni)
        s.lavoro == Lavoro.REVISIONE && voce.origine != OrigineIntervallo.UTENTE -> getString(R.string.calcolo_prima_revisione, ogni)
        s.lavoro == Lavoro.SERBATOIO_GPL -> getString(R.string.calcolo_serbatoio, ogni)
        s.lavoro?.nataConLAuto == true || s.voci.any { it.componenteId == Garage.idComponentePrincipale(it.autoId) } ->
            getString(R.string.calcolo_mai_auto, ogni)
        garage.componenti.firstOrNull { it.id == voce.componenteId }?.kmInizio != 0 && quando.isNotEmpty() ->
            getString(R.string.calcolo_mai_impianto_da, quando, ogni)
        else -> getString(R.string.calcolo_mai_impianto, ogni)
    }
}

fun Resources.origine(voce: Voce): String = getString(
    when (voce.origine) {
        OrigineIntervallo.UTENTE -> when (voce.fonte) {
            Fonte.COSTRUTTORE -> R.string.origine_costruttore
            Fonte.OFFICINA -> R.string.origine_officina
            Fonte.IO, null -> R.string.origine_utente
        }
        OrigineIntervallo.CASA -> R.string.origine_casa
        OrigineIntervallo.GENERICO -> if (Lavoro.di(voce.tipoLavoro)?.legge == true) R.string.origine_legge else R.string.origine_generico
    },
)

/** I nomi dei lavori di una riga dello storico: "Olio e filtro olio, filtro abitacolo". */
fun Resources.titolo(riga: RigaStorico, garage: Garage): String {
    val intervento = riga.intervento ?: return getString(
        when (riga.impianto?.tipo) {
            TipoComponente.GPL -> R.string.storico_montaggio_gpl
            TipoComponente.METANO -> R.string.storico_montaggio_metano
            else -> R.string.storico_montaggio_altro
        },
    )
    val nomi = garage.voci.filter { it.id in intervento.voci }.distinctBy { it.chiave }.map { nome(it) } + listOfNotNull(intervento.descrizione)
    return nomi.mapIndexed { i, nome -> if (i == 0) nome else nome.minuscolo() }.joinToString(", ").ifEmpty { getString(R.string.lavoro_senza_nome) }
}

/** "20/01/2026, 62.800 km, 145,00 €" */
fun sottotitolo(riga: RigaStorico): String =
    listOf(dataEKm(riga.data, riga.km), riga.intervento?.costoCentesimi?.let(Formati::euro).orEmpty()).filter { it.isNotEmpty() }.joinToString(", ")

/** Iniziale minuscola in mezzo alla frase, ma non per le sigle ("GPL"). */
fun String.minuscolo(): String = if (length > 1 && this[1].isUpperCase()) this else replaceFirstChar { it.lowercase() }
