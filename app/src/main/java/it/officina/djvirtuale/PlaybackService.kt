package it.officina.djvirtuale

import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.media.audiofx.LoudnessEnhancer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Servizio che suona la musica anche quando l'app è chiusa o lo schermo è spento.
 * Mostra in automatico la notifica con i comandi (play, pausa, avanti, indietro).
 * È un MediaLibraryService perché l'assistente del telefono (Gemini / Assistente Google)
 * si collega solo alle app che offrono anche un "catalogo", pur vuoto come il nostro.
 */
class PlaybackService : MediaLibraryService() {

    private var sessione: MediaLibrarySession? = null
    /** Per cercare i brani nella cartella senza bloccare il telefono. */
    private val ricerche = Executors.newSingleThreadExecutor()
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
        sessione = MediaLibrarySession.Builder(this, LettoreComandi(this, lettore), rispondi)
            .setSessionActivity(apriApp)
            .build()
    }

    private val rispondi = object : MediaLibrarySession.Callback {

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

        // Una richiesta a voce arriva come un solo elemento senza indirizzo, con il testo da cercare.
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val richiesta = mediaItems.singleOrNull()
                ?.takeIf { it.mediaId.isEmpty() && it.requestMetadata.mediaUri == null }
                ?.requestMetadata
                ?: return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            val testo = ComandiVocali.testo(richiesta.searchQuery, richiesta.extras)
            val coda = ComandiVocali.codaDi(mediaSession.player)
            return Futures.submit(Callable {
                // Se non troviamo nulla l'errore annulla la richiesta e la musica resta com'è.
                val nuova = ComandiVocali.prepara(this@PlaybackService, testo, coda)
                    ?: throw UnsupportedOperationException("Brano non trovato: $testo")
                MediaSession.MediaItemsWithStartPosition(nuova.elementi, nuova.attuale, nuova.posizioneMs)
            }, ricerche)
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val radice = MediaItem.Builder()
                .setMediaId("radice")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(getString(R.string.app_name))
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .build()
                )
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(radice, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), params))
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

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = sessione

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
        ricerche.shutdown()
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
