# Pubblicare una versione

L'app controlla le [release di GitHub](https://github.com/LoLler111/CantaCar/releases) a ogni avvio. Se ce n'è una
più nuova mostra «Nuova versione»: toccandola il browser scarica l'APK e Android lo installa sopra, senza perdere i dati.

## Una volta sola: la chiave di firma

Android accetta un aggiornamento solo se è firmato con la stessa chiave. **Se la perdi non puoi più aggiornare l'app**:
tienine una copia in un posto sicuro, con la password. Non va mai nel repo, in una chat o in una issue.

Da PowerShell, su Windows con Android Studio. La password la chiede il comando: lunga, solo lettere e numeri.

```powershell
mkdir "$HOME\cantacar-keys"
```

```powershell
& "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe" -genkeypair -keystore "$HOME\cantacar-keys\cantacar-release.jks" -storetype PKCS12 -alias cantacar -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=LoLler111"
```

Questo copia la chiave negli appunti, nel formato per GitHub:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$HOME\cantacar-keys\cantacar-release.jks")) | Set-Clipboard
```

Poi su GitHub, in Settings → Secrets and variables → Actions → New repository secret:

| Nome | Valore |
|---|---|
| `CANTACAR_KEYSTORE_BASE64` | quello che hai negli appunti |
| `CANTACAR_STORE_PASSWORD` | la password della chiave |

Alla fine svuota gli appunti copiando qualcos'altro.

## Ogni versione

1. In `app/build.gradle.kts` alza `versionCode` (+1) e `versionName`. Per la 0.1.0 è già a posto.
2. Scrivi le novità in `.github/release-notes/v<versionName>.md`.
3. Porta tutto sul branch principale.
4. Su GitHub: Actions → Release → Run workflow. Anche dal telefono.

Il workflow rifà i test, firma, controlla che la firma sia quella della versione precedente e pubblica. Se qualcosa non
va si ferma prima di pubblicare.

## Dagli APK di prova

Gli APK `CantaCar-prova-*.apk` hanno una firma provvisoria: la prima versione vera non si installa sopra. Prima salva
una copia dei dati dall'app (Impostazioni), poi disinstalla la prova, installa quella vera e ripristina la copia.
