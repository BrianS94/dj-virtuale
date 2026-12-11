package it.officina.djvirtuale

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer

/**
 * Collegamento con il gestore delle richieste (foglio Google "playlist-hangar" + Apps Script).
 * - legge l'elenco delle canzoni approvate;
 * - comunica quali di queste sono già sul telefono.
 * Tutte le funzioni vanno chiamate fuori dal thread principale (serve internet).
 */
object Gestore {

    /** Indirizzo dell'Apps Script del foglio (lo stesso usato dal sito delle richieste). */
    private const val INDIRIZZO =
        "https://script.google.com/macros/s/AKfycbzZ3rUbEa35u8QJvYjlyVRUeqrRZ631fCdbqqk3D_GG2nXQhkhI67wfwIaaaYl4zXZpxQ/exec"

    /** Una canzone approvata: nome file "Canzone - Artista", richiesta originale e link YouTube. */
    data class Approvata(val titolo: String, val richiesta: String, val link: String)

    /** Elenco delle approvate, oppure null se il gestore non risponde (niente internet, script vecchio…). */
    fun leggiApprovate(): List<Approvata>? = try {
        val json = JSONObject(chiama(INDIRIZZO, null))
        val elenco = json.optJSONArray("approvate") ?: return null
        (0 until elenco.length()).map {
            val o = elenco.getJSONObject(it)
            Approvata(o.optString("titolo"), o.optString("richiesta"), o.optString("link"))
        }.filter { it.titolo.isNotBlank() }
    } catch (e: Exception) {
        null
    }

    /** Comunica al foglio i titoli approvati presenti sul telefono ("Sul telefono: sì"). */
    fun segnalaSulTelefono(titoli: List<String>): Boolean = try {
        val corpo = JSONObject().put("azione", "sul_telefono").put("titoli", JSONArray(titoli))
        JSONObject(chiama(INDIRIZZO, corpo.toString())).optBoolean("ok")
    } catch (e: Exception) {
        false
    }

    /**
     * Chiave per confrontare due titoli (stessa regola dello script del foglio): senza parentesi,
     * solo lettere e numeri, e senza badare all'ordine "Canzone - Artista" / "Artista - Canzone".
     */
    fun chiave(titolo: String): String = titolo
        .replace(Regex("\\s*[(\\[][^)\\]]*[)\\]]"), "")
        .split(Regex("\\s+-\\s+"))
        .map { parte ->
            Normalizer.normalize(parte.lowercase(), Normalizer.Form.NFD).replace(Regex("[^a-z0-9]"), "")
        }
        .filter { it.isNotEmpty() }
        .sorted()
        .joinToString("|")

    /** GET (corpo nullo) o POST JSON; Google risponde con un rinvio che seguiamo a mano. */
    private fun chiama(indirizzo: String, corpo: String?): String {
        var url = URL(indirizzo)
        var metodoPost = corpo != null
        repeat(5) {
            val c = url.openConnection() as HttpURLConnection
            c.connectTimeout = 10_000
            c.readTimeout = 20_000
            c.instanceFollowRedirects = false
            if (metodoPost) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(corpo!!.toByteArray()) }
            }
            val codice = c.responseCode
            if (codice in 300..399) {
                url = URL(url, c.getHeaderField("Location"))
                metodoPost = false // dopo il rinvio la risposta si legge con un GET
                c.disconnect()
                return@repeat
            }
            return c.inputStream.bufferedReader().use { it.readText() }.also { c.disconnect() }
        }
        error("Troppi rinvii")
    }
}
