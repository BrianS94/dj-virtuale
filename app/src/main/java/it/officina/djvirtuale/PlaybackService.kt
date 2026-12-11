package it.officina.djvirtuale

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Servizio che suona la musica anche quando l'app è chiusa o lo schermo è spento.
 * Mostra in automatico la notifica con i comandi (play, pausa, avanti, indietro).
 */
class PlaybackService : MediaSessionService() {

    private var sessione: MediaSession? = null

    override fun onCreate() {
        super.onCreate()

        val lettore = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true // si mette in pausa se arriva una chiamata
            )
            .setHandleAudioBecomingNoisy(true) // pausa se si staccano le cuffie
            .build()
        lettore.repeatMode = Player.REPEAT_MODE_ALL // finita la lista, ricomincia

        // Toccando la notifica si riapre l'app.
        val apriApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        sessione = MediaSession.Builder(this, lettore)
            .setSessionActivity(apriApp)
            .setCallback(object : MediaSession.Callback {
                // I brani arrivano dall'app con il loro indirizzo nel "mediaId":
                // qui lo trasformiamo nell'indirizzo da suonare.
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>
                ): ListenableFuture<MutableList<MediaItem>> {
                    val pronti = mediaItems.map { it.buildUpon().setUri(it.mediaId).build() }
                    return Futures.immediateFuture(pronti.toMutableList())
                }
            })
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = sessione

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Se l'app viene chiusa dalla lista delle app recenti e la musica è ferma,
        // chiudiamo anche il servizio. Se sta suonando, continua.
        val lettore = sessione?.player
        if (lettore == null || !lettore.playWhenReady || lettore.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        sessione?.run {
            player.release()
            release()
        }
        sessione = null
        super.onDestroy()
    }
}
