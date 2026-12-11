package it.officina.djvirtuale

import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.media.audiofx.LoudnessEnhancer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Servizio che suona la musica anche quando l'app è chiusa o lo schermo è spento.
 * Mostra in automatico la notifica con i comandi (play, pausa, avanti, indietro).
 */
class PlaybackService : MediaSessionService() {

    private var sessione: MediaSession? = null
    private var lettore: ExoPlayer? = null
    /** Effetto di Android per alzare il volume oltre il 100% (per i brani registrati bassi). */
    private var amplificatore: LoudnessEnhancer? = null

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
        this.lettore = lettore

        // Volume uniforme: a ogni cambio di brano applichiamo la sua correzione.
        lettore.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = applicaVolume()
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                creaAmplificatore(audioSessionId)
                applicaVolume()
            }
        })
        creaAmplificatore(lettore.audioSessionId)
        // Se cambia l'interruttore o arriva la misura del brano in corso, aggiorniamo subito.
        Volume.impostazioni(this).registerOnSharedPreferenceChangeListener(cambioPreferenze)
        Volume.misure(this).registerOnSharedPreferenceChangeListener(cambioPreferenze)

        // Toccando la notifica si riapre l'app.
        val apriApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // I comandi esterni (auto, cuffie, notifica) passano da LettoreComandi.
        sessione = MediaSession.Builder(this, LettoreComandi(this, lettore))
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

    private val cambioPreferenze = SharedPreferences.OnSharedPreferenceChangeListener { _, chiave ->
        if (chiave == Volume.CHIAVE_ATTIVO || chiave == lettore?.currentMediaItem?.mediaId) applicaVolume()
    }

    private fun creaAmplificatore(idSessioneAudio: Int) {
        amplificatore?.release()
        amplificatore = try {
            LoudnessEnhancer(idSessioneAudio)
        } catch (e: Exception) {
            null // se il telefono non lo supporta, i brani bassi restano solo senza aumento
        }
    }

    /**
     * Applica la correzione del brano in corso:
     * - brano troppo forte: abbassiamo il volume del lettore;
     * - brano troppo basso: lo alziamo con l'amplificatore di Android.
     */
    private fun applicaVolume() {
        val p = lettore ?: return
        val chiave = p.currentMediaItem?.mediaId
        val lufs = chiave?.let { Volume.lufs(this, it) }
        val correzione = if (lufs != null && Volume.attivo(this)) Volume.correzioneDb(lufs) else 0f
        p.volume = if (correzione < 0) 10f.pow(correzione / 20f) else 1f
        amplificatore?.let { amp ->
            try {
                if (correzione > 0) {
                    amp.setTargetGain((correzione * 100).roundToInt()) // in millesimi di bel
                    amp.enabled = true
                } else {
                    amp.enabled = false
                }
            } catch (_: Exception) {}
        }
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
        Volume.impostazioni(this).unregisterOnSharedPreferenceChangeListener(cambioPreferenze)
        Volume.misure(this).unregisterOnSharedPreferenceChangeListener(cambioPreferenze)
        amplificatore?.release()
        amplificatore = null
        lettore = null
        sessione?.run {
            player.release()
            release()
        }
        sessione = null
        super.onDestroy()
    }
}
