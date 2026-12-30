# Storico

## Fase 1: scheletro, tema, dati (30/12/2026, 0.1.0, mai pubblicata)

- Progetto Gradle, firma, R8 e workflow presi da CantaCard, con una sola variante (GitHub).
- Tema blu chiaro e scuro, icona, schermata di avvio, elenco auto essenziale. Il pulsante "Aggiungi
  un'auto di prova" c'è solo nella build di debug.
- Modello dati già pronto per la sincronizzazione (`id`, `updatedAt`, `eliminati`).
- Rispetto a CantaCard: un file letto solo in parte lascia una sola copia, non una a ogni avvio; un
  file illeggibile si sposta invece di copiarsi (funziona anche a memoria piena); prima si scrive su
  disco e poi si aggiorna lo schermo.
