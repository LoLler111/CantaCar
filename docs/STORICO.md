# Storico

## Fase 1: scheletro, tema, dati (30/12/2026, 0.1.0, mai pubblicata)

- Progetto Gradle, firma, R8 e workflow presi da CantaCard, con una sola variante (GitHub).
- Tema blu chiaro e scuro, icona, schermata di avvio, elenco auto essenziale. Il pulsante "Aggiungi
  un'auto di prova" c'è solo nella build di debug.
- Modello dati già pronto per la sincronizzazione (`id`, `updatedAt`, `eliminati`).
- Rispetto a CantaCard: un file letto solo in parte lascia una sola copia, non una a ogni avvio; un
  file illeggibile si sposta invece di copiarsi (funziona anche a memoria piena); prima si scrive su
  disco e poi si aggiorna lo schermo.

## Fase 2: calcolo delle scadenze (30/12/2026, senza schermate nuove)

- `calcolo/`: catalogo dei lavori, piano generico, stima dei km, scadenze ordinate con stato e motivo.
  Kotlin puro, 80 test in tutto.
- Tolto `giornoAnnuale` dal modello, mai pubblicato: basta `scadenzaFissa` con `ogniMesi`, che copre
  anche assicurazione e bollo.
- I km degli interventi si ricavano come letture invece di salvarli due volte.

## Fase 3: auto inserite a mano, scheda e garage (30/12/2026, 0.1.0, mai pubblicata)

- Modulo in tre passi (`modulo/ModuloAuto.kt` senza Android, `ui/modulo/ModuloScreen.kt`), scheda
  dell'auto, lavori da verificare, garage ordinato per urgenza, modifica dei dati.
- Si chiede l'ultima volta solo dei lavori di cui non si sa già la scadenza. Lavori dello stesso giorno e
  agli stessi km diventano un solo intervento.
- Frasi delle scadenze neutre ("da fare a 68.000 km, 3.400 km fa"): valgono per lavori maschili e femminili.
- Corretto il calcolo: i km annui dichiarati valgono più di una lettura vecchia di oltre un anno; "in
  scadenza" per i km si vede anche senza una stima.
- Font dei titoli con cifre e accenti (+17 KB). Tolto il pulsante "Aggiungi un'auto di prova".
- Provata con Robolectric in un progetto a parte (Android 8 e 16, tema scuro, caratteri al 160%,
  rotazione), non ancora su un telefono. APK release 1,2 MB.
