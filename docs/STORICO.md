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

## Fase 4: interventi, storico, archivio (30/12/2026, 0.1.0, mai pubblicata)

- «Aggiorna» i km, «Fatto» con più lavori insieme, costo, officina e nota, «Annulla» per 10 secondi,
  storico per anno con il totale, dettaglio di un lavoro con intervallo modificabile, lavori personali,
  lavori non seguiti, archivio e cestino, controllo aggiornamenti preso da CantaCard (permesso Internet).
- Logica senza Android in `data/Azioni.kt`, `modulo/ModuloIntervento.kt` e `modulo/ModuloVoce.kt`;
  percorso delle schermate in `ui/App.kt`.
- Corretto il calcolo: un «Fatto» con la sola data non prende più i km di un vecchio intervento senza data.
- Corretta la lettura del file: i lavori di un impianto tolto non si perdono più.
- Provata con Robolectric come la fase 3. Limite trovato: un campo di testo dentro una finestra
  (foglio o dialogo) blocca Robolectric, quindi il foglio dei km è provato solo in un riquadro equivalente.
- 139 test, APK release 1,4 MB.

## Fase 5: copia, ripristino, sincronizzazione (30/12/2026, 0.1.0, mai pubblicata)

- «Salva una copia», «Ripristina una copia» e «Sincronizza» nella pagina Impostazioni, invito all'avvio,
  «Hai una copia? Ripristinala» nella schermata di benvenuto.
- Da CantaCard arrivano il selettore di file e i tempi (2 s dopo una modifica, all'apertura). Diverso: una
  scrittura interrotta a metà si ripara da sola, un file di un'app più recente non si riscrive, una modifica
  nuova non interrompe uno scambio già partito.
- Logica senza Android in `data/Unione.kt`, `data/Copia.kt` e `data/Scambio.kt`, provata con due telefoni
  finti e un file in comune. `data/Copie.kt` e `data/Sync.kt` sono solo la parte Android.
- Provata con Robolectric come le fasi 3 e 4. Non ancora provata con Google Drive vero.
- 164 test, 7 regole di unione e ripristino rotte apposta e tutte scoperte. APK release 1,4 MB.
