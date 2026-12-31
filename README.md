# CantaCar

App Android per la manutenzione dell'auto: segni i lavori fatti e l'app dice qual è il prossimo e
quando. Sorella di [CantaCard](https://github.com/LoLler111/CantaCard).

In sviluppo: l'analisi con le schermate è in [`docs/analisi`](docs/analisi/index.html).

## Compilare

Servono JDK 21 e l'SDK Android.

```bash
./gradlew testDebugUnitTest assembleDebug
```

## Licenza

[GPL-3.0](LICENSE). Il carattere dei titoli è Baloo 2, con [licenza SIL OFL](fonts/OFL-Baloo2.txt).
Il libretto si legge con [Tesseract](https://github.com/tesseract-ocr/tesseract) e il suo modello italiano, tramite
[Tesseract4Android](https://github.com/adaptech-cz/Tesseract4Android): licenza Apache 2.0.
