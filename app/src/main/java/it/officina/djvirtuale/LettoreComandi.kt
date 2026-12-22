package it.officina.djvirtuale

import android.content.Context
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Il lettore come lo vedono i comandi esterni (auto, cuffie, notifica, schermata di blocco).
 *
 * Molte auto mandano "avanti veloce" / "indietro veloce" invece di "brano successivo / precedente":
 * qui li trasformiamo sempre in cambio di brano. Anche "indietro" va sempre al brano precedente
 * (non ricomincia il brano in corso). Ogni comando ricevuto viene annotato, così l'app può
 * mostrare gli ultimi arrivati (menu ⋮ → "Ultimi comandi ricevuti") per capire cosa manda l'auto.
 */
class LettoreComandi(private val context: Context, lettore: Player) : ForwardingPlayer(lettore) {

    override fun seekToNext() { annota("brano successivo"); super.seekToNextMediaItem() }
    override fun seekToNextMediaItem() { annota("brano successivo"); super.seekToNextMediaItem() }
    override fun seekForward() { annota("avanti veloce → brano successivo"); super.seekToNextMediaItem() }

    override fun seekToPrevious() { annota("brano precedente"); super.seekToPreviousMediaItem() }
    override fun seekToPreviousMediaItem() { annota("brano precedente"); super.seekToPreviousMediaItem() }
    override fun seekBack() { annota("indietro veloce → brano precedente"); super.seekToPreviousMediaItem() }

    override fun play() { annota("play"); super.play() }
    override fun pause() { annota("pausa"); super.pause() }
    override fun seekTo(positionMs: Long) { annota("spostamento nel brano"); super.seekTo(positionMs) }

    /** I comandi "avanti / indietro" risultano sempre disponibili, anche al primo o all'ultimo brano. */
    override fun getAvailableCommands(): Player.Commands =
        super.getAvailableCommands().buildUpon()
            .addAll(
                Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
            )
            .build()

    override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)

    private fun annota(comando: String) = annota(context, comando)

    companion object {
        const val CHIAVE = "ultimo_comando"
        private const val QUANTI = 8

        /** Aggiunge un comando in cima all'elenco degli ultimi ricevuti (uno per riga). */
        @Synchronized
        fun annota(context: Context, comando: String) {
            val ora = SimpleDateFormat("HH:mm:ss", Locale.ITALY).format(Date())
            val p = Volume.impostazioni(context)
            val righe = listOf("$ora · $comando") + p.getString(CHIAVE, "").orEmpty().lines().filter { it.isNotBlank() }
            p.edit().putString(CHIAVE, righe.take(QUANTI).joinToString("\n")).apply()
        }
    }
}
