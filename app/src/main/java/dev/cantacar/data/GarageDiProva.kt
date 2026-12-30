package dev.cantacar.data

import java.time.LocalDate

/** L'auto di prova principale, con dati inventati. Solo nelle build di debug. */
object GarageDiProva {
    fun aggiungi(garage: Garage, adesso: Long): Garage {
        val auto = Auto(
            id = Garage.nuovoId(),
            nome = "Panda di prova",
            carburante = Carburante.BENZINA,
            marca = "Fiat",
            modello = "Panda",
            immatricolazione = LocalDate.of(2019, 5, 14),
            updatedAt = adesso,
        )
        val gpl = Componente(
            id = Garage.nuovoId(),
            autoId = auto.id,
            tipo = TipoComponente.GPL,
            dataInizio = LocalDate.of(2024, 3, 10),
            kmInizio = 45_000,
            updatedAt = adesso,
        )
        val lettura = Lettura(Garage.nuovoId(), auto.id, LocalDate.of(2026, 12, 28), 71_400, updatedAt = adesso)
        return garage.conAuto(auto).con(gpl).con(lettura)
    }
}
