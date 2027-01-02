package dev.cantacar.calcolo

import dev.cantacar.data.Auto
import dev.cantacar.data.Cambio
import dev.cantacar.data.Carburante
import dev.cantacar.data.Componente
import dev.cantacar.data.Garage
import dev.cantacar.data.OrigineIntervallo
import dev.cantacar.data.TipoComponente
import dev.cantacar.data.Voce
import java.time.LocalDate
import java.time.MonthDay

/**
 * Il piano di partenza, uguale per tutti i modelli e modificabile. **Valori indicativi, da far rivedere
 * prima di pubblicare**: vale il libretto di manutenzione dell'auto e dell'impianto.
 */
object PianoGenerico {

    private class Riga(val lavoro: Lavoro, val ogniKm: Int? = null, val ogniMesi: Int? = null)

    /** Senza numeri: "chiedi in officina l'intervallo per il tuo motore". */
    private fun daChiedere(lavoro: Lavoro) = Riga(lavoro)

    private val tutte = listOf(
        Riga(Lavoro.FILTRO_ABITACOLO, 15_000, 12),
        Riga(Lavoro.LIQUIDO_FRENI, ogniMesi = 24),
        Riga(Lavoro.PASTIGLIE_GOMME, 15_000, 12),
        Riga(Lavoro.REVISIONE, ogniMesi = 24),
    )
    private val termico = listOf(
        Riga(Lavoro.OLIO_MOTORE, 15_000, 12),
        Riga(Lavoro.FILTRO_ARIA, 30_000),
        // Mai un numero generico sulla distribuzione: un errore può rompere il motore.
        daChiedere(Lavoro.DISTRIBUZIONE),
        daChiedere(Lavoro.LIQUIDO_RAFFREDDAMENTO),
    )
    private val gpl = listOf(
        Riga(Lavoro.FILTRI_GPL, 15_000),
        Riga(Lavoro.FILTRO_GPL_LIQUIDO, 30_000),
        Riga(Lavoro.CANDELE, 20_000),
        Riga(Lavoro.VALVOLE_GPL, 20_000),
        Riga(Lavoro.RIDUTTORE_GPL, 100_000),
        Riga(Lavoro.SERBATOIO_GPL, ogniMesi = 120),
    )

    /** Le voci di un componente: l'auto stessa oppure un impianto a gas. */
    fun voci(auto: Auto, componente: Componente, adesso: Long = 0L): List<Voce> = when (componente.tipo) {
        TipoComponente.AUTO -> righe(auto)
        TipoComponente.GPL -> gpl
        // La data la legge l'utente sul cartellino: l'app non la calcola.
        TipoComponente.METANO -> listOf(Riga(Lavoro.BOMBOLE_METANO))
        TipoComponente.ALTRO -> emptyList()
    }.map { riga ->
        Voce(
            id = Garage.nuovoId(),
            autoId = auto.id,
            componenteId = componente.id,
            tipoLavoro = riga.lavoro.codice,
            ogniKm = riga.ogniKm,
            ogniMesi = riga.ogniMesi,
            origine = OrigineIntervallo.GENERICO,
            promemoriaSenzaIntervallo = riga.ogniKm == null && riga.ogniMesi == null && !riga.lavoro.legge,
            updatedAt = adesso,
        )
    }

    private fun righe(auto: Auto): List<Riga> {
        val motore = when (auto.carburante) {
            Carburante.BENZINA -> termico + Riga(Lavoro.CANDELE, 60_000)
            Carburante.DIESEL -> termico + Riga(Lavoro.FILTRO_GASOLIO, 60_000)
            Carburante.IBRIDA -> termico
            Carburante.ELETTRICA, Carburante.ALTRO -> emptyList()
        }
        val cambio = if (auto.cambio == Cambio.AUTOMATICO) listOf(daChiedere(Lavoro.OLIO_CAMBIO)) else emptyList()
        return motore + cambio + tutte
    }

    /**
     * Cambio gomme per chi lo fa. Obbligo dal 15 novembre al 15 aprile, con un mese per adeguarsi: con
     * la soglia di 30 giorni l'avviso arriva a metà ottobre e a metà aprile.
     */
    fun gommeStagionali(auto: Auto, oggi: LocalDate, adesso: Long = 0L): List<Voce> = listOf(
        Lavoro.GOMME_INVERNALI to MonthDay.of(11, 15),
        Lavoro.GOMME_ESTIVE to MonthDay.of(5, 15),
    ).map { (lavoro, giorno) ->
        val questAnno = giorno.atYear(oggi.year)
        Voce(
            id = Garage.nuovoId(),
            autoId = auto.id,
            componenteId = Garage.idComponentePrincipale(auto.id),
            tipoLavoro = lavoro.codice,
            ogniMesi = 12,
            scadenzaFissa = if (questAnno < oggi) questAnno.plusYears(1) else questAnno,
            origine = OrigineIntervallo.GENERICO,
            updatedAt = adesso,
        )
    }
}
