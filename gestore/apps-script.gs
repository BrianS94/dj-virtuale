// ============================================================
// GESTORE RICHIESTE + DJ VIRTUALE — Google Apps Script
// Va incollato AL POSTO del vecchio codice in:
// Foglio "Lista canzoni lindy" → Estensioni → Apps Script (sostituisci tutto).
//
// Cosa fa:
// 1. Il sito (playlist-hangar) aggiunge le richieste nella scheda "Da approvare".
// 2. Spunti la casella "Approva" → qualche secondo dopo l'ultima spunta tutte le righe
//    spuntate passano insieme in "Approvate" (puoi spuntarne quante vuoi di fila),
//    con il nome file suggerito "Canzone - Artista", e ti arriva un'email con il link YouTube.
//    (Funziona anche se incolli a mano una riga in "Approvate".)
// 3. Il DJ virtuale legge le approvate e scrive "Sul telefono: sì/no".
// ============================================================

var SCHEDA_DA_APPROVARE = "Da approvare";
var SCHEDA_APPROVATE = "Approvate";

// "Da approvare": A Data e ora, B Nome, C Canzone / Link, poi la colonna "Approva"
// (trovata dal suo titolo, così funziona anche se aggiungi o togli colonne).
var DA_COL_RICHIESTA = 3;
// "Approvate": A Titolo, B Link, C Nome file, D Sul telefono, E YouTube (link del video o ricerca)
var INTESTAZIONI_APPROVATE = ["Titolo", "Link", "Nome file (Canzone - Artista)", "Sul telefono", "YouTube"];
var COL_TITOLO = 1, COL_LINK = 2, COL_NOME_FILE = 3, COL_SUL_TELEFONO = 4, COL_CERCA = 5;

// Secondi di attesa dopo l'ultima spunta: finché continui a spuntare, le righe non si muovono.
var ATTESA_SPUNTE_SECONDI = 5;

// Nomi file già presenti sul telefono per le canzoni approvate finora (preparati da Claude).
var NOMI_GIA_PRONTI = {
  "Shoo Fly Pie": "Shoo Fly Pie - Jonathan Stout and His Campus Five",
  "Is You Is Or Is You Ain't My Baby - Naomi & Her Handsome Devils": "Is You Is Or Is You Ain't My Baby - Naomi & Her Handsome Devils",
  "5-10-15 Hours": "5-10-15 Hours - Blue Harlem",
  "Hallelujah! I Love Him So": "Hallelujah! I Love Him So - Blue Harlem",
  "The Chords - Sh Boom": "Sh-Boom - The Chords",
  "Swingin' on Nothin'": "Swingin' On Nothin' - Jonathan Stout and His Campus Five",
  "Massachusetts": "Massachusetts - Jonathan Stout and His Campus Five",
  "Doin' at the Doing": "Doin' At The Doing - Jonathan Stout and His Campus Five",
  "Shake That Thing": "Shake That Thing - Preservation Hall Jazz Band",
  "one scotch one bourbon one beer  amos milburn": "One Scotch, One Bourbon, One Beer - Amos Milburn",
  "Take It Easy Greasy - Naomi & Her Handsome Devils": "Take It Easy Greasy - Naomi & Her Handsome Devils",
  "Like It Is": "Like It Is - Andreas Sobczyk Quartett",
  "Ella Fitzgerald - Solid as a Rock (feat. Sy Oliver's Orchestra)": "Solid As A Rock - Ella Fitzgerald",
  "How Come": "How Come - Steve Lucky & The Rhumba Bums",
  "Teardrops from My Eyes": "Teardrops From My Eyes - Ruth Brown",
  "Satchel Mouth Baby": "Satchel Mouth Baby - Catherine Russell",
  "Stockholm Swing All Stars - Doodlin' - Imogena Records": "Doodlin' - Stockholm Swing All Stars",
  "On Revival Day (Mono)": "On Revival Day - LaVern Baker",
  "Vem vet?": "Vem Vet - Lisa Ekdahl",
  "Oomph Fa Fa": "Oomph Fa Fa - Jonathan Stout and His Campus Five",
  "Sixteen Tons": "Sixteen Tons - Tennessee Ernie Ford",
  "King Size Papa - Julia Lee": "King Size Papa - Julia Lee",
  "Ella Fitzgerald - Smooth sailing": "Smooth Sailing - Ella Fitzgerald",
  "Splanky (Remix) (1994 Remaster)": "Splanky - Count Basie",
  "LUCKY MILLINDER ~ APOLLO JUMP ~ 1941": "Apollo Jump - Lucky Millinder",
  "Four Clefs - I Like Pie, I Like Cake": "I Like Pie, I Like Cake - Four Clefs",
  "Nina Simone - My Baby Just Cares For Me (1958)": "My Baby Just Cares For Me - Nina Simone",
  "Elvis Presley - Return To Sender (Official Audio)": "Return To Sender - Elvis Presley",
  "The Four Tops-I Can't Help Myself (Sugar Pie, Honey Bunch)": "I Can't Help Myself (Sugar Pie, Honey Bunch) - The Four Tops",
  "Beyond the Sea": "Beyond The Sea - Bobby Darin",
  "Cheek To Cheek": "Cheek To Cheek - Ella Fitzgerald",
  "Tippin' In (Digitally Mastered - September 1991)": "Tippin' In - Erskine Hawkins",
  "Fever": "Fever - Peggy Lee",
  "The Wanderer": "The Wanderer - Dion",
  "In the Mood": "In The Mood - Release",
  "I've Got You Under My Skin": "I've Got You Under My Skin - Tony Bennett",
  "Why Don't You Do Right (Get Me Some Money Too)": "Why Don't You Do Right - Peggy Lee",
  "Between The Devil & The Deep Blue Sea": "Between The Devil & The Deep Blue Sea - Paolo Nutini",
  "Wynonie Harris - Lovin' Machine": "Lovin' Machine - Wynonie Harris",
  "Just Because You Can": "Just Because You Can - Catherine Russell",
  "Caro Emerald - Completely": "Completely - Caro Emerald",
  "As Long As I Live": "As Long As I Live - Catherine Russell",
  "Frankie And Johnnie": "Frankie And Johnnie - Sam Cooke",
  "Wynonie Harris - Keep On Churnin' (Til The Butter Come)": "Keep On Churnin' (Til The Butter Come) - Wynonie Harris",
  "I'm Having A Good Time (Album Version)": "I'm Having A Good Time - Alberta Hunter",
  "Hey Bartender": "Hey Bartender - Floyd Dixon",
  "Ain't That A Shame": "Ain't That A Shame - Fats Domino",
  "I'm Coming Virginia": "I'm Coming Virginia - Barbara Lea",
  "Rocket 69": "Rocket 69 - Todd Rhodes",
  "Goody Goody - Naomi & Her Handsome Devils": "Goody Goody - Naomi & Her Handsome Devils",
  "Shufflin & Rollin' - Buddy Johnson": "Shufflin' & Rollin' - Buddy Johnson",
  "Let the Good Times Roll": "Let The Good Times Roll - Sam Butera & The Witnesses",
  "Shorty Long With Manny Albam And His Orchestra - Burnt Toast And Black Coffee (RCA Victor)": "Burnt Toast And Black Coffee - Shorty Long",
  "Milk And Water": "Milk And Water - Amos Milburn",
  "I Can't Believe That You're In Love With Me": "I Can't Believe That You're In Love With Me - Catherine Russell",
  "Don't Take My Whiskey Away from Me": "Don't Take My Whiskey Away From Me - Wynonie Harris",
  "Oopin' Doopin' Doopin'": "Oopin' Doopin' Doopin' - Little George Smith",
  "Drip Drop": "Drip Drop - The Drifters",
  "Pink Martini - Sympathique [HD]": "Sympathique - Pink Martini",
  "Shout, Sister, Shout": "Shout, Sister, Shout - Sister Rosetta Tharpe",
  "The Andrews Sisters - Bei mir bist du shein (Album Version)": "Bei Mir Bist Du Schön - The Andrews Sisters",
  "Sixty Minute Man": "Sixty Minute Man - The Dominoes",
  "Stray Cats - Stray Cat Strut": "Stray Cat Strut - Stray Cats",
  "Heebie Jeebies": "Heebie Jeebies - Bobby Short",
  "Daddy Daddy": "Daddy Daddy - Ruth Brown",
  "Mama He Treats Your Daughter Mean": "Mama He Treats Your Daughter Mean - Ruth Brown",
  "Count Basie/Joe Williams - Alright,Okay,You Win": "Alright, Okay, You Win - Count Basie & Joe Williams",
  "Do Some War Work, Baby (Remastered)": "Do Some War Work, Baby - Cootie Williams"
};

// Canzoni già sul telefono che mancavano in "Approvate": titolo YouTube, link, nome file.
var CANZONI_DEL_TELEFONO = [
  ["I’m Walkin’", "https://www.youtube.com/watch?v=PaPYuUMLFIM", "I'm Walkin' - Fats Domino"],
  ["Boogie Man", "https://www.youtube.com/watch?v=2x-xqjrp-f0", "Boogie Man - Sid Phillips"],
  ["That's Where My Money Goes", "https://www.youtube.com/watch?v=dXH8lH1MKoM", "That's Where My Money Goes - Indigo Swing"],
  ["Moonlight Savings Time", "https://www.youtube.com/watch?v=F6WzyPpiR9w", "Moonlight Savings Time - Hannah Gill"],
  ["I Know How To Do It - Naomi & Her Handsome Devils", "https://www.youtube.com/watch?v=0LBUfJQfMdQ", "I Know How To Do It - Naomi & Her Handsome Devils"],
  ["You Need to Rock", "https://www.youtube.com/watch?v=khTkiB9yDZc", "You Need To Rock - Reverent Juke"],
  ["Eva Cassidy - Wade in the Water", "https://www.youtube.com/watch?v=9-hKDYQ6F54", "Wade In The Water - Eva Cassidy"],
  ["Je veux", "https://www.youtube.com/watch?v=Z7cuTnbF-2c", "Je Veux - Zaz"],
  ["Bill Bailey Won't You Please Come Home", "https://www.youtube.com/watch?v=3HwqMIpv-As", "Bill Bailey Won't You Please Come Home - Ella Fitzgerald"],
  ["I Just Want To Make Love To You (Remastered)", "https://www.youtube.com/watch?v=i4_We_kmuVc", "I Just Want To Make Love To You - Etta James"],
  ["I Can't Stop Now", "https://www.youtube.com/watch?v=aP4IFAVsWbg", "I Can't Stop Now - Blue Harlem"],
  ["Swing, Brother, Swing", "https://www.youtube.com/watch?v=l_H4jrPUdl8", "Swing, Brother, Swing - Brooks Prumo Orchestra"],
  ["Pennies From Heaven - Naomi & Her Handsome Devils", "https://www.youtube.com/watch?v=LADvXQ2yVFg", "Pennies From Heaven - Naomi & Her Handsome Devils"],
  ["What Did She Do ?", "https://www.youtube.com/watch?v=TL935XZVRgA", "What Did She Do - Reverent Juke"],
  ["Pass The Bounce", "https://www.youtube.com/watch?v=4GlHmJQomqo", "Pass The Bounce - Brooks Prumo Orchestra"],
  ["Sweet Vanilla", "https://www.youtube.com/watch?v=MMlCFV6GqCA", "Sweet Vanilla - Le Dancing Pepa Swing Band"],
  ["Walk'em", "https://www.youtube.com/watch?v=BiXvVOpnz3g", "Walk 'Em - Swing Shouters"],
  ["Nosey Joe", "https://www.youtube.com/watch?v=7PjXGoHdssU", "Nosey Joe - Bull Moose Jackson"],
  ["Black Coffee", "https://www.youtube.com/watch?v=h2R5ifRlhAk", "Black Coffee - Le Dancing Pepa Swing Band"]
];

// ------------------------------------------------------------
// DA ESEGUIRE UNA VOLTA (si può rieseguire senza problemi): in Apps Script scegli "configura" dal menu in alto e premi ▶ Esegui.
// Prepara le colonne, compila i nomi file delle approvate e attiva lo spostamento automatico.
// ------------------------------------------------------------
function configura() {
  var ss = SpreadsheetApp.getActiveSpreadsheet();
  var da = trovaScheda(SCHEDA_DA_APPROVARE) || ss.getSheets()[0];
  var colApprova = colonnaApprova(da);
  da.getRange(1, colApprova).setValue("Approva").setFontWeight("bold");
  mettiCaselle(da, colApprova);

  var ok = trovaScheda(SCHEDA_APPROVATE) || ss.insertSheet(SCHEDA_APPROVATE);
  // Riga di intestazione (la scheda finora non l'aveva)
  if (String(ok.getRange(1, 1).getValue()).trim() !== INTESTAZIONI_APPROVATE[0]) ok.insertRowBefore(1);
  ok.getRange(1, 1, 1, INTESTAZIONI_APPROVATE.length).setValues([INTESTAZIONI_APPROVATE]).setFontWeight("bold");
  ok.setFrozenRows(1);
  sistemaRigheRovinate(ok);
  importaCanzoniDelTelefono(ok);
  for (var r = 2; r <= ok.getLastRow(); r++) {
    if (!String(ok.getRange(r, COL_TITOLO).getValue()).trim()) continue;
    var nomeFile = String(ok.getRange(r, COL_NOME_FILE).getValue()).trim();
    if (!nomeFile) {
      completaRiga(ok, r, false);
    } else {
      // Rieseguendo "configura" si aggiorna solo la colonna YouTube.
      ok.getRange(r, COL_CERCA).setValue(linkYouTube(String(ok.getRange(r, COL_LINK).getValue()).trim(), nomeFile));
    }
  }

  ScriptApp.getProjectTriggers().forEach(function (t) {
    if (t.getHandlerFunction() === "quandoModificato") ScriptApp.deleteTrigger(t);
  });
  ScriptApp.newTrigger("quandoModificato").forSpreadsheet(ss).onEdit().create();
  // Sposta anche le righe rimaste spuntate ma mai passate in "Approvate".
  spostaSpuntate();
  Logger.log("Configurazione completata");
}

/** Toglie le righe del tutto vuote in "Approvate" e rimette il titolo dove è rimasto solo il nome file. */
function sistemaRigheRovinate(ok) {
  if (ok.getLastRow() < 2) return;
  var colonne = Math.max(ok.getLastColumn(), INTESTAZIONI_APPROVATE.length);
  var righe = ok.getRange(2, 1, ok.getLastRow() - 1, colonne).getValues();
  for (var i = righe.length - 1; i >= 0; i--) {
    var vuota = righe[i].every(function (v) { return !String(v).trim(); });
    if (vuota) {
      ok.deleteRow(i + 2);
    } else if (!String(righe[i][COL_TITOLO - 1]).trim() && String(righe[i][COL_NOME_FILE - 1]).trim()) {
      ok.getRange(i + 2, COL_TITOLO).setValue(righe[i][COL_NOME_FILE - 1]);
    }
  }
}

/** Aggiunge in "Approvate" le canzoni del telefono che non ci sono ancora (confronto per link YouTube). */
function importaCanzoniDelTelefono(ok) {
  var presenti = {};
  if (ok.getLastRow() > 1) {
    ok.getRange(2, COL_LINK, ok.getLastRow() - 1, 1).getValues().forEach(function (r) {
      var id = idVideo(r[0]);
      if (id) presenti[id] = true;
    });
  }
  CANZONI_DEL_TELEFONO.forEach(function (c) {
    if (presenti[idVideo(c[1])]) return;
    ok.appendRow([c[0], c[1], c[2], "no", c[1]]);
  });
}

/** Codice del video da un link YouTube (quello dopo "v=" o dopo "youtu.be/"). */
function idVideo(link) {
  var m = String(link).match(/(?:v=|youtu\.be\/)([\w-]{11})/);
  return m ? m[1] : "";
}

// ------------------------------------------------------------
// Richieste dal sito (e aggiornamenti dal DJ virtuale)
// ------------------------------------------------------------
function doPost(e) {
  try {
    var data = JSON.parse(e.postData.contents);

    // Il DJ virtuale comunica quali brani approvati ha già sul telefono.
    if (data.azione === "sul_telefono") return risposta(aggiornaSulTelefono(data.titoli || []));

    // Richiesta dal sito
    var canzone = (data.canzone || "").trim();
    var nome = (data.nome || "").trim();
    if (!canzone) return risposta({ ok: false, errore: "Canzone vuota" });

    var da = trovaScheda(SCHEDA_DA_APPROVARE) || SpreadsheetApp.getActiveSpreadsheet().getSheets()[0];
    var colApprova = colonnaApprova(da);
    var riga = [adesso(), nome || "—", canzone];
    while (riga.length < colApprova - 1) riga.push("");
    riga.push(false);
    da.appendRow(riga);
    mettiCaselle(da, colApprova);
    return risposta({ ok: true });
  } catch (err) {
    return risposta({ ok: false, errore: err.message });
  }
}

// Il DJ virtuale legge l'elenco delle canzoni approvate.
function doGet(e) {
  var ok = trovaScheda(SCHEDA_APPROVATE);
  var elenco = [];
  if (ok && ok.getLastRow() > 1) {
    var righe = ok.getRange(2, 1, ok.getLastRow() - 1, COL_NOME_FILE).getValues();
    righe.forEach(function (r) {
      var titolo = String(r[COL_TITOLO - 1]).trim();
      if (!titolo) return;
      var nomeFile = String(r[COL_NOME_FILE - 1]).trim() || titolo;
      elenco.push({ titolo: nomeFile, richiesta: titolo, link: linkYouTube(String(r[COL_LINK - 1]).trim(), nomeFile) });
    });
  }
  return risposta({ ok: true, approvate: elenco });
}

// ------------------------------------------------------------
// Azione automatica quando modifichi il foglio
// ------------------------------------------------------------
function quandoModificato(e) {
  var scheda = e.range.getSheet();
  var nome = scheda.getName().trim().toLowerCase();

  // Spunta "Approva" in "Da approvare" → la riga passa tra le approvate.
  var colApprova = nome === SCHEDA_DA_APPROVARE.toLowerCase() ? colonnaApprova(scheda) : 0;
  if (colApprova && e.range.getColumn() <= colApprova && e.range.getLastColumn() >= colApprova) {
    // Ogni spunta fa partire questa funzione. Aspettiamo qualche secondo: se nel frattempo arriva
    // un'altra spunta ci pensa quella, così solo l'ultima sposta tutte le righe insieme.
    var memoria = PropertiesService.getScriptProperties();
    var gettone = Utilities.getUuid();
    memoria.setProperty("ultimaSpunta", gettone);
    Utilities.sleep(ATTESA_SPUNTE_SECONDI * 1000);
    if (memoria.getProperty("ultimaSpunta") !== gettone) return;
    spostaSpuntate();
    return;
  }

  // Riga incollata a mano in "Approvate" → completiamo nome file, stato e link di ricerca.
  if (nome === SCHEDA_APPROVATE.toLowerCase() && e.range.getColumn() <= COL_LINK) {
    for (var r = Math.max(2, e.range.getRow()); r <= e.range.getLastRow(); r++) {
      if (String(scheda.getRange(r, COL_TITOLO).getValue()).trim() &&
          !String(scheda.getRange(r, COL_NOME_FILE).getValue()).trim()) {
        completaRiga(scheda, r, true);
      }
    }
  }
}

/**
 * Sposta in "Approvate" tutte le righe spuntate di "Da approvare".
 * Il lucchetto fa lavorare una sola esecuzione alla volta; le altre aspettano il loro turno.
 */
function spostaSpuntate() {
  var lucchetto = LockService.getScriptLock();
  lucchetto.waitLock(120000);
  var spostate = [];
  try {
    var da = trovaScheda(SCHEDA_DA_APPROVARE);
    var ok = trovaScheda(SCHEDA_APPROVATE);
    righeSpuntate(da).forEach(function (r) {
      var link = /^https?:\/\//i.test(r.richiesta) ? r.richiesta : "";
      var info = link ? infoVideo(link) : {};
      var titolo = info.titolo || r.richiesta;
      var nomeFile = NOMI_GIA_PRONTI[titolo] || nomeSuggerito(titolo, link, info);
      // La riga si ricerca di nuovo subito prima di spostarla: intanto il foglio può essere cambiato.
      var attuale = righeSpuntate(da).filter(function (x) { return x.impronta === r.impronta; })[0];
      if (!attuale) return;
      // Prima si scrive la riga completa, poi si toglie la richiesta: così non si perde niente.
      ok.appendRow([titolo, link, nomeFile, "no", linkYouTube(link, nomeFile)]);
      da.deleteRow(attuale.riga);
      SpreadsheetApp.flush();
      spostate.push({ nomeFile: nomeFile, titolo: titolo, link: linkYouTube(link, nomeFile) });
    });
  } finally {
    lucchetto.releaseLock();
  }
  spostate.forEach(function (c) { mandaEmail(c.nomeFile, c.titolo, c.link); });
}

/** Righe di "Da approvare" con la spunta e una canzone scritta; l'impronta le riconosce se cambiano posto. */
function righeSpuntate(da) {
  if (da.getLastRow() < 2) return [];
  var colApprova = colonnaApprova(da);
  var trovate = [];
  da.getRange(2, 1, da.getLastRow() - 1, colApprova).getValues().forEach(function (r, i) {
    var richiesta = String(r[DA_COL_RICHIESTA - 1]).trim();
    if (r[colApprova - 1] !== true || !richiesta) return;
    trovate.push({ riga: i + 2, richiesta: richiesta, impronta: r.slice(0, DA_COL_RICHIESTA).map(String).join("|") });
  });
  return trovate;
}

/** Mostra le caselle nella colonna "Approva" senza cancellare le spunte già messe. */
function mettiCaselle(da, colApprova) {
  if (da.getLastRow() < 2) return;
  var regola = SpreadsheetApp.newDataValidation().requireCheckbox().build();
  da.getRange(2, colApprova, da.getLastRow() - 1, 1).setDataValidation(regola);
}

/** Compila nome file, "Sul telefono" e link di ricerca; se richiesto manda l'email. */
function completaRiga(scheda, riga, avvisa) {
  var titolo = String(scheda.getRange(riga, COL_TITOLO).getValue()).trim();
  var link = String(scheda.getRange(riga, COL_LINK).getValue()).trim();
  var nomeFile = NOMI_GIA_PRONTI[titolo] || nomeSuggerito(titolo, link, link ? infoVideo(link) : {});
  scheda.getRange(riga, COL_NOME_FILE).setValue(nomeFile);
  if (!String(scheda.getRange(riga, COL_SUL_TELEFONO).getValue()).trim()) scheda.getRange(riga, COL_SUL_TELEFONO).setValue("no");
  scheda.getRange(riga, COL_CERCA).setValue(linkYouTube(link, nomeFile));
  if (avvisa) mandaEmail(nomeFile, titolo, linkYouTube(link, nomeFile));
}

/**
 * Nome file suggerito "Canzone - Artista". Per un link YouTube legge titolo e canale del video
 * (solo queste informazioni, nessun download); per un testo scritto a mano lo ripulisce soltanto.
 */
function nomeSuggerito(titolo, link, info) {
  var t = pulisci(info.titolo || titolo);
  var autore = pulisci(String(info.autore || "").replace(/\s*-\s*Topic$/i, ""));
  // Una richiesta scritta a mano resta com'è: di solito è già "Canzone - Artista".
  if (!link) return t;
  var parti = t.split(/\s+-\s+/);
  if (parti.length === 2) {
    // Di solito su YouTube è "Artista - Canzone": lo giriamo, a meno che l'artista sia già in fondo.
    if (autore && chiaveParte(parti[1]).indexOf(chiaveParte(autore)) >= 0) return parti[0] + " - " + parti[1];
    return parti[1] + " - " + parti[0];
  }
  return autore ? t + " - " + autore : t;
}

/** Titolo e canale di un video. Se YouTube è momentaneamente occupato si riprova, fino a 3 volte. */
function infoVideo(link) {
  for (var tentativo = 1; tentativo <= 3; tentativo++) {
    try {
      var r = UrlFetchApp.fetch("https://www.youtube.com/oembed?format=json&url=" + encodeURIComponent(link), { muteHttpExceptions: true });
      var codice = r.getResponseCode();
      if (codice === 200) {
        var j = JSON.parse(r.getContentText());
        return { titolo: String(j.title || ""), autore: String(j.author_name || "") };
      }
      if (codice !== 429 && codice < 500) return {};
    } catch (err) {
      Logger.log("Titolo non letto (" + link + "): " + err.message);
    }
    if (tentativo < 3) Utilities.sleep(1000);
  }
  return {};
}

/** Toglie le scritte tra parentesi (Official Video, Remastered, HD…) e gli spazi doppi. */
function pulisci(t) {
  return String(t).replace(/\s*[\(\[][^\)\]]*[\)\]]/g, "").replace(/\s+/g, " ").trim();
}

/** Link del video se c'è, altrimenti la ricerca su YouTube del nome della canzone. */
function linkYouTube(link, nomeFile) {
  if (link) return link;
  return "https://www.youtube.com/results?search_query=" + encodeURIComponent(nomeFile);
}

function mandaEmail(nomeFile, richiesta, link) {
  var destinatario = Session.getEffectiveUser().getEmail();
  if (!destinatario) return;
  // Se l'email non parte (es. limite giornaliero di Google) la canzone è comunque già salvata.
  try {
    MailApp.sendEmail({
      to: destinatario,
      subject: "🎵 Nuova canzone approvata: " + nomeFile,
      htmlBody:
        "<p>Hai approvato <b>" + nomeFile + "</b>.</p>" +
        "<p>Richiesta originale: " + richiesta + "</p>" +
        "<p>▶ <a href='" + link + "'>Apri su YouTube</a></p>" +
        "<p>Salva il file con il nome <b>" + nomeFile + "</b> nella cartella della musica: " +
        "il DJ virtuale lo riconoscerà e segnerà «Sul telefono: sì». " +
        "Se preferisci un altro nome, correggilo nella colonna «Nome file» del foglio.</p>"
    });
  } catch (err) {
    Logger.log("Email non inviata per " + nomeFile + ": " + err.message);
  }
}

// ------------------------------------------------------------
// Aggiornamento dal DJ virtuale
// ------------------------------------------------------------
function aggiornaSulTelefono(titoli) {
  var ok = trovaScheda(SCHEDA_APPROVATE);
  if (!ok || ok.getLastRow() < 2) return { ok: true, aggiornate: 0 };
  var presenti = {};
  titoli.forEach(function (t) { presenti[chiave(t)] = true; });
  var n = ok.getLastRow() - 1;
  var righe = ok.getRange(2, 1, n, COL_NOME_FILE).getValues();
  var stati = righe.map(function (r) {
    var nomeFile = String(r[COL_NOME_FILE - 1]).trim() || String(r[COL_TITOLO - 1]).trim();
    return [nomeFile ? (presenti[chiave(nomeFile)] ? "sì" : "no") : ""];
  });
  ok.getRange(2, COL_SUL_TELEFONO, n, 1).setValues(stati);
  return { ok: true, aggiornate: n };
}

/**
 * Chiave per confrontare due titoli (stessa regola del DJ virtuale): senza parentesi,
 * solo lettere e numeri, e senza badare all'ordine "Canzone - Artista" / "Artista - Canzone".
 */
function chiave(t) {
  return String(t).replace(/\s*[\(\[][^\)\]]*[\)\]]/g, "").split(/\s+-\s+/)
    .map(chiaveParte).filter(function (p) { return p; }).sort().join("|");
}

function chiaveParte(p) {
  return String(p).toLowerCase().normalize("NFD").replace(/[^a-z0-9]/g, "");
}

// ------------------------------------------------------------
// Utilità
// ------------------------------------------------------------
/** Colonna con il titolo "Approva" nella prima riga; se non c'è, la prima colonna libera dopo C. */
function colonnaApprova(scheda) {
  var ultima = Math.max(scheda.getLastColumn(), DA_COL_RICHIESTA);
  var titoli = scheda.getRange(1, 1, 1, ultima).getValues()[0];
  for (var i = 0; i < titoli.length; i++) {
    if (String(titoli[i]).trim().toLowerCase() === "approva") return i + 1;
  }
  return ultima + 1;
}

function trovaScheda(nome) {
  var cercato = nome.toLowerCase();
  var schede = SpreadsheetApp.getActiveSpreadsheet().getSheets();
  for (var i = 0; i < schede.length; i++) {
    if (schede[i].getName().trim().toLowerCase() === cercato) return schede[i];
  }
  return null;
}

function adesso() {
  return Utilities.formatDate(new Date(), Session.getScriptTimeZone(), "dd/MM/yyyy HH:mm");
}

function risposta(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj)).setMimeType(ContentService.MimeType.JSON);
}
