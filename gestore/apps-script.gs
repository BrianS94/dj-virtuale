// ============================================================
// GESTORE RICHIESTE + DJ VIRTUALE — Google Apps Script
// Va incollato al posto del vecchio codice in:
// Foglio Google → Estensioni → Apps Script (sostituisci tutto).
//
// Cosa fa:
// 1. Il sito (playlist-hangar) aggiunge le richieste nella scheda "Da approvare".
// 2. Spunti la casella "Approva" → la riga passa da sola nella scheda "Approvate",
//    con un titolo suggerito, e ti arriva un'email con i link per cercarla.
//    (Funziona anche se sposti la riga a mano con taglia/incolla.)
// 3. Il DJ virtuale legge le approvate e scrive "Sul telefono: sì/no".
// ============================================================

var SCHEDA_DA_APPROVARE = "Da approvare";
var SCHEDA_APPROVATE = "Approvate";
var INTESTAZIONI_DA_APPROVARE = ["Data e ora", "Nome", "Canzone / Link", "Approva"];
var INTESTAZIONI_APPROVATE = ["Data e ora", "Nome", "Canzone / Link", "Titolo (Canzone - Artista)", "Sul telefono", "Cerca su Bandcamp"];
// Colonne della scheda "Approvate" (A = 1)
var COL_RICHIESTA = 3, COL_TITOLO = 4, COL_SUL_TELEFONO = 5, COL_CERCA = 6;

// ------------------------------------------------------------
// DA ESEGUIRE UNA VOLTA SOLA: prepara le schede e attiva lo spostamento automatico.
// In Apps Script scegli "configura" dal menu in alto e premi ▶ Esegui.
// ------------------------------------------------------------
function configura() {
  var ss = SpreadsheetApp.getActiveSpreadsheet();
  var da = trovaScheda(SCHEDA_DA_APPROVARE);
  if (!da) {
    // Se non c'è ancora, usiamo la prima scheda (dove il sito scriveva finora).
    da = ss.getSheets()[0];
    da.setName(SCHEDA_DA_APPROVARE);
  }
  preparaIntestazioni(da, INTESTAZIONI_DA_APPROVARE);
  if (da.getLastRow() > 1) {
    da.getRange(2, 4, da.getLastRow() - 1, 1).insertCheckboxes();
  }
  preparaIntestazioni(trovaScheda(SCHEDA_APPROVATE) || ss.insertSheet(SCHEDA_APPROVATE), INTESTAZIONI_APPROVATE);

  // Attiva (una sola volta) l'azione automatica quando modifichi il foglio.
  ScriptApp.getProjectTriggers().forEach(function (t) {
    if (t.getHandlerFunction() === "quandoModificato") ScriptApp.deleteTrigger(t);
  });
  ScriptApp.newTrigger("quandoModificato").forSpreadsheet(ss).onEdit().create();
  Logger.log("Configurazione completata");
}

// ------------------------------------------------------------
// Richieste dal sito (e aggiornamenti dal DJ virtuale)
// ------------------------------------------------------------
function doPost(e) {
  try {
    var data = JSON.parse(e.postData.contents);

    // Il DJ virtuale comunica quali brani approvati ha già sul telefono.
    if (data.azione === "sul_telefono") {
      return risposta(aggiornaSulTelefono(data.titoli || []));
    }

    // Richiesta dal sito
    var canzone = (data.canzone || "").trim();
    var nome = (data.nome || "").trim();
    if (!canzone) return risposta({ ok: false, errore: "Canzone vuota" });

    var da = trovaScheda(SCHEDA_DA_APPROVARE) || SpreadsheetApp.getActiveSpreadsheet().getSheets()[0];
    preparaIntestazioni(da, INTESTAZIONI_DA_APPROVARE);
    da.appendRow([adesso(), nome || "—", canzone, false]);
    da.getRange(da.getLastRow(), 4).insertCheckboxes();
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
    var righe = ok.getRange(2, 1, ok.getLastRow() - 1, COL_SUL_TELEFONO).getValues();
    righe.forEach(function (r, i) {
      if (!String(r[COL_RICHIESTA - 1]).trim()) return;
      var titolo = String(r[COL_TITOLO - 1]).trim();
      if (!titolo) {
        // Riga spostata a mano senza titolo: lo completiamo ora.
        completaRiga(ok, i + 2, false);
        titolo = String(ok.getRange(i + 2, COL_TITOLO).getValue()).trim();
      }
      elenco.push({ titolo: titolo, richiesta: String(r[COL_RICHIESTA - 1]).trim() });
    });
  }
  return risposta({ ok: true, approvate: elenco });
}

// ------------------------------------------------------------
// Azione automatica quando modifichi il foglio
// ------------------------------------------------------------
function quandoModificato(e) {
  var scheda = e.range.getSheet();
  var nome = scheda.getName().toLowerCase();

  // Spunta "Approva" nella scheda "Da approvare" → la riga passa tra le approvate.
  if (nome === SCHEDA_DA_APPROVARE.toLowerCase() && e.range.getColumn() <= 4 && e.range.getLastColumn() >= 4) {
    var ok = trovaScheda(SCHEDA_APPROVATE);
    preparaIntestazioni(ok, INTESTAZIONI_APPROVATE);
    // Dal basso verso l'alto, così cancellare una riga non sposta le successive.
    for (var riga = e.range.getLastRow(); riga >= e.range.getRow(); riga--) {
      if (riga < 2 || scheda.getRange(riga, 4).getValue() !== true) continue;
      var v = scheda.getRange(riga, 1, 1, 3).getValues()[0];
      ok.appendRow([v[0], v[1], v[2]]);
      completaRiga(ok, ok.getLastRow(), true);
      scheda.deleteRow(riga);
    }
    return;
  }

  // Riga incollata a mano nella scheda "Approvate" → completiamo titolo, stato e link.
  if (nome === SCHEDA_APPROVATE.toLowerCase()) {
    for (var r = e.range.getRow(); r <= e.range.getLastRow(); r++) {
      if (r < 2) continue;
      var richiesta = String(scheda.getRange(r, COL_RICHIESTA).getValue()).trim();
      var titolo = String(scheda.getRange(r, COL_TITOLO).getValue()).trim();
      if (richiesta && !titolo) completaRiga(scheda, r, true);
    }
  }
}

/** Compila titolo suggerito, "Sul telefono" e link di ricerca; se richiesto manda l'email. */
function completaRiga(scheda, riga, avvisa) {
  var richiesta = String(scheda.getRange(riga, COL_RICHIESTA).getValue()).trim();
  var titolo = titoloSuggerito(richiesta);
  scheda.getRange(riga, COL_TITOLO).setValue(titolo);
  if (!scheda.getRange(riga, COL_SUL_TELEFONO).getValue()) scheda.getRange(riga, COL_SUL_TELEFONO).setValue("no");
  scheda.getRange(riga, COL_CERCA).setValue(linkRicerca("bandcamp", titolo));
  if (avvisa) mandaEmail(titolo, richiesta);
}

/**
 * Per un link YouTube legge il titolo del video (solo il titolo, nessun download)
 * e toglie le scritte inutili; per un testo scritto a mano lo lascia com'è.
 */
function titoloSuggerito(richiesta) {
  if (!/youtu\.?be/i.test(richiesta)) return richiesta;
  try {
    var r = UrlFetchApp.fetch("https://www.youtube.com/oembed?format=json&url=" + encodeURIComponent(richiesta), { muteHttpExceptions: true });
    if (r.getResponseCode() !== 200) return richiesta;
    var info = JSON.parse(r.getContentText());
    var titolo = String(info.title || "")
      .replace(/\s*[\(\[][^\)\]]*(official|video|audio|lyrics?|hd|hq|remaster(ed)?|album version|mono|stereo)[^\)\]]*[\)\]]/gi, "")
      .replace(/\s+/g, " ").trim();
    // YouTube scrive di solito "Artista - Canzone": lo giriamo in "Canzone - Artista".
    var parti = titolo.split(" - ");
    if (parti.length === 2) return parti[1].trim() + " - " + parti[0].trim();
    var autore = String(info.author_name || "").replace(/\s*-\s*Topic$/i, "").trim();
    return autore ? titolo + " - " + autore : titolo;
  } catch (err) {
    return richiesta;
  }
}

function linkRicerca(sito, titolo) {
  var q = encodeURIComponent(titolo);
  if (sito === "qobuz") return "https://www.qobuz.com/it-it/search?q=" + q;
  if (sito === "amazon") return "https://music.amazon.it/search/" + q;
  return "https://bandcamp.com/search?q=" + q;
}

function mandaEmail(titolo, richiesta) {
  var destinatario = Session.getEffectiveUser().getEmail();
  if (!destinatario) return;
  MailApp.sendEmail({
    to: destinatario,
    subject: "🎵 Nuova canzone da scaricare: " + titolo,
    htmlBody:
      "<p>Hai approvato <b>" + titolo + "</b>.</p>" +
      "<p>Richiesta originale: " + richiesta + "</p>" +
      "<p>Cercala qui:<br>" +
      "<a href='" + linkRicerca("bandcamp", titolo) + "'>Bandcamp</a> · " +
      "<a href='" + linkRicerca("qobuz", titolo) + "'>Qobuz</a> · " +
      "<a href='" + linkRicerca("amazon", titolo) + "'>Amazon Music</a></p>" +
      "<p>Salva il file con il nome <b>" + titolo + "</b> nella cartella della musica: " +
      "il DJ virtuale lo riconoscerà e segnerà «Sul telefono: sì».</p>"
  });
}

// ------------------------------------------------------------
// Aggiornamento dal DJ virtuale
// ------------------------------------------------------------
function aggiornaSulTelefono(titoli) {
  var ok = trovaScheda(SCHEDA_APPROVATE);
  if (!ok || ok.getLastRow() < 2) return { ok: true, aggiornate: 0 };
  var presenti = {};
  titoli.forEach(function (t) { presenti[normalizza(t)] = true; });
  var n = ok.getLastRow() - 1;
  var valori = ok.getRange(2, COL_TITOLO, n, 1).getValues();
  var stati = valori.map(function (r) {
    var t = String(r[0]).trim();
    return [t ? (presenti[normalizza(t)] ? "sì" : "no") : ""];
  });
  ok.getRange(2, COL_SUL_TELEFONO, n, 1).setValues(stati);
  return { ok: true, aggiornate: n };
}

/** Stessa regola del DJ virtuale per confrontare i titoli. */
function normalizza(t) {
  return String(t)
    .replace(/[’‘]/g, "'").replace(/？/g, "?")
    .replace(/\s+/g, " ").trim().toLowerCase();
}

// ------------------------------------------------------------
// Utilità
// ------------------------------------------------------------
function trovaScheda(nome) {
  var cercato = nome.toLowerCase();
  var schede = SpreadsheetApp.getActiveSpreadsheet().getSheets();
  for (var i = 0; i < schede.length; i++) {
    if (schede[i].getName().trim().toLowerCase() === cercato) return schede[i];
  }
  return null;
}

function preparaIntestazioni(scheda, intestazioni) {
  var attuali = scheda.getLastRow() === 0 ? [] : scheda.getRange(1, 1, 1, intestazioni.length).getValues()[0];
  intestazioni.forEach(function (testo, i) {
    if (!String(attuali[i] || "").trim()) scheda.getRange(1, i + 1).setValue(testo);
  });
  scheda.getRange(1, 1, 1, intestazioni.length).setFontWeight("bold");
  scheda.setFrozenRows(1);
}

function adesso() {
  return Utilities.formatDate(new Date(), Session.getScriptTimeZone(), "dd/MM/yyyy HH:mm");
}

function risposta(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj)).setMimeType(ContentService.MimeType.JSON);
}
