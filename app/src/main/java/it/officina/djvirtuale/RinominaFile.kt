package it.officina.djvirtuale

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

/**
 * Rinomina i file dei brani in "Canzone - Artista", usando l'elenco preparato a mano
 * in assets/nomi_puliti.tsv (nome attuale <TAB> nome nuovo).
 * I file che non sono nell'elenco restano come sono.
 */
object RinominaFile {

    /** Un file da rinominare: brano attuale e nuovo nome completo (con estensione). */
    data class Cambio(val brano: Brano, val nuovoNome: String)

    /** Esito: per ogni file rinominato, vecchio e nuovo indirizzo; più il numero di errori. */
    data class Esito(val rinominati: Map<String, String>, val errori: Int)

    /** Rende confrontabili i nomi: minuscole, spazi singoli, apostrofi e punti di domanda uniformi. */
    private fun normalizza(nome: String): String = nome
        .replace('’', '\'').replace('‘', '\'')
        .replace('？', '?')
        .replace("&amp;", "&").replace("&#39;", "'")
        .replace(Regex("\\s+"), " ")
        .trim()
        .lowercase()

    private fun caricaElenco(context: Context): Map<String, String> =
        context.assets.open("nomi_puliti.tsv").bufferedReader().useLines { righe ->
            righe.filter { it.isNotBlank() && !it.startsWith("#") }
                .mapNotNull { riga ->
                    val parti = riga.split('\t')
                    if (parti.size == 2) normalizza(parti[0]) to parti[1].trim() else null
                }
                .toMap()
        }

    /** Prepara l'elenco dei cambi, senza toccare nulla. */
    fun prepara(context: Context, brani: List<Brano>): List<Cambio> {
        val elenco = caricaElenco(context)
        return brani.mapNotNull { brano ->
            val nuovo = elenco[normalizza(brano.titolo)] ?: return@mapNotNull null
            if (nuovo == brano.titolo) return@mapNotNull null
            Cambio(brano, nuovo + brano.estensione)
        }
    }

    /** Esegue i cambi. Da chiamare fuori dal thread principale. */
    fun esegui(context: Context, cambi: List<Cambio>): Esito {
        val rinominati = mutableMapOf<String, String>()
        var errori = 0
        for (cambio in cambi) {
            try {
                val nuovoUri: Uri? = DocumentsContract.renameDocument(
                    context.contentResolver, cambio.brano.uri, cambio.nuovoNome
                )
                if (nuovoUri != null) rinominati[cambio.brano.uri.toString()] = nuovoUri.toString()
            } catch (e: Exception) {
                errori++ // per esempio esiste già un file con quel nome
            }
        }
        return Esito(rinominati, errori)
    }
}
