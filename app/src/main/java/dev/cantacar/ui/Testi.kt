package dev.cantacar.ui

import android.content.res.Resources
import androidx.annotation.StringRes
import dev.cantacar.R
import dev.cantacar.calcolo.Lavoro
import dev.cantacar.calcolo.Motivo
import dev.cantacar.calcolo.SOGLIA_KM
import dev.cantacar.calcolo.Scadenza
import dev.cantacar.calcolo.Stato
import dev.cantacar.data.Auto
import dev.cantacar.data.Carburante
import dev.cantacar.data.Garage
import dev.cantacar.data.TipoComponente
import dev.cantacar.data.Voce
import java.time.LocalDate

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

/** "entro il 20 gennaio, tra 21 giorni", "a 73.000 km, circa a marzo". Vuota se è da verificare. */
fun Resources.quando(s: Scadenza, oggi: LocalDate): String = when {
    s.stato == Stato.DA_VERIFICARE -> ""
    s.vinconoIKm -> quandoKm(s, oggi)
    s.data != null -> quandoData(s, s.data, oggi)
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

private fun Resources.quandoData(s: Scadenza, data: LocalDate, oggi: LocalDate): String {
    val giorni = s.giorniMancanti ?: 0
    return when {
        giorni < 0 -> getString(R.string.quando_data_passata, Formati.ilGiorno(data, oggi))
        giorni == 0L -> getString(R.string.quando_oggi)
        giorni == 1L -> getString(R.string.quando_domani)
        s.stato == Stato.IN_SCADENZA -> getString(R.string.quando_data_tra, Formati.ilGiorno(data, oggi), giorni)
        else -> getString(R.string.quando_data, Formati.ilGiorno(data, oggi))
    }
}

/** Cosa fare per un lavoro senza scadenza. */
fun Resources.daVerificare(s: Scadenza): String {
    val lavoro = s.lavoro
    val cosa = when (s.motivo) {
        Motivo.NON_LO_SO -> getString(if (s.legge) R.string.verifica_non_so_legge else R.string.verifica_non_so, intervallo(s.voce))
        Motivo.SENZA_INTERVALLO -> getString(
            when (lavoro) {
                Lavoro.BOMBOLE_METANO -> R.string.verifica_cartellino
                Lavoro.DISTRIBUZIONE -> R.string.verifica_chiedi_distribuzione
                else -> R.string.verifica_chiedi
            },
        )
        Motivo.MANCA_LA_PARTENZA -> getString(if (s.voce.ogniMesi != null) R.string.verifica_manca_data else R.string.verifica_manca_km)
        Motivo.MANCANO_I_KM -> getString(R.string.verifica_mancano_km)
        null -> ""
    }
    val ultima = s.partenza?.takeIf { it.daIntervento }?.let { dataEKm(it.data, it.km) }
    return if (ultima.isNullOrEmpty()) cosa else getString(R.string.verifica_ultima, ultima) + " " + cosa
}

fun dataEKm(data: LocalDate?, km: Int?): String =
    listOfNotNull(data?.let(Formati::breve), km?.let(Formati::km)).joinToString(", ")

/** "15.000 km o 12 mesi" */
private fun Resources.intervallo(voce: Voce): String {
    val km = voce.ogniKm?.let(Formati::km)
    val mesi = voce.ogniMesi?.let { getQuantityString(R.plurals.mesi, it, it) }
    return if (km != null && mesi != null) getString(R.string.intervallo_o, km, mesi) else km ?: mesi.orEmpty()
}
