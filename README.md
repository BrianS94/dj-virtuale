# DJ virtuale

Lettore musicale per Android (Pixel 8a) che suona i brani di una cartella del telefono, in ordine o in modo casuale, anche in sottofondo.

## Scaricare l'app sul telefono

Apri questo link dal telefono:

**https://github.com/BrianS94/dj-virtuale/releases/latest/download/dj-virtuale.apk**

Il link porta sempre all'ultima versione. Ogni modifica al codice crea da sola un nuovo APK (scheda "Actions" del repository) e una nuova versione nella pagina "Releases".

## Come è fatta

- App Android nativa in Kotlin con Media3 (il lettore audio ufficiale di Android).
- La cartella si sceglie con la finestra standard di Android; l'app la ricorda.
- La musica continua con lo schermo spento grazie a un servizio con notifica (MediaSessionService).
- File principali: `app/src/main/java/it/officina/djvirtuale/`
  - `MainActivity.kt` schermata principale (elenchi, esclusioni, coda, anticipo, ricerca, rinomina)
  - `PlaybackService.kt` riproduzione in sottofondo e correzione del volume
  - `AnalisiVolume.kt` misura del volume percepito (EBU R128 / BS.1770)
  - `Volume.kt` misure salvate e impostazioni del volume uniforme (-14 LUFS)
  - `LettoreCartella.kt` ricerca dei file audio nella cartella
  - `RinominaFile.kt` rinomina dei file in "Canzone - Artista" secondo `app/src/main/assets/nomi_puliti.tsv`
  - `ComandiVocali.kt` e `RicercaTitoli.kt` brano chiesto a voce ("riproduci … su DJ virtuale")
  - `BraniAdapter.kt` elenchi dei brani (con filtro di ricerca)
- `app/firma-debug.jks` è una chiave di firma di prova, salvata apposta nel repository così ogni nuova versione si installa sopra la precedente.

## Caratteri e stile

Stile Art Déco / epoca swing (oro, bordeaux, nero caldo). Caratteri inclusi in `app/src/main/res/font/`: Limelight e Josefin Sans, da Google Fonts, con licenza SIL Open Font License (uso libero, anche dentro le app).

## Collegamento con il gestore delle richieste

Il sito delle richieste (playlist-hangar) scrive in un foglio Google tramite Apps Script. Il codice aggiornato dello script è in `gestore/apps-script.gs`: aggiunge la spunta "Approva", sposta le righe in "Approvate", suggerisce il titolo "Canzone - Artista", manda un'email con il link YouTube della canzone e risponde al DJ virtuale. L'app mostra le approvate che mancano nella scheda "Da scaricare" e scrive nel foglio "Sul telefono: sì/no". Nessun download automatico.
