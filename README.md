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
  - `MainActivity.kt` schermata principale
  - `PlaybackService.kt` riproduzione in sottofondo
  - `LettoreCartella.kt` ricerca dei file audio nella cartella
  - `BraniAdapter.kt` elenco dei brani
- `app/firma-debug.jks` è una chiave di firma di prova, salvata apposta nel repository così ogni nuova versione si installa sopra la precedente.

## Caratteri e stile

Stile Art Déco / epoca swing (oro, bordeaux, nero caldo). Caratteri inclusi in `app/src/main/res/font/`: Limelight e Josefin Sans, da Google Fonts, con licenza SIL Open Font License (uso libero, anche dentro le app).
