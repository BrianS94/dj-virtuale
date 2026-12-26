package it.officina.djvirtuale

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.Player

/**
 * Prepara la lista da suonare quando l'assistente del telefono chiede un brano
 * ("Ok Google, riproduci In the Mood su DJ virtuale").
 */
object ComandiVocali {

    /** La coda del lettore in un certo momento. */
    class Coda(val elementi: List<MediaItem>, val attuale: Int, val posizioneMs: Long)

    /** Da chiamare sul thread principale (il lettore si può leggere solo da lì). */
    fun codaDi(p: Player) = Coda(
        (0 until p.mediaItemCount).map { p.getMediaItemAt(it) },
        p.currentMediaItemIndex, p.currentPosition
    )

    /** Testo della richiesta; se manca, lo ricaviamo da titolo e artista indicati a parte. */
    fun testo(richiesta: String?, extra: Bundle?): String =
        richiesta?.takeIf { it.isNotBlank() }
            ?: listOfNotNull(
                extra?.getString(MediaStore.EXTRA_MEDIA_TITLE),
                extra?.getString(MediaStore.EXTRA_MEDIA_ARTIST)
            ).joinToString(" ")

    /**
     * La nuova coda, oppure null se il brano non c'è o è escluso (la musica allora resta com'è).
     * Legge la cartella: va chiamata fuori dal thread principale.
     */
    fun prepara(context: Context, richiesta: String, coda: Coda): Coda? {
        val nuova = try { cerca(context, richiesta, coda) } catch (e: Exception) { null }
        val esito = nuova?.elementi?.getOrNull(nuova.attuale)?.mediaMetadata?.title ?: "nessun brano"
        LettoreComandi.annota(context, "voce «${richiesta.ifBlank { "musica" }}» → $esito")
        return nuova
    }

    private fun cerca(context: Context, richiesta: String, coda: Coda): Coda? {
        val soloMusica = RicercaTitoli.soloMusica(richiesta)
        // "Riproduci musica": riprende la coda già pronta, se c'è.
        if (soloMusica && coda.elementi.isNotEmpty()) return coda

        val p = Volume.impostazioni(context)
        val cartella = Uri.parse(p.getString(Impostazioni.CARTELLA, null) ?: return null)
        val brani = LettoreCartella.cercaBrani(context, cartella)
        val esclusi = if (p.getBoolean(Impostazioni.ESCLUSIONI_ATTIVE, true)) {
            p.getStringSet(Impostazioni.ESCLUSI, emptySet()).orEmpty()
        } else emptySet()
        val casuale = p.getBoolean(Impostazioni.CASUALE, false)
        val ammessi = brani.filter { it.uri.toString() !in esclusi }
        if (ammessi.isEmpty()) return null

        if (soloMusica) {
            val ordine = if (casuale) ammessi.shuffled() else ammessi
            return Coda(ordine.map { it.elemento() }, 0, 0L)
        }

        // Se più brani somigliano allo stesso modo (es. solo il nome dell'artista) ne prendiamo uno a caso.
        val scelto = RicercaTitoli.trova(brani.map { it.titolo }, richiesta)
            .map { brani[it] }.filter { it in ammessi }.randomOrNull() ?: return null

        if (coda.elementi.isEmpty()) {
            return if (casuale) {
                Coda((listOf(scelto) + (ammessi - scelto).shuffled()).map { it.elemento() }, 0, 0L)
            } else {
                Coda(ammessi.map { it.elemento() }, ammessi.indexOf(scelto), 0L)
            }
        }
        // C'è già una serata in corso: il brano si sposta subito dopo quello attuale e parte.
        // Così gli altri restano in coda e nessuno viene ripetuto.
        val chiave = scelto.uri.toString()
        if (coda.elementi[coda.attuale].mediaId == chiave) return Coda(coda.elementi, coda.attuale, 0L)
        val prima = coda.elementi.take(coda.attuale + 1).filter { it.mediaId != chiave }
        val dopo = coda.elementi.drop(coda.attuale + 1).filter { it.mediaId != chiave }
        return Coda(prima + scelto.elemento() + dopo, prima.size, 0L)
    }
}

/** Nomi delle impostazioni salvate sul telefono, usate sia dalla schermata sia dai comandi vocali. */
object Impostazioni {
    const val CARTELLA = "cartella"
    const val ESCLUSI = "esclusi"
    const val ESCLUSIONI_ATTIVE = "esclusioni_attive"
    const val CASUALE = "casuale"
}
