package dev.cantacar.calcolo

import dev.cantacar.data.Voce

/**
 * I lavori che l'app conosce. Il [codice] è salvato in [Voce.tipoLavoro] e **non cambia mai**: lega
 * interventi, moduli e piani futuri. Un codice sconosciuto resta un lavoro valido, senza regole speciali.
 */
enum class Lavoro(
    val codice: String,
    /** Obbligo di legge: si vede sempre distinto da un consiglio. */
    val legge: Boolean = false,
    /** Mesi fino alla prima volta, se diversi dall'intervallo normale. */
    val primaVoltaMesi: Int? = null,
    /** Scade a fine mese e non nel giorno esatto. */
    val aFineMese: Boolean = false,
    /** Pezzo che c'era già prima dell'impianto a gas: "mai fatto" si conta dall'inizio dell'auto. */
    val nataConLAuto: Boolean = false,
) {
    OLIO_MOTORE("olio_motore"),
    FILTRO_ARIA("filtro_aria"),
    DISTRIBUZIONE("distribuzione"),
    LIQUIDO_RAFFREDDAMENTO("liquido_raffreddamento"),
    CANDELE("candele", nataConLAuto = true),
    FILTRO_GASOLIO("filtro_gasolio"),
    FILTRO_ABITACOLO("filtro_abitacolo"),
    LIQUIDO_FRENI("liquido_freni"),
    PASTIGLIE_GOMME("pastiglie_gomme"),
    OLIO_CAMBIO("olio_cambio"),

    // Norme controllate il 30/12/2026, vedi docs/analisi.
    REVISIONE("revisione", legge = true, primaVoltaMesi = 48, aFineMese = true),
    SERBATOIO_GPL("serbatoio_gpl", legge = true),
    BOMBOLE_METANO("bombole_metano", legge = true),

    /** Il filtro della fase gassosa. All'inizio era uno solo per tutte e due, da qui il codice. */
    FILTRI_GPL("filtri_gpl"),
    FILTRO_GPL_LIQUIDO("filtro_gpl_liquido"),
    VALVOLE_GPL("valvole_gpl"),
    RIDUTTORE_GPL("riduttore_gpl"),
    GOMME_INVERNALI("gomme_invernali"),
    GOMME_ESTIVE("gomme_estive"),
    ;

    companion object {
        /** Lavori scritti dall'utente: hanno un nome, e non si uniscono mai tra loro. */
        const val PERSONALE = "personale"

        fun di(codice: String): Lavoro? = entries.firstOrNull { it.codice == codice }
    }
}
