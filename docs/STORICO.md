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

## Fase 6: stima dei km e avvisi (30/12/2026, 0.1.0, mai pubblicata)

- Avvisi delle scadenze e promemoria mensile dei km, con due interruttori nelle Impostazioni e due canali di
  Android. Proposti con una riga dopo aver aggiunto un'auto.
- Stima dei km anche nella scheda («letti il 20 novembre, oggi circa 72.700 km») se la lettura ha più di un
  mese. Le stime mostrate sono arrotondate a 50 km.
- Permessi nuovi: notifiche (chiesto solo accendendo gli avvisi) e avvio del telefono. Nessuna libreria in più.
- Provata con Robolectric: sveglia, avvisi, tocco, blocco di Android, lavoro segnato sull'altro telefono.
- 181 test, 9 regole degli avvisi rotte apposta e tutte scoperte. APK release 1,4 MB.

## Prove su un telefono virtuale (31/12/2026, 0.1.0, mai pubblicata)

- Prima volta con Android vero (9 e 14, emulatore): APK release, tastiera, selettore di file, sveglie, riavvio.
- Corretti: la testata usciva dallo schermo con la tastiera aperta (mancava `adjustResize`); il foglio dei km
  si apriva senza tastiera; dopo aver ripristinato una copia l'app invitava subito a salvarne un'altra;
  tornare dal selettore di file contava come un nuovo avvio; un lavoro aggiunto non dava conferma; l'app si
  chiudeva scegliendo un file su un telefono con l'app «File» disattivata.
- 9.500 tocchi casuali (`monkey`) senza altri crash. 182 test, APK release 1,4 MB. Mai provata su un telefono fisico.

## Fase 7: OCR del libretto (31/12/2026, 0.1.0, mai pubblicata)

- «Fotocamera» e «Galleria» in cima a «Nuova auto» e «Modifica i dati»: la scheda si compila, i dubbi hanno il
  bordo giallo, i dati mancanti si elencano. Tesseract scelto dall'utente dopo il confronto con ML Kit.
- Fotocamera con CameraX presa da CantaCard; galleria con il selettore di Android, senza permessi.
- La foto si pulisce, si gira e si raddrizza prima della lettura. Senza togliere la grana, una foto buia
  teneva occupato Tesseract 25 volte più di una buona.
- Prove con libretti inventati: 21 foto leggibili (anche storte di 10 gradi, girate o larghe 1.300 punti), 184 campi giusti
  su 189, nessun errore dato per sicuro. Le 6 foto buie e mosse non si leggono: l'app chiede di rifarle.
- Provata sull'emulatore (Android 9 e 14): permesso negato e concesso, scatto, galleria, rotazione, annullamento.
  Mai provata con un libretto vero né con una fotocamera vera.
- Librerie nuove: CameraX e Tesseract4Android. Permesso nuovo: fotocamera. 211 test, APK release 9,2 MB (era 1,4).

## Correzioni dopo la prova dell'utente (0.1.0, mai pubblicata)

- Audi A1 letta «AL»: per Audi, BMW e Citroën la cifra del modello scambiata per una lettera si corregge e si fa
  controllare.
- Primo libretto vero (Audi A1, modello MC 820 F), provato nell'app sull'emulatore e, con Tesseract sul PC, in sei versioni: pagina intera, metà, pagina 2 da
  sola, girata, storta e ritagliata male. Corretti la targa stampata più in alto del suo codice, a filo del
  riquadro, e il verso sbagliato quando il ritaglio prende un pezzo della pagina accanto.
- Cambio letto da «TIPO CAMBIO = MEC» a pagina 3, già scelto nel modulo ma sempre da controllare.
- Filtri GPL separati: fase gassosa ogni 15.000 km e fase liquida ogni 30.000, valori indicati dall'utente. Le auto già
  salvate ricevono il secondo da sole; se il vecchio «Filtri GPL» era già stato cambiato, la fase liquida è da verificare.
- Workflow «Release» e guida per pubblicare su GitHub, come CantaCard. Script provati con una chiave usa e getta; riga
  «Nuova versione» provata sull'emulatore con una release finta, fino all'apertura del browser. Nessuna release ancora.

## 0.1.0, 02/01/2027

- Prima versione pubblicata su GitHub, come anteprima. Chiave di firma creata dall'utente dal telefono, con Termux.

## 0.2.0

- «Rivedi gli intervalli» e «Chi lo dice?». Campo nuovo facoltativo `fonte` nelle voci: la 0.1.0 lo ignora e, se riscrive il
  file di sincronizzazione, lo toglie solo da lì; il telefono che ce l'ha lo tiene.
- Provata sull'emulatore (Android 9) sopra dati già salvati: conferma, modifica, valore mancante, riavvio, ritorno al
  generico, caratteri grandi. «Cambia» sta prima di «Va bene»: un doppio tocco non apre la modifica. 227 test, APK 9,2 MB.

## 0.3.0

- Km dal quadro strumenti, dal vivo: cornice, numeri letti come pulsanti fermi, scelta dell'utente. `Quadro` e `Segmenti` in
  Kotlin puro. Nessuna libreria né permesso nuovo.
- Tesseract non legge i display a sette segmenti (0 su 20): lettore scritto apposta.
- Misure su 80 quadri inventati, con tutta la catena dell'app e Tesseract sul PC (numero giusto tra i pulsanti entro 9
  immagini): schermi digitali 20 su 20, segmenti scuri 20, segmenti chiari 20, rulli 16. Con immagini mosse 20, 19, 20 e
  16; buie e sgranate 19, 19, 20 e 10. Mai provato con un quadro vero.
- Provata sull'emulatore (Android 9) con la fotocamera che mostra un'immagine: schermo digitale, segmenti, rulli, permesso
  negato e concesso, telefono girato, caratteri grandi, salvataggio. Corretto il foglio dei km, che restava invisibile se
  il telefono girava durante la lettura.
- Promemoria km ogni 2 settimane, 1 mese o 3 mesi. 245 test, APK 9,2 MB.

## 0.4.0

- Lettura della fattura in «Lavoro fatto»: fotocamera, galleria o PDF (`PdfRenderer` di Android, prime 4 pagine). Compila data,
  km, totale e officina e segna i lavori riconosciuti. Nessuna libreria né permesso nuovo; la foto si butta dopo la lettura.
- Il lettore del libretto è diventato generico (`Lettore`, `Documento`).
- Misure su fatture inventate, fotografate storte e in ombra, con tutta la catena dell'app e Tesseract sul PC. 60 stampate
  in quattro formati, di cui 40 generate dopo la prima messa a punto e usate per gli ultimi ritocchi: lavori 151 su 151 e nessuno di troppo, totale 60, data 60,
  officina 59, km 58; nessun errore dato per sicuro. 18 compilate a mano (con caratteri calligrafici, più ordinati di una scrittura vera):
  officina 18, lavori 37 su 54, totale 8, data 6, km 3. Mai provata con una fattura vera.
- Senza togliere i fili delle tabelle i lavori letti erano 48 su 55.
- Foto al buio, piena di grana: Tesseract ci passava minuti, anche con il libretto. Ora si rifiuta subito o dopo un minuto.
- Provata sull'emulatore (Android 9): PDF, galleria, fotocamera, foto storta, telefono girato durante la lettura, annullamento,
  foto che non è una fattura, seconda foto che completa la prima, caratteri grandi, salvataggio. 272 test, APK 9,3 MB.
- **Corretto un difetto delle versioni precedenti**: se durante «Lavoro fatto» o «Nuova auto» si apriva la fotocamera o un'altra
  app, il modulo successivo ripartiva con i dati e l'id di quello prima, e salvandolo lo sovrascriveva. Ora ogni pagina aperta
  ha una chiave sua.
