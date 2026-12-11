package it.officina.djvirtuale

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

class MainActivity : AppCompatActivity() {

    private val preferenze by lazy { getSharedPreferences("impostazioni", MODE_PRIVATE) }

    private lateinit var testoCartella: TextView
    private lateinit var testoConteggio: TextView
    private lateinit var testoInRiproduzione: TextView
    private lateinit var testoModalita: TextView
    private lateinit var pulsantePlay: Button
    private lateinit var adapter: BraniAdapter

    private var brani: List<Brano> = emptyList()

    private var futuroController: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    // Finestra di Android per scegliere una cartella del telefono.
    private val sceltaCartella =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                // Chiediamo di poter rileggere la cartella anche dopo il riavvio dell'app.
                contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                preferenze.edit().putString("cartella", uri.toString()).apply()
                caricaBrani(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        title = getString(R.string.app_name)
        supportActionBar?.subtitle = getString(R.string.versione, BuildConfig.VERSION_NAME)

        testoCartella = findViewById(R.id.testoCartella)
        testoConteggio = findViewById(R.id.testoConteggio)
        testoInRiproduzione = findViewById(R.id.testoInRiproduzione)
        testoModalita = findViewById(R.id.testoModalita)
        pulsantePlay = findViewById(R.id.pulsantePlay)

        adapter = BraniAdapter { posizione -> suona(posizione, casuale = controller?.shuffleModeEnabled ?: false) }
        findViewById<RecyclerView>(R.id.elencoBrani).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = this@MainActivity.adapter
        }

        findViewById<Button>(R.id.pulsanteCartella).setOnClickListener { sceltaCartella.launch(null) }
        findViewById<Button>(R.id.pulsanteInOrdine).setOnClickListener { suona(0, casuale = false) }
        findViewById<Button>(R.id.pulsanteCasuale).setOnClickListener {
            if (brani.isNotEmpty()) suona(Random.nextInt(brani.size), casuale = true)
        }
        findViewById<Button>(R.id.pulsantePrecedente).setOnClickListener { controller?.seekToPrevious() }
        findViewById<Button>(R.id.pulsanteSuccessivo).setOnClickListener { controller?.seekToNext() }
        pulsantePlay.setOnClickListener {
            val c = controller ?: return@setOnClickListener
            if (c.isPlaying) c.pause() else c.play()
        }

        // Se una cartella era già stata scelta, la ricarichiamo da sola.
        val salvata = preferenze.getString("cartella", null)
        if (salvata != null && haPermesso(Uri.parse(salvata))) {
            caricaBrani(Uri.parse(salvata))
        } else {
            mostraCartella(null)
        }
    }

    override fun onStart() {
        super.onStart()
        // Ci colleghiamo al servizio che suona la musica.
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val futuro = MediaController.Builder(this, token).buildAsync()
        futuroController = futuro
        futuro.addListener({
            val c = try { futuro.get() } catch (e: Exception) { return@addListener }
            controller = c
            c.addListener(ascoltatore)
            aggiornaStato()
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onStop() {
        controller?.removeListener(ascoltatore)
        futuroController?.let { MediaController.releaseFuture(it) }
        futuroController = null
        controller = null
        super.onStop()
    }

    private val ascoltatore = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            aggiornaStato()
        }
    }

    private fun haPermesso(uri: Uri): Boolean =
        contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }

    private fun mostraCartella(uri: Uri?) {
        testoCartella.text = if (uri == null) {
            getString(R.string.nessuna_cartella)
        } else {
            val nome = Uri.decode(uri.lastPathSegment ?: "").substringAfter(':')
            getString(R.string.cartella_scelta, nome.ifBlank { "/" })
        }
    }

    private fun caricaBrani(uri: Uri) {
        mostraCartella(uri)
        testoConteggio.text = getString(R.string.ricerca_in_corso)
        lifecycleScope.launch {
            val trovati = try {
                withContext(Dispatchers.IO) { LettoreCartella.cercaBrani(this@MainActivity, uri) }
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, getString(R.string.errore_lettura), Toast.LENGTH_LONG).show()
                emptyList()
            }
            brani = trovati
            adapter.impostaBrani(trovati)
            testoConteggio.text = if (trovati.isEmpty()) {
                getString(R.string.nessun_brano)
            } else {
                resources.getQuantityString(R.plurals.brani_trovati, trovati.size, trovati.size)
            }
            aggiornaStato()
        }
    }

    /** Carica tutta la lista nel lettore e parte dal brano indicato. */
    private fun suona(posizione: Int, casuale: Boolean) {
        val c = controller
        if (c == null || brani.isEmpty() || posizione !in brani.indices) {
            if (brani.isEmpty()) {
                Toast.makeText(this, getString(R.string.prima_scegli_cartella), Toast.LENGTH_SHORT).show()
            }
            return
        }
        val elementi = brani.map { brano ->
            MediaItem.Builder()
                .setMediaId(brano.uri.toString())
                .setUri(brano.uri)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(brano.titolo).build())
                .build()
        }
        c.shuffleModeEnabled = casuale
        c.setMediaItems(elementi, posizione, 0L)
        c.prepare()
        c.play()
    }

    private fun aggiornaStato() {
        val c = controller
        val attuale = c?.currentMediaItem
        testoInRiproduzione.text = attuale?.mediaMetadata?.title?.toString()
            ?: getString(R.string.niente_in_riproduzione)
        pulsantePlay.text = getString(if (c?.isPlaying == true) R.string.pausa else R.string.play)
        testoModalita.text = getString(
            if (c?.shuffleModeEnabled == true) R.string.modalita_casuale else R.string.modalita_in_ordine
        )
        testoModalita.visibility = if (attuale == null) View.GONE else View.VISIBLE
        adapter.impostaInRiproduzione(attuale?.mediaId)
    }
}
