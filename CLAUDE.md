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
- **Prima l'analisi di tutta l'app con i mockup, poi lo sviluppo.**

## Proposto, da confermare con l'utente prima di scriverlo nel codice

- `docs/analisi/index.html`: analisi completa con 10 decisioni, schermate, regole di calcolo nuove,
  correzioni al modello dati e ordine delle fasi. **Finché l'utente non la approva non si scrive
  codice.** Dopo l'approvazione riportare qui le scelte valide.

## Aperto

- Motore OCR (vedi "OCR").
- Aspetto delle schermate: mockup nell'analisi, da approvare.
- Decorrenza dei 10 anni del serbatoio GPL: da confermare con un installatore prima di pubblicare.

## Modello dati

```
Auto        id, nome, marca?, modello?, targa?, telaio?, immatricolazione?, carburante,
            codiceMotore?, cambio?, kmAnnui?, updatedAt
Lettura     autoId, data, km, origine (mano | foto)
Componente  id, autoId, tipo (auto | gpl | metano | altro), nome, dataInizio, kmInizio
Voce        id, autoId, componenteId, tipoLavoro, ogniKm?, ogniMesi?, scadenzaFissa?,
            origine (generico | utente | casa), attiva, promemoriaSenzaIntervallo
Intervento  id, autoId, data?, km?, voci[], costo?, officina?, nota?, foto?
```

- Obbligatori per creare un'auto: nome, carburante, km attuali. Il resto si completa dopo.
- Ogni auto ha un componente `auto` (inizio: immatricolazione, km 0). GPL, metano, un motore o una
  batteria sostituiti sono altri componenti con il loro inizio.
- Stato iniziale di ogni voce: **fatto** (data e/o km), **mai fatto** (parte dall'inizio del
  componente) oppure **non lo so**. "Non lo so" e "mai fatto" sono cose diverse, non unirle.
- Persistenza come CantaCard: JSON con `org.json` + `AtomicFile`, lettura tollerante, campo
  `version`, test di compatibilità per ogni cambio di formato.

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
   dichiarati). Sempre indicati come stima ("circa"), mai salvati come lettura.
7. Una lettura più bassa della precedente si segnala e si chiede conferma.
8. Una scadenza di legge (serbatoio GPL, bombole, revisione) si vede sempre distinta da un consiglio.

Casi di test minimi:

- Impianto GPL a 45.000 km, filtri ogni 15.000, mai cambiati → 60.000. Cambiati a 58.000 → 73.000.
- Candele mai cambiate, auto a 40.000 km, intervallo GPL 20.000 → già scadute, da controllare.
- Olio ogni 15.000 km o 12 mesi: con pochi km vince la data, con molti km vincono i km.
- Serbatoio GPL collaudato il 10/03/2024 → 10/03/2034, qualunque sia l'immatricolazione.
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
| GPL | Filtri fase liquida e gassosa | 15.000 | - |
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
3. Domande su ciò che il libretto non dice: km attuali, km all'anno, cambio e, **sempre, anche se
   l'OCR legge "benzina"**, "Hai un impianto GPL o metano montato dopo?" con data del collaudo e km.
4. Ultimi lavori fatti, ognuno con "Non lo so" e "Mai fatto".
5. Piano pronto, con la prossima scadenza in evidenza.

## OCR

- Campi del libretto (codici europei): A targa, B prima immatricolazione, D.1 marca, D.3 modello,
  E telaio, P.1 cilindrata, P.2 potenza kW, P.3 carburante, P.5 tipo motore.
- **Mai leggere, salvare o registrare nei log i campi C (nome e indirizzo).** La foto si elimina
  appena finita la lettura e l'elaborazione resta sul telefono.
- Il telaio ha 17 caratteri e non usa I, O, Q. Controllare anche il formato della targa, accettando
  però le targhe vecchie o straniere dopo conferma.
- Il GPL aggiunto dopo può comparire solo su un'etichetta: P.3 può restare "benzina".
- Parser separato dal motore OCR (`testo + posizioni → campi`), testato con testi inventati.
- Motore da decidere **prima** della fase OCR. ML Kit è comodo e lavora sul telefono, ma invia a
  Google dati diagnostici sull'uso: va dichiarato nella "Sicurezza dei dati" del Play e contrasta
  con il principio "nessuna analytics". Confrontare ML Kit incluso, ML Kit via Play Services e
  Tesseract su peso dell'APK, precisione e privacy, poi chiedere all'utente.
- Foto di libretti veri solo in `privato/` (ignorata da git). Mai nel repo, nei test o nelle issue.

## Stack

Quello di CantaCard: Kotlin + Jetpack Compose (Material 3), un solo modulo `:app`, DI manuale, niente
Room, Hilt, Navigation, Coil o Retrofit. minSdk 26. Versioni di Gradle, AGP, Kotlin e librerie: prendere
quelle di `gradle/libs.versions.toml` di CantaCard, che già funzionano con l'Android Studio installato.

Da riusare da CantaCard, adattando: configurazione Gradle, R8 e firma, workflow GitHub Actions, backup
via SAF, scansione con CameraX, `FormSection`/`FormTextField`, cestino e "Annulla".

Palette: blu `#1F5FA8`, blu scuro `#123A6B`, corallo `#FF7A59`, giallo `#FFD166`, rosso `#E02D3C`.
Rosso solo per ciò che è scaduto.

## Fasi (un commit per fase, ognuna funzionante)

1. Scheletro, tema, icona, modello dati e salvataggio JSON.
2. Calcolo delle scadenze con tutti i test, senza interfaccia.
3. Auto inserite a mano, domande iniziali, moduli GPL e metano, elenco scadenze.
4. Interventi: "Fatto", storico, modifica degli intervalli.
5. Km: aggiornamento rapido, stima, notifiche delle scadenze.
6. Backup e ripristino.
7. OCR del libretto.
8. Foto del quadro strumenti e della fattura; PDF dello storico per chi vende l'auto.

L'OCR arriva dopo l'inserimento a mano perché usa la stessa scheda di conferma. Alla fine della fase 4
l'app è già utile: provarla sulle auto vere prima di andare avanti.

Auto di prova principale: benzina con GPL montato dopo l'immatricolazione.

## Modo di lavorare

- Prima di ogni fase: descrivere in breve cosa si farà. Fermarsi e chiedere quando c'è una scelta non
  decisa qui.
- Testi dell'interfaccia in italiano, sempre in `res/values/strings.xml`.
- Ogni regola di calcolo nuova ha un test. Dopo ogni fase: test, build release, dimensione dell'APK.
- Quando l'utente conferma una proposta, spostarla in "Deciso dall'utente".
- Mai leggere o scrivere nel repo chiavi di firma e password.
