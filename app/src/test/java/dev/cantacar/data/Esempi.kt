package dev.cantacar.data

import java.time.LocalDate

/** Lo stesso garage di `compat/v0.1.0-garage.json`: usa tutti i campi. Dati inventati. */
internal object Esempi {
    private const val T = 1798600000000L

    val panda = Auto(
        id = "a1", nome = "Panda", carburante = Carburante.BENZINA, marca = "Fiat", modello = "Panda",
        targa = "ZZ999ZZ", telaio = "ZFA00000000000000", immatricolazione = LocalDate.of(2019, 5, 14),
        cilindrata = 1242, potenzaKw = 51, codiceMotore = "000A0000", cambio = Cambio.MANUALE, kmAnnui = 9000,
        updatedAt = T,
    )
    val vecchia = Auto(
        id = "a2", nome = "Vecchia", carburante = Carburante.DIESEL, archiviata = true, eliminataIl = T + 2, updatedAt = T + 1,
    )
    val gpl = Componente("g1", "a1", TipoComponente.GPL, "Impianto GPL", LocalDate.of(2024, 3, 10), 45_000, T)

    val garage = Garage(
        auto = listOf(panda, vecchia),
        letture = listOf(Lettura("l1", "a1", LocalDate.of(2026, 12, 28), 71_400, updatedAt = T)),
        componenti = listOf(Garage.componentePrincipale(panda), Garage.componentePrincipale(vecchia), gpl),
        voci = listOf(
            Voce("v1", "a1", "g1", "filtri_gpl", ogniKm = 15_000, statoIniziale = StatoIniziale.MAI_FATTO, updatedAt = T),
            Voce("v2", "a1", "a1-auto", "distribuzione", promemoriaSenzaIntervallo = true, updatedAt = T),
            Voce(
                "v3", "a1", "a1-auto", "gomme_invernali", ogniMesi = 12, scadenzaFissa = LocalDate.of(2027, 11, 15),
                origine = OrigineIntervallo.UTENTE, attiva = false, updatedAt = T,
            ),
            Voce(
                "v4", "a1", "a1-auto", "personale", nome = "Assicurazione", ogniMesi = 12,
                scadenzaFissa = LocalDate.of(2027, 2, 15), origine = OrigineIntervallo.CASA, updatedAt = T,
            ),
            // Nel file non c'è: la 0.1.0 aveva un solo lavoro per i due filtri, questo si aggiunge leggendo.
            Voce("v1-liquido", "a1", "g1", "filtro_gpl_liquido", ogniKm = 30_000, updatedAt = T),
        ),
        interventi = listOf(
            Intervento(
                "i1", "a1", LocalDate.of(2025, 7, 22), 58_000, listOf("v1"), costoCentesimi = 6_000,
                officina = "Officina", nota = "Tutto ok", foto = "i1.webp", updatedAt = T,
            ),
            Intervento("i2", "a1", descrizione = "Due gomme anteriori", updatedAt = T),
        ),
        eliminati = mapOf("x1" to 1798500000000L),
    )

    /** Lo stesso garage di `compat/v0.2.0-garage.json`: in più chi ha indicato un intervallo. */
    val garage020 = garage.copy(
        voci = garage.voci + Voce(
            "v5", "a1", "a1-auto", "olio_motore", ogniKm = 15_000, ogniMesi = 12,
            origine = OrigineIntervallo.UTENTE, fonte = Fonte.OFFICINA, updatedAt = T,
        ),
    )
}
