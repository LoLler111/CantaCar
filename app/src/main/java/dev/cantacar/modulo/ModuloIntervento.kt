package dev.cantacar.modulo

import dev.cantacar.calcolo.chiave
import dev.cantacar.calcolo.scadenze
import dev.cantacar.data.Garage
import dev.cantacar.data.Intervento
import dev.cantacar.data.Lettura
import dev.cantacar.data.Voce
import dev.cantacar.data.senzaIntervento
import dev.cantacar.modulo.ModuloAuto.Companion.oNull
import java.time.LocalDate
import java.util.Locale

enum class CampoIntervento { DATA, KM, LAVORI, COSTO }

/** «Lavoro fatto»: uno o più lavori del piano, oppure una riparazione scritta in [altro]. */
data class ModuloIntervento(
    val data: String = "",
    val km: String = "",
    /** Chiavi dei lavori scelti ([Voce.chiave]). */
    val lavori: Set<String> = emptySet(),
    val altro: String = "",
    val costo: String = "",
    val officina: String = "",
    val nota: String = "",
) {
    fun errori(garage: Garage, autoId: String, oggi: LocalDate): Map<CampoIntervento, Errore> = buildMap {
        val dal = garage.auto.firstOrNull { it.id == autoId }?.immatricolazione
        ModuloAuto.erroreData(data, dal, oggi)?.let { put(CampoIntervento.DATA, it) }
        if (data.isEmpty() && km.isEmpty()) put(CampoIntervento.DATA, Errore.SERVE_DATA_O_KM)
        if (lavori.isEmpty() && altro.isBlank()) put(CampoIntervento.LAVORI, Errore.SERVE_UN_LAVORO)
        if (costo.isNotBlank() && centesimi(costo) == null) put(CampoIntervento.COSTO, Errore.COSTO_NON_VALIDO)
    }

    /** La lettura che contraddice data e km di questo intervento: si segnala e si chiede conferma. */
    fun contrasto(garage: Garage, autoId: String, interventoId: String): Lettura? {
        val km = km.toIntOrNull() ?: return null
        val data = ModuloAuto.data(data) ?: return null
        return garage.senzaIntervento(interventoId, 0L).letturaInContrasto(autoId, data, km)
    }

    /** I lavori scelti che si contano solo a km: senza i km di oggi non si saprebbe quando rifarli. */
    fun servonoIKm(garage: Garage, autoId: String): List<Voce> {
        if (km.isNotEmpty()) return emptyList()
        return garage.voci.filter { it.autoId == autoId && it.attiva && it.chiave in lavori }.groupBy { it.chiave }.values
            .filter { voci -> voci.any { it.ogniKm != null } && voci.all { it.ogniMesi == null && it.scadenzaFissa == null } }
            .map { it.first() }
    }

    fun applica(garage: Garage, autoId: String, interventoId: String, adesso: Long): Garage {
        val prima = garage.interventi.firstOrNull { it.id == interventoId }
        val gia = prima?.voci.orEmpty().toSet()
        val scelte = garage.voci.filter { it.autoId == autoId && it.chiave in lavori && (it.attiva || it.id in gia) }.map { it.id }
        val nuovo = (prima ?: Intervento(interventoId, autoId)).copy(
            data = ModuloAuto.data(data),
            km = km.toIntOrNull(),
            // Le voci già segnate restano al loro posto: riaprire e salvare non cambia niente.
            voci = prima?.voci.orEmpty().filter { it in scelte } + (scelte - gia),
            descrizione = altro.oNull(),
            costoCentesimi = centesimi(costo),
            officina = officina.oNull(),
            nota = nota.oNull(),
        )
        return if (nuovo == prima) garage else garage.con(nuovo.copy(updatedAt = adesso))
    }

    fun salva(): List<String> = listOf(data, km, altro, costo, officina, nota) + lavori

    companion object {
        fun leggi(s: List<String>) = ModuloIntervento(s[0], s[1], s.drop(6).toSet(), s[2], s[3], s[4], s[5])

        fun di(garage: Garage, intervento: Intervento): ModuloIntervento = ModuloIntervento(
            data = ModuloAuto.cifre(intervento.data),
            km = intervento.km?.toString().orEmpty(),
            lavori = garage.voci.filter { it.id in intervento.voci }.map { it.chiave }.toSet(),
            altro = intervento.descrizione.orEmpty(),
            costo = intervento.costoCentesimi?.let(::cifreEuro).orEmpty(),
            officina = intervento.officina.orEmpty(),
            nota = intervento.nota.orEmpty(),
        )

        /** Una voce per ogni lavoro da proporre: prima i più urgenti, poi quelli già segnati ma spenti. */
        fun daProporre(garage: Garage, autoId: String, scelti: Set<String>, oggi: LocalDate): List<Voce> {
            val seguite = garage.scadenze(autoId, oggi).map { it.voce }
            val spente = garage.voci.filter { v -> v.autoId == autoId && v.chiave in scelti && seguite.none { it.chiave == v.chiave } }
            return seguite + spente.distinctBy { it.chiave }
        }

        /** Da "145", "145,5" o "1.250,00" a centesimi; `null` se non è un importo. */
        fun centesimi(testo: String): Long? {
            val pulito = testo.trim().replace(Regex("\\.(?=\\d{3}(\\D|$))"), "").replace('.', ',')
            if (!Regex("\\d{1,7}(,\\d{1,2})?").matches(pulito)) return null
            val (euro, decimali) = pulito.split(',') + "0"
            return euro.toLong() * 100 + decimali.padEnd(2, '0').toLong()
        }

        private fun cifreEuro(centesimi: Long) = String.format(Locale.ROOT, "%d,%02d", centesimi / 100, centesimi % 100)
    }
}
