# CantaCar

App Android per la manutenzione dell'auto: aggiungi una o più auto, segni i lavori fatti e l'app dice
qual è il prossimo e quando. Motto: "Con CantaCar, il libretto canta!".
Sorella di CantaCard (`LoLler111/CantaCard`): stesso stile, stesso stack, codice riusabile.

Tieni questo file corto: qui solo regole e decisioni valide. Lo storico delle versioni va in
`docs/STORICO.md`, da leggere solo quando serve.

## Deciso dall'utente

- Più auto nella stessa app.
- I km si inseriscono a mano o con una foto al quadro strumenti.
- Dati dell'auto: **l'OCR del libretto di circolazione è la base, l'utente completa ciò che manca**.
- Un impianto GPL o metano montato dopo l'immatricolazione ha la **sua** partenza: data e km
  dell'installazione, non quelli dell'auto.
- Nome CantaCar; icona blu con faro giallo e luce posteriore rossa (già pronta in `app/src/main/res`).

Confermato il 30/12/2026:

- Piano **generico e modificabile**, senza database per modello e motore. Ogni intervallo salva la
  sua origine. **Va previsto un piano specifico in futuro**: potrà sostituire solo i valori generici,
  mai quelli scritti dall'utente.
- Principi di CantaCard, per ora tutti: funziona offline, nessun account, nessun backend, nessuna
  pubblicità né analytics, poche dipendenze, APK piccolo.
- `applicationId` = `io.github.loller111.cantacar` (definitivo), namespace `dev.cantacar`.
- Repo pubblico, licenza GPL-3.0 come CantaCard.
- Analisi approvata: `docs/analisi/index.html` (schermate, regole, casi di test, dati). Se differisce
  da questo file, vale questo file.
- Aspetto come nei mockup: testata blu, riquadri bianchi senza ombre, giallo = in scadenza, rosso solo
  = scaduto, titoli in Baloo 2, tema scuro.
- Con una sola auto l'app si apre sulla sua scheda, con due o più sul garage.
- "In scadenza" da 30 giorni o 1.000 km prima.
- Avvisi proposti dopo la prima auto, mai all'avvio: in scadenza, scaduto, promemoria km mensile.
- Costo facoltativo in ogni intervento, totale per anno nello storico.
- Auto venduta in archivio (storico leggibile, niente avvisi), eliminata nel cestino per 30 giorni.
- **Controllo aggiornamenti come CantaCard** (GitHub Releases, a ogni avvio, riga che apre il browser).
  Internet serve solo a questo. Per ora solo la versione GitHub, il Play Store più avanti.
- **Sincronizzazione su file come CantaCard**, anche su Drive via SAF, più la copia automatica di Android.
- **Cambio gomme stagionale** per chi lo fa: domanda quando si aggiunge l'auto, invernali entro il
  15/11, estive entro il 15/05, date modificabili.
- **Backup consigliato a ogni avvio** con una riga (mai una finestra) se ci sono modifiche non salvate;
  non compare con la sincronizzazione attiva.
- **OCR con Tesseract** (31/12/2026). La foto del libretto si scatta o **si sceglie dalla galleria**.
- **Il cambio si legge dal libretto** (pagina 3) e si propone già scelto, sempre da controllare.
- **Filtri GPL separati** (02/01/2027): fase gassosa ogni 15.000 km, fase liquida ogni 30.000.
- **«Rivedi gli intervalli»** (02/01/2027): tutti gli intervalli in fila, da confermare o cambiare, con chi lo
  dice: costruttore, officina o io. Senza obblighi di legge, gomme e lavori personali.
- **Km dal quadro dal vivo** (02/01/2027): si inquadra, i numeri letti diventano pulsanti e l'utente tocca quello
  giusto. Niente scatto.
- **Promemoria km con frequenza a scelta** (02/01/2027): 2 settimane, 1 mese (predefinito) o 3 mesi; si può spegnere.
- **Lettura della fattura** (02/01/2027): foto o PDF, riempie «Lavoro fatto». La foto si butta dopo la lettura: mai su disco,
  nelle copie o nella sincronizzazione.

## Aperto

- Lettura della fattura provata solo su fatture inventate: ne servono di vere, stampate e a mano, con i dati personali coperti.
- Quadro strumenti provato solo su immagini inventate: servono prove su quadri veri, soprattutto a rulli e di notte.
- Lettura provata su un solo libretto vero (Audi A1 del 2020): ne servono altri, di altre marche e anni.
- Decorrenza dei 10 anni del serbatoio GPL: da confermare con un installatore prima di pubblicare.

## Modello dati

```
Garage      auto[], letture[], componenti[], voci[], interventi[], eliminati (id -> quando)
Auto        id, nome, carburante (benzina | diesel | ibrida | elettrica | altro), marca?, modello?,
            targa?, telaio?, immatricolazione?, cilindrata?, potenzaKw?, codiceMotore?, cambio?,
            kmAnnui?, archiviata, eliminataIl?
Lettura     id, autoId, data, km, origine (mano | foto | intervento)
Componente  id, autoId, tipo (auto | gpl | metano | altro), nome?, dataInizio?, kmInizio?
Voce        id, autoId, componenteId, tipoLavoro, nome?, ogniKm?, ogniMesi?, scadenzaFissa?,
            origine (generico | utente | casa), fonte? (costruttore | officina | io), attiva, promemoriaSenzaIntervallo,
            statoIniziale (mai fatto | non lo so)
Intervento  id, autoId, data?, km?, voci[], descrizione?, costoCentesimi?, officina?, nota?, foto?
```

- Ogni elemento ha anche `updatedAt`: con `eliminati` serve alla sincronizzazione.
- GPL e metano sono sempre un componente, anche di fabbrica (inizio: immatricolazione, km 0).
- `fonte` è solo un'etichetta di un valore dell'utente: nel calcolo non conta. `casa` resta per il piano specifico futuro.
- «Va bene» su un valore generico lo rende dell'utente. Salvare il modulo senza cambiare niente no.
- "Fatto" non è uno stato: è un intervento.
- Assicurazione, bollo e simili sono voci con `tipoLavoro` = `personale`, mai unite tra loro.
- Un impianto tolto lascia le sue voci spente: danno il nome allo storico. Eliminata per sempre un'auto,
  in `eliminati` resta solo il suo id.
- Obbligatori per creare un'auto: nome, carburante, km attuali. Il resto si completa dopo.
- Ogni auto ha un componente `auto` (inizio: immatricolazione, km 0). GPL, metano, un motore o una
  batteria sostituiti sono altri componenti con il loro inizio.
- Stato iniziale di ogni voce: **fatto** (data e/o km), **mai fatto** (parte dall'inizio del
  componente) oppure **non lo so**. "Non lo so" e "mai fatto" sono cose diverse, non unirle.
- Persistenza come CantaCard: JSON con `org.json` + `AtomicFile`, lettura tollerante, campo
  `version`, test di compatibilità per ogni cambio di formato.

## Copia e sincronizzazione

- Un solo formato (`data/Copia.kt`): zip con `cantacar.json`, uguale a `garage.json` più `salvataIl`. Il
  cestino non entra nelle copie, nel file di sincronizzazione sì.
- **Ogni modifica mette `updatedAt` = adesso, ogni eliminazione scrive in `eliminati`**: senza, la
  sincronizzazione perde la modifica o fa tornare ciò che si è tolto.
- Unione (`data/Unione.kt`): stesso id, vince il più recente, a parità il telefono. Un'eliminazione vince
  solo se è successiva all'ultima modifica; per l'auto contano anche i suoi km e lavori.
- La stessa auto aggiunta a mano su due telefoni resta doppia: non si uniscono due storici da soli.
- Un file che non è di CantaCar, o scritto da un'app più recente, non si riscrive mai.
- Ripristino: «Aggiungi» riporta le auto mancanti e completa le altre; «Sostituisci tutto» lascia solo la copia.
- L'invito guarda le modifiche che c'erano all'avvio e si può chiudere fino all'avvio dopo. Tornare dal
  selettore di file non è un avvio; se i dati sono uguali alla copia ripristinata non c'è niente da salvare. Con la
  sincronizzazione attiva compare solo «Sincronizzazione ferma», se non riesce da 3 giorni o il file non va bene.
- La copia automatica di Android esclude `sync.xml`: il permesso sul file non passa a un altro telefono.

## Avvisi

- Un controllo al giorno verso le 10 con `AlarmManager`, senza WorkManager e senza sveglie esatte. Le regole
  sono in `avvisi/Regole.kt` (Kotlin puro), `avvisi/Avvisi.kt` è la parte Android.
- Ogni scadenza avvisa due volte: quando entra in scadenza e quando scade. Dopo un «Fatto» si ricomincia.
- Al massimo un avviso al giorno per auto: i lavori dello stesso giorno stanno insieme. Tacciono le auto in
  archivio o nel cestino e i lavori da verificare.
- Promemoria km: ultima lettura più vecchia della frequenza scelta (`Cadenza`), e poi a ogni frequenza, solo se c'è un lavoro a km. Se lo
  stesso giorno c'è una scadenza, passa al giorno dopo.
- Con la sincronizzazione attiva prima si rilegge il file: un lavoro segnato altrove non deve avvisare.
- Avvisi bloccati da Android: niente viene segnato come già detto.
- Si propongono con una riga dopo aver aggiunto un'auto; il permesso si chiede solo accendendoli.
- Un avviso resta sullo schermo per giorni: solo date e km, mai «domani» o «tra 21 giorni».
- Toccare un avviso con un modulo aperto non lo chiude.

## Calcolo delle scadenze (Kotlin puro, senza Android, tutto testato)

1. Partenza = ultimo intervento della voce; se "mai fatto", inizio del componente.
2. Scadenza km = km di partenza + `ogniKm`. Scadenza data = data di partenza + `ogniMesi`.
   Con tutte e due vince la prima che arriva.
3. "Non lo so" → stato "da verificare", **mai una data inventata**.
4. Se manca un dato di partenza (es. c'è la data ma non i km) si calcola solo la parte possibile.
5. Se due moduli riguardano lo stesso lavoro (candele: benzina e GPL) vale l'intervallo più corto,
   contato dall'ultimo cambio e non dall'installazione dell'impianto. Un valore scritto dall'utente
   vince su tutto.
6. Km stimati = ultima lettura + media giornaliera (dalle letture; con meno di due, dai km annui
   dichiarati). Media sulle letture degli ultimi 12 mesi, se coprono almeno 30 giorni; se mancano
   anche i km dichiarati, dalla lettura precedente più vicina. Sempre
   indicati come stima ("circa"), mai salvati come lettura.
7. Una lettura più bassa della precedente (per data, non per ordine di inserimento) si segnala e si
   chiede conferma.
8. Una scadenza di legge (serbatoio GPL, bombole, revisione) si vede sempre distinta da un consiglio.
9. Superato solo in stima: resta "in scadenza" e chiede i km. Scaduto solo con data passata o lettura vera.
10. I km di un intervento valgono anche come lettura.
11. Un "Fatto" chiude tutte le voci dello stesso `tipoLavoro`; con due intervalli dell'utente vale il più corto.
12. Revisione: 48 mesi dall'immatricolazione, poi 24 dall'ultima, sempre a fine mese.
13. Serbatoio GPL: 120 mesi dal collaudo, o dall'immatricolazione se di fabbrica; se sostituito riparte.
14. `scadenzaFissa` + `ogniMesi` = si ripete sempre in quel giorno (gomme, assicurazione). Dopo un
    intervento vale la prima data lontana almeno mezzo periodo.
15. Ordine: scaduti, in scadenza, altri per data stimata; "da verificare" in fondo, contati.
16. Legge con "non lo so": vale la prima scadenza (4 anni, 10 anni) solo se non è ancora passata.
17. "Mai fatto" per le candele parte dall'auto, anche con il GPL; per i lavori dell'impianto, dal montaggio.
18. I km di un vecchio intervento non completano mai quello nuovo, nemmeno se di uno dei due manca la data.
    «Fatto» senza km su un lavoro che va solo a km avvisa prima di salvare.
19. Una data scritta dall'utente senza ripetizione, una volta rispettata (fatto negli ultimi 6 mesi o dopo),
    chiede quella nuova.

Il codice è in `calcolo/`. I codici dei lavori (`Lavoro.codice`) sono salvati nei dati: non cambiano mai. `filtri_gpl` è
la fase gassosa; alle auto salvate prima si aggiunge la liquida leggendo il file (`GarageJson`).

Casi di test minimi:

- Impianto GPL a 45.000 km, filtro gassoso ogni 15.000, mai cambiato → 60.000. Cambiato a 58.000 → 73.000.
- Stesso impianto, filtro liquido ogni 30.000, mai cambiato → 75.000, anche se si cambia quello gassoso.
- Candele mai cambiate, auto a 40.000 km, intervallo GPL 20.000 → già scadute, da controllare.
- Olio ogni 15.000 km o 12 mesi: con pochi km vince la data, con molti km vincono i km.
- Serbatoio GPL collaudato il 10/03/2024 → 10/03/2034, qualunque sia l'immatricolazione.
- Serbatoio di fabbrica, immatricolata il 14/05/2019 → 14/05/2029.
- Candele cambiate a 44.000, GPL montato a 45.000 → 64.000.
- Immatricolata il 14/05/2019: revisione entro 31/05/2023; fatta il 09/05/2025 → entro 31/05/2027.
- Gomme invernali montate il 20/10/2026 → entro 15/11/2027.
- Montare il GPL non cambia la scadenza di olio, freni e filtro abitacolo.
- Due auto con gli stessi lavori non si influenzano.

## Piano generico (valori indicativi, DA RIVEDERE prima di pubblicare)

| Modulo | Lavoro | Ogni km | Ogni mesi |
|---|---|---|---|
| Motore termico | Olio e filtro olio | 15.000 | 12 |
| Motore termico | Filtro aria | 30.000 | - |
| Motore termico | Distribuzione, liquido di raffreddamento | nessun numero | nessun numero |
| Benzina | Candele | 60.000 | - |
| Diesel | Filtro gasolio | 60.000 | - |
| Tutte | Filtro abitacolo | 15.000 | 12 |
| Tutte | Liquido freni | - | 24 |
| Tutte | Controllo pastiglie e gomme | 15.000 | 12 |
| Cambio automatico | Olio cambio | nessun numero | nessun numero |
| GPL | Filtro fase gassosa | 15.000 | - |
| GPL | Filtro fase liquida | 30.000 | - |
| GPL | Candele | 20.000 | - |
| GPL | Controllo valvole (se il motore lo richiede) | 20.000 | - |
| GPL | Controllo riduttore | 100.000 | - |
| GPL | Sostituzione serbatoio (**legge**) | - | 120 dal collaudo |
| Metano | Revisione bombole (**legge**) | - | data letta dal cartellino |

- "Nessun numero" = promemoria "chiedi in officina l'intervallo per il tuo motore". **Sulla cinghia
  di distribuzione mai un numero generico**: un errore può rompere il motore.
- Elettrica: niente voci del motore termico. Ibrida: termico + voci comuni.
- Metano: la frequenza dipende dall'omologazione delle bombole (DGM o R110) e le norme sono cambiate
  ancora con il DM 12/03/2026 n. 98 (in vigore dal 24/06/2026). Nella prima versione l'utente inserisce la scadenza del cartellino, l'app non la calcola.
- Revisione: 4 anni dall'immatricolazione, poi ogni 2 anni. Bollo e assicurazione: scadenza inserita
  dall'utente (il bollo cambia per regione).
- Testo sempre visibile vicino al piano: intervalli indicativi, vale il libretto di manutenzione
  dell'auto e dell'impianto.
- **Niente scraping né copia in massa** da Haynes, Autodoc, erWin o simili: le banche dati sono protette.

## Aggiunta di un'auto

1. Scansiona il libretto, oppure inserisci a mano.
2. Scheda già compilata: campi letti pronti, dubbi evidenziati, mancanti vuoti. Si conferma sempre.
3. Domande su ciò che il libretto non dice: km attuali, km all'anno, cambio (se non letto) e, **sempre, anche se
   l'OCR legge "benzina"**, "Hai un impianto GPL o metano montato dopo?" con data del collaudo e km.
4. Cambio gomme stagionale: sì o no.
5. Ultimi lavori fatti, ognuno con "Non lo so" e "Mai fatto".
6. Piano pronto, con la prossima scadenza in evidenza.

Modificare i dati (`ModuloAuto.applica`) aggiunge o spegne solo i lavori che cambiano davvero: valori
dell'utente, lavori spenti a mano e storico non si toccano. Targa e telaio insoliti si segnalano, non
bloccano. Il modulo sopravvive alla chiusura dell'app da parte di Android.

## OCR

- Motore: **Tesseract** (Tesseract4Android da JitPack, modello `ita` negli asset), solo in `ocr/Motore.kt`. ML Kit
  leggeva poco meglio ma pesava di più e manda dati d'uso a Google.
- Strada: `Foto` → `Grigia` (pulizia, verso, pendenza) → `Motore` (parole con posizione, guidato da `Lettore`) → `leggiLibretto`
  (campi) → `ModuloAuto.compila`. Tutto tranne `Foto` e `Motore` è Kotlin puro e testato.
- Campi del libretto (codici europei): A targa, B prima immatricolazione, D.1 marca, D.3 modello,
  E telaio, P.1 cilindrata, P.2 potenza kW, P.3 carburante, P.5 tipo motore. (I) non è la prima immatricolazione.
- **Mai leggere, salvare o registrare nei log i campi C (nome e indirizzo).** Si buttano per primi; dal parser
  escono solo i campi di `Dato`. Senza i codici non si sa cosa è C: si chiede un'altra foto, non si indovina.
- La foto non va mai su disco: lo scatto resta in memoria, quella della galleria si legge da dove sta.
- Un campo sicuro ha codice, formato e fiducia buoni; targa, telaio e motore si leggono due volte e devono
  coincidere. Gli altri hanno il bordo giallo. Peggio di un campo vuoto c'è solo un errore dato per sicuro.
- Ciò che ha scritto l'utente non si sostituisce: resta e si mostra «Sul libretto leggo…». Una seconda foto
  completa la prima.
- Il modello si corregge con la marca (`AL` di un'Audi è `A1`) solo dove dopo la lettera ci va una cifra.
- La targa può essere stampata più in alto di `(A)`: si cerca anche lì intorno, solo nel formato italiano.
- Il cambio non ha un codice: `TIPO CAMBIO = MEC` a pagina 3, che basta anche da sola. Sigle non documentate (vista solo
  `MEC`): mai dato per sicuro.
- Il telaio ha 17 caratteri, non usa I, O, Q e finisce con 4 cifre. Targhe vecchie o straniere valgono dopo conferma.
- Il GPL aggiunto dopo può comparire solo su un'etichetta: P.3 può restare "benzina".
- Foto di libretti veri solo in `privato/` (ignorata da git). Mai nel repo, nei test o nelle issue.
- L'APK ha solo le librerie per arm64 e armv7. Release per l'emulatore: `-Pabi=x86_64`, mai da distribuire.

### Quadro strumenti

- Strada: `QuadroActivity` (CameraX dal vivo, solo la cornice) → `Motore.righe` e `leggiSegmenti` → `Quadro` (quali numeri
  proporre) → `FoglioKm`. `Segmenti` e `Quadro` sono Kotlin puro e testati. Nessuna immagine si salva.
- Tesseract non legge i display a sette segmenti: li legge `Segmenti.kt`. Una cifra dubbia scarta tutto il numero.
- A ogni immagine cambia la grandezza (`Vista`): così i contachilometri a rulli si leggono molto più spesso.
- Un numero si propone se torna: 2 volte se è credibile (da ultima lettura a 50.000 km oltre la stima), di più se è strano.
  Uno strano si vede comunque, perché può essere sbagliata l'ultima lettura.
- I pulsanti non cambiano mai posto. Il numero va nel campo e si salva solo con «Salva».
- Origine `foto` solo se il numero letto non viene cambiato a mano. Una lettura a mano o da foto dello stesso giorno si sostituisce.
- Prova su quadri finti: sull'emulatore `-camera-back imagefile:<file>`, riletto a ogni apertura della fotocamera.

### Fattura

- Strada: `Foto` (anche `Pdf`, prime 4 pagine) → `Lettore` con `DocumentoFattura` → `Grigia.senzaFili` → `leggiFattura` →
  `ModuloIntervento.compila`. `Fattura`, `DallaFattura` e `Grigia` sono Kotlin puro e testati.
- I fili delle tabelle si tolgono prima di leggere: attaccati alle lettere fanno perdere un lavoro su cinque.
- **Dal parser escono solo data, km, totale, officina, codici dei lavori e targa.** La zona del cliente si butta per prima:
  niente nome, indirizzo o codice fiscale, e nessuna riga della fattura come testo libero.
- Un totale è sicuro solo se lo confermano i conti (imponibile e IVA, somma delle righe) o una seconda copia.
- Nel dubbio un lavoro non si segna: uno segnato per sbaglio sposta la sua scadenza. «Consigliati», «da fare» e «prossimo» non valgono.
- Tesseract legge la stampa, non la scrittura: a mano di solito resta solo l'officina. Un numero con poca fiducia si lascia vuoto.
- La data di oggi proposta dall'app cede a quella della fattura; se questa non si legge, lo si dice sotto il campo.
- Una foto di sola grana (`soloGrana`) si rifiuta prima di leggerla, e dopo un minuto per pagina si smette: Tesseract ci
  girerebbe sopra per minuti. Vale anche per il libretto.
- La targa di un'altra auto si segnala (da 3 caratteri diversi), non blocca.

## Stack

Quello di CantaCard: Kotlin + Jetpack Compose (Material 3), un solo modulo `:app`, DI manuale, niente
Room, Hilt, Navigation, Coil o Retrofit. minSdk 26. Versioni di Gradle, AGP, Kotlin e librerie: prendere
quelle di `gradle/libs.versions.toml` di CantaCard, che già funzionano con l'Android Studio installato.

Da riusare da CantaCard, adattando: configurazione Gradle, R8 e firma, workflow GitHub Actions, backup
via SAF, scansione con CameraX, `FormSection`/`FormTextField`, cestino e "Annulla".

Palette: blu `#1F5FA8`, blu scuro `#123A6B`, corallo `#FF7A59`, giallo `#FFD166`, rosso `#E02D3C`.
Rosso solo per ciò che è scaduto.

## Pubblicazione

- Guida: `docs/RILASCIO.md`. Workflow `release.yml`, a mano e solo dal branch principale: firma con i segreti del repo,
  controlla la firma e crea `v<versionName>` con `CantaCar-<versionName>.apk`, che l'app propone a tutti.
- L'app **non scarica e non installa da sola**: apre il link nel browser. Con il permesso di installare, Play Protect
  segnalava CantaCard come dannosa.
- La chiave la crea e la tiene l'utente. Ogni versione alza `versionCode` e `versionName` e ha le sue note in
  `.github/release-notes/`.
- Gli APK di prova hanno la chiave di debug: una versione vera non si installa sopra, serve copia e ripristino.

## Fasi (un commit per fase, ognuna funzionante)

1. Scheletro, tema, icona, modello dati e salvataggio JSON.
2. Calcolo delle scadenze con tutti i test, senza interfaccia.
3. Auto inserite a mano, domande iniziali, moduli GPL e metano, elenco scadenze.
4. Interventi: "Fatto", storico, modifica degli intervalli, aggiornamento km, controllo aggiornamenti,
   lavori personali, archivio e cestino.
5. Backup, ripristino, invito all'avvio, sincronizzazione.
6. Stima dei km e notifiche.
7. OCR del libretto.
8. Foto del quadro strumenti (fatta) e della fattura (fatta); PDF dello storico per chi vende l'auto.

L'OCR arriva dopo l'inserimento a mano perché usa la stessa scheda di conferma. Alla fine della fase 4
l'app è già utile: provarla sulle auto vere prima di andare avanti.

Auto di prova principale: benzina con GPL montato dopo l'immatricolazione.

## Modo di lavorare

- Prima di ogni fase: descrivere in breve cosa si farà. Fermarsi e chiedere quando c'è una scelta non
  decisa qui.
- Testi dell'interfaccia in italiano, sempre in `res/values/strings.xml`.
- Ogni regola di calcolo nuova ha un test. Dopo ogni fase: test, build release, dimensione dell'APK.
- Quando l'utente conferma una proposta, spostarla in "Deciso dall'utente".
- Finestre e fogli con un campo di testo: il cursore si chiede solo quando la finestra è attiva, altrimenti la
  tastiera non si apre (vedi `FoglioKm`).
- Robolectric non vede tastiera, selettore di file e sveglie: prima di chiudere una fase provarle su un
  emulatore (senza KVM va con `-accel off`, lento).
- Ogni pagina aperta ha una `chiave` sua (`ui/App.kt`): con una fissa, dopo la fotocamera o un'altra app, il modulo successivo
  ritroverebbe i dati e l'id di quello prima e lo sovrascriverebbe.
- Mai leggere o scrivere nel repo chiavi di firma e password.
