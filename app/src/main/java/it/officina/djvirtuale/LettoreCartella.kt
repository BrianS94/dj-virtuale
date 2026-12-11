package it.officina.djvirtuale

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

/** Un brano trovato nella cartella. [estensione] è per esempio ".mp3" (vuota se non nota). */
data class Brano(val titolo: String, val uri: Uri, val estensione: String = "")

/**
 * Cerca tutti i file audio nella cartella scelta, sottocartelle comprese.
 */
object LettoreCartella {

    private val estensioniAudio = setOf(
        "mp3", "m4a", "aac", "flac", "ogg", "oga", "opus", "wav", "wma", "mka", "webm"
    )

    fun cercaBrani(context: Context, cartella: Uri): List<Brano> {
        val risultato = mutableListOf<Brano>()
        val idRadice = DocumentsContract.getTreeDocumentId(cartella)
        esplora(context, cartella, idRadice, risultato)
        return risultato.sortedBy { it.titolo.lowercase() }
    }

    private fun esplora(context: Context, albero: Uri, idCartella: String, risultato: MutableList<Brano>) {
        val figli = DocumentsContract.buildChildDocumentsUriUsingTree(albero, idCartella)
        val colonne = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        context.contentResolver.query(figli, colonne, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val nome = c.getString(1) ?: continue
                val tipo = c.getString(2) ?: ""
                if (tipo == DocumentsContract.Document.MIME_TYPE_DIR) {
                    esplora(context, albero, id, risultato)
                } else if (eAudio(nome, tipo)) {
                    val uri = DocumentsContract.buildDocumentUriUsingTree(albero, id)
                    val punto = nome.lastIndexOf('.')
                    val estensione = if (punto > 0) nome.substring(punto) else ""
                    risultato.add(Brano(nome.substringBeforeLast('.'), uri, estensione))
                }
            }
        }
    }

    private fun eAudio(nome: String, tipo: String): Boolean {
        if (tipo.startsWith("audio/")) return true
        return nome.substringAfterLast('.', "").lowercase() in estensioniAudio
    }
}
