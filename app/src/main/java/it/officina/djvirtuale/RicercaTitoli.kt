package it.officina.djvirtuale

import java.text.Normalizer

/**
 * Trova il brano chiesto a voce. Il testo arriva dal riconoscimento vocale, quindi può avere
 * piccoli errori ("sing sing sin"), parole mancanti o l'artista in fondo ("Je veux di Zaz"):
 * per questo confrontiamo la somiglianza e non il testo esatto.
 */
object RicercaTitoli {

    /** Sotto questa somiglianza (da 0 a 1) diciamo "non trovato", invece di suonare un brano a caso. */
    private const val SOGLIA = 0.75

    /** Paroline che si dicono ma non aiutano a riconoscere il brano. */
    private val DA_IGNORARE = setOf("di", "dei", "degli", "del", "by", "the", "and", "e", "a")

    /** Richieste generiche: chi le dice vuole musica, non un brano preciso. */
    private val GENERICHE = setOf(
        "", "musica", "la musica", "della musica", "la mia musica", "un po di musica", "music",
        "canzoni", "le canzoni", "le mie canzoni", "brani", "i brani", "i miei brani", "qualcosa"
    )

    /** Vero per "riproduci musica": nessun brano indicato. */
    fun soloMusica(richiesta: String): Boolean =
        semplice(senzaNomeApp(richiesta)).joinToString(" ") in GENERICHE

    /** Posizioni dei titoli ("Canzone - Artista") più simili alla richiesta; vuoto se nessuno somiglia. */
    fun trova(titoli: List<String>, richiesta: String): List<Int> {
        val testo = senzaNomeApp(richiesta)
        val cercate = parole(testo)
        if (cercate.isEmpty()) return emptyList()
        val punti = titoli.map { punteggio(testo, cercate, it) }
        val migliore = punti.maxOrNull() ?: return emptyList()
        if (migliore < SOGLIA) return emptyList()
        return punti.indices.filter { punti[it] >= migliore - 0.001 }
    }

    /** Toglie "su DJ virtuale" (o "con / in / da …") se l'assistente lo lascia nel testo. */
    fun senzaNomeApp(richiesta: String): String =
        richiesta.replace(Regex("\\s*\\b(su|con|in|da|on|with)?\\s*(l'app\\s+)?d\\.?\\s?j\\.?\\s+virtuale\\s*$", RegexOption.IGNORE_CASE), "").trim()

    private fun punteggio(testo: String, cercate: List<String>, titolo: String): Double {
        val parti = titolo.split(Regex("\\s+-\\s+")).map { parole(it) }.filter { it.isNotEmpty() }
        if (parti.isEmpty()) return 0.0
        val tutte = parti.flatten()
        // Richiesta uguale (o quasi) a canzone, artista, "canzone artista" o "artista canzone".
        val interi = parti + listOf(tutte, parti.reversed().flatten())
        val intero = maxOf(
            interi.maxOf { somiglianza(cercate.joinToString(""), it.joinToString("")) },
            // anche con le paroline, che nei titoli corti aiutano ("In the mud" → "In The Mood")
            somiglianza(semplice(testo).joinToString(""), semplice(titolo.substringBefore(" - ")).joinToString(""))
        )
        // Oppure solo alcune parole del titolo: le parole lunghe contano di più.
        val lettere = cercate.sumOf { it.length }
        val aParole = cercate.sumOf { c -> tutte.maxOf { somiglianza(c, it) } * c.length } / lettere
        return maxOf(intero, aParole * 0.9)
    }

    private fun parole(testo: String): List<String> {
        val tutte = semplice(testo)
        return tutte.filter { it !in DA_IGNORARE }.ifEmpty { tutte }
    }

    /** Parole minuscole, senza accenti, apostrofi e punteggiatura. */
    private fun semplice(testo: String): List<String> =
        Normalizer.normalize(testo.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+|['’]"), "")
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotEmpty() }

    /** 1 = uguali, 0 = del tutto diverse (distanza di Levenshtein rispetto alla lunghezza). */
    private fun somiglianza(a: String, b: String): Double {
        var prima = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val riga = IntArray(b.length + 1)
            riga[0] = i
            for (j in 1..b.length) {
                val costo = if (a[i - 1] == b[j - 1]) 0 else 1
                riga[j] = minOf(riga[j - 1] + 1, prima[j] + 1, prima[j - 1] + costo)
            }
            prima = riga
        }
        return 1.0 - prima[b.length].toDouble() / maxOf(a.length, b.length, 1)
    }
}
