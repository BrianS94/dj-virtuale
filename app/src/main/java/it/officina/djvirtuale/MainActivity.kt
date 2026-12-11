package it.officina.djvirtuale

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.tabs.TabLayout
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

class MainActivity : AppCompatActivity() {

    private val preferenze by lazy { getSharedPreferences("impostazioni", MODE_PRIVATE) }

    private lateinit var pulsanteCartella: Button
    private var nomeCartella: String? = null
    private lateinit var testoConteggio: TextView
    private lateinit var testoInRiproduzione: TextView
    private lateinit var testoModalita: TextView
    private lateinit var testoSuggerimento: TextView
    private lateinit var testoTempo: TextView
    private lateinit var testoDurata: TextView
    private lateinit var barraAvanzamento: SeekBar
    private lateinit var pulsantePlay: Button
    private lateinit var interruttoreEsclusioni: MaterialSwitch
    private lateinit var schede: TabLayout
    private lateinit var elencoBrani: RecyclerView
    private lateinit var elencoCoda: RecyclerView
    private lateinit var adapterBrani: BraniAdapter
    private lateinit var adapterCoda: BraniAdapter

    /** Tutti i brani della cartella, in ordine alfabetico. */
    private var brani: List<Brano> = emptyList()
    /** Indirizzi dei brani esclusi (salvati sul telefono). */
    private var esclusi: MutableSet<String> = mutableSetOf()
    private var esclusioniAttive = true
    /** Riproduzione casuale: il mescolamento lo facciamo noi, così l'ordine è sempre visibile e controllabile. */
    private var casuale = false
    /** Ordine di riproduzione: per ogni riga della scheda "Ordine", la posizione nel lettore. */
    private var ordineCoda: List<Int> = emptyList()

    private var futuroController: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var ultimoBrano: String? = null
    private var trascinandoBarra = false
    private val gestoreTempo = Handler(Looper.getMainLooper())

    private val sceltaCartella =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                preferenze.edit().putString("cartella", uri.toString()).apply()
                caricaBrani(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val barraTitolo = findViewById<MaterialToolbar>(R.id.barraTitolo)
        setSupportActionBar(barraTitolo)
        supportActionBar?.title = getString(R.string.app_name)
        supportActionBar?.subtitle = getString(R.string.versione, BuildConfig.VERSION_NAME)

        pulsanteCartella = findViewById(R.id.pulsanteCartella)
        testoConteggio = findViewById(R.id.testoConteggio)
        testoInRiproduzione = findViewById(R.id.testoInRiproduzione)
        testoModalita = findViewById(R.id.testoModalita)
        testoSuggerimento = findViewById(R.id.testoSuggerimento)
        testoTempo = findViewById(R.id.testoTempo)
        testoDurata = findViewById(R.id.testoDurata)
        barraAvanzamento = findViewById(R.id.barraAvanzamento)
        pulsantePlay = findViewById(R.id.pulsantePlay)
        interruttoreEsclusioni = findViewById(R.id.interruttoreEsclusioni)
        schede = findViewById(R.id.schede)
        elencoBrani = findViewById(R.id.elencoBrani)
        elencoCoda = findViewById(R.id.elencoCoda)

        // Esclusioni salvate
        esclusi = (preferenze.getStringSet("esclusi", emptySet()) ?: emptySet()).toMutableSet()
        esclusioniAttive = preferenze.getBoolean("esclusioni_attive", true)
        casuale = preferenze.getBoolean("casuale", false)

        // Elenco "Tutti i brani"
        adapterBrani = BraniAdapter(
            modalitaCoda = false,
            alTocco = { pos -> toccoSuBrano(pos) },
            allaSpunta = { brano, spuntato -> cambiaEsclusione(brano, spuntato) }
        )
        elencoBrani.layoutManager = LinearLayoutManager(this)
        elencoBrani.adapter = adapterBrani

        // Elenco "Ordine di riproduzione"
        adapterCoda = BraniAdapter(modalitaCoda = true, alTocco = { pos -> toccoSuCoda(pos) })
        elencoCoda.layoutManager = LinearLayoutManager(this)
        elencoCoda.adapter = adapterCoda

        // Schede
        schede.addTab(schede.newTab().setText(R.string.scheda_brani))
        schede.addTab(schede.newTab().setText(R.string.scheda_coda))
        schede.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                mostraScheda()
                scorriAlBranoInRiproduzione()
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) = scorriAlBranoInRiproduzione()
        })

        // Interruttore generale
        interruttoreEsclusioni.isChecked = esclusioniAttive
        interruttoreEsclusioni.setOnCheckedChangeListener { _, attivo ->
            esclusioniAttive = attivo
            preferenze.edit().putBoolean("esclusioni_attive", attivo).apply()
            adapterBrani.impostaEsclusioni(esclusi, esclusioniAttive)
            aggiornaConteggio()
            mostraScheda()
            sincronizzaCoda()
        }
        adapterBrani.impostaEsclusioni(esclusi, esclusioniAttive)

        // Pulsanti
        pulsanteCartella.setOnClickListener { sceltaCartella.launch(null) }
        findViewById<Button>(R.id.pulsanteInOrdine).setOnClickListener {
            val coda = branidaSuonare()
            if (coda.isNotEmpty()) suona(coda, 0, casuale = false)
            else avvisaListaVuota()
        }
        findViewById<Button>(R.id.pulsanteCasuale).setOnClickListener {
            val coda = branidaSuonare()
            if (coda.isNotEmpty()) suona(coda, Random.nextInt(coda.size), casuale = true)
            else avvisaListaVuota()
        }
        findViewById<Button>(R.id.pulsantePrecedente).setOnClickListener { controller?.seekToPrevious() }
        findViewById<Button>(R.id.pulsanteSuccessivo).setOnClickListener { controller?.seekToNext() }
        pulsantePlay.setOnClickListener {
            val c = controller ?: return@setOnClickListener
            if (c.isPlaying) c.pause() else c.play()
        }

        // Barra di avanzamento: si può trascinare per spostarsi nel brano.
        barraAvanzamento.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, valore: Int, dalDito: Boolean) {
                if (dalDito) testoTempo.text = formattaTempo(valore.toLong())
            }
            override fun onStartTrackingTouch(sb: SeekBar) { trascinandoBarra = true }
            override fun onStopTrackingTouch(sb: SeekBar) {
                trascinandoBarra = false
                controller?.seekTo(sb.progress.toLong())
            }
        })

        mostraScheda()

        val salvata = preferenze.getString("cartella", null)
        if (salvata != null && haPermesso(Uri.parse(salvata))) {
            caricaBrani(Uri.parse(salvata))
        } else {
            mostraCartella(null)
        }
    }

    // Menu (⋮) in alto a destra: qui si cambia la cartella, operazione che si fa di rado.
    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_principale, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.menu_cartella) {
            sceltaCartella.launch(null)
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val futuro = MediaController.Builder(this, token).buildAsync()
        futuroController = futuro
        futuro.addListener({
            val c = try { futuro.get() } catch (e: Exception) { return@addListener }
            controller = c
            c.addListener(ascoltatore)
            ultimoBrano = null
            aggiornaCoda()
            aggiornaStato()
        }, ContextCompat.getMainExecutor(this))
        gestoreTempo.post(aggiornaTempo)
    }

    override fun onStop() {
        gestoreTempo.removeCallbacks(aggiornaTempo)
        controller?.removeListener(ascoltatore)
        futuroController?.let { MediaController.releaseFuture(it) }
        futuroController = null
        controller = null
        super.onStop()
    }

    private val ascoltatore = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) {
                aggiornaCoda()
            }
            aggiornaStato()
        }
    }

    // Aggiorna la barra di avanzamento due volte al secondo.
    private val aggiornaTempo = object : Runnable {
        override fun run() {
            aggiornaBarra()
            gestoreTempo.postDelayed(this, 500)
        }
    }

    // ---------------- Cartella e brani ----------------

    private fun haPermesso(uri: Uri): Boolean =
        contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }

    private fun mostraCartella(uri: Uri?) {
        // Il pulsante grande serve solo la prima volta; poi la cartella si cambia dal menu.
        pulsanteCartella.visibility = if (uri == null) View.VISIBLE else View.GONE
        nomeCartella = uri?.let { Uri.decode(it.lastPathSegment ?: "").substringAfter(':').ifBlank { "/" } }
        if (uri == null) testoConteggio.text = getString(R.string.nessuna_cartella)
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
            adapterBrani.impostaBrani(trovati)
            aggiornaConteggio()
            aggiornaStato()
            scorriAlBranoInRiproduzione()
        }
    }

    private fun aggiornaConteggio() {
        val cartella = getString(R.string.cartella_scelta, nomeCartella ?: "")
        if (brani.isEmpty()) {
            testoConteggio.text = getString(R.string.conteggio_cartella, cartella, getString(R.string.nessun_brano))
            return
        }
        var conteggio = resources.getQuantityString(R.plurals.brani_trovati, brani.size, brani.size)
        val numeroEsclusi = brani.count { it.uri.toString() in esclusi }
        if (numeroEsclusi > 0 && esclusioniAttive) {
            conteggio = getString(R.string.conteggio_esclusi, conteggio, numeroEsclusi)
        }
        testoConteggio.text = getString(R.string.conteggio_cartella, cartella, conteggio)
    }

    // ---------------- Esclusioni ----------------

    private fun eEscluso(brano: Brano) = esclusioniAttive && brano.uri.toString() in esclusi

    /** I brani che devono suonare, tenendo conto delle esclusioni. */
    private fun branidaSuonare(): List<Brano> = brani.filterNot { eEscluso(it) }

    private fun cambiaEsclusione(brano: Brano, escluso: Boolean) {
        val chiave = brano.uri.toString()
        if (escluso) esclusi.add(chiave) else esclusi.remove(chiave)
        preferenze.edit().putStringSet("esclusi", HashSet(esclusi)).apply()
        adapterBrani.impostaEsclusioni(esclusi, esclusioniAttive)
        aggiornaConteggio()
        sincronizzaCoda()
    }

    /**
     * Se la musica è già caricata nel lettore, toglie i brani appena esclusi
     * e aggiunge quelli appena riammessi (in casuale: mescolati tra i brani che
     * restano da suonare; in ordine: in fondo), senza interrompere il brano in corso
     * (a meno che sia proprio quello appena escluso).
     */
    private fun sincronizzaCoda() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        val desiderati = branidaSuonare()
        if (desiderati.isEmpty()) {
            c.stop()
            c.clearMediaItems()
            avvisaListaVuota()
            return
        }
        val chiaviDesiderate = desiderati.map { it.uri.toString() }.toSet()
        val presenti = mutableSetOf<String>()
        for (i in c.mediaItemCount - 1 downTo 0) {
            val id = c.getMediaItemAt(i).mediaId
            if (id !in chiaviDesiderate) c.removeMediaItem(i) else presenti.add(id)
        }
        val daAggiungere = desiderati.filter { it.uri.toString() !in presenti }
        if (daAggiungere.isEmpty()) return
        if (casuale) {
            // Ogni brano riammesso va in un punto a caso tra quelli che restano da suonare
            // (dopo il brano in corso): così si mescolano con i rimanenti.
            val attuale = c.currentMediaItemIndex.coerceAtLeast(0)
            for (brano in daAggiungere.shuffled()) {
                val punto = Random.nextInt(attuale + 1, c.mediaItemCount + 1)
                c.addMediaItem(punto, creaElemento(brano))
            }
        } else {
            // In ordine: in fondo alla coda.
            c.addMediaItems(daAggiungere.map { creaElemento(it) })
        }
    }

    private fun avvisaListaVuota() {
        val msg = if (brani.isEmpty()) R.string.prima_scegli_cartella else R.string.tutti_esclusi
        Toast.makeText(this, getString(msg), Toast.LENGTH_SHORT).show()
    }

    // ---------------- Riproduzione ----------------

    private fun creaElemento(brano: Brano): MediaItem =
        MediaItem.Builder()
            .setMediaId(brano.uri.toString())
            .setUri(brano.uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(brano.titolo).build())
            .build()

    /**
     * Carica la lista nel lettore e parte dal brano indicato.
     * In casuale: il brano scelto per primo, poi tutti gli altri mescolati.
     */
    private fun suona(coda: List<Brano>, posizione: Int, casuale: Boolean) {
        val c = controller ?: return
        this.casuale = casuale
        preferenze.edit().putBoolean("casuale", casuale).apply()
        val primo = coda[posizione]
        val ordine = if (casuale) listOf(primo) + (coda - primo).shuffled() else coda
        c.shuffleModeEnabled = false
        c.setMediaItems(ordine.map { creaElemento(it) }, if (casuale) 0 else posizione, 0L)
        c.prepare()
        c.play()
        // Mostriamo subito l'ordine scelto.
        schede.getTabAt(1)?.select()
    }

    /** Tocco su un brano della scheda "Tutti i brani". */
    private fun toccoSuBrano(posizione: Int) {
        val brano = brani.getOrNull(posizione) ?: return
        val c = controller ?: return
        if (eEscluso(brano)) {
            Toast.makeText(this, getString(R.string.brano_escluso), Toast.LENGTH_LONG).show()
            return
        }
        val chiave = brano.uri.toString()
        val indice = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == chiave }
        if (indice != null) {
            c.seekTo(indice, 0L)
            c.play()
        } else {
            val coda = branidaSuonare()
            suona(coda, coda.indexOf(brano).coerceAtLeast(0), casuale = casuale)
        }
    }

    /** Tocco su un brano della scheda "Ordine di riproduzione". */
    private fun toccoSuCoda(posizione: Int) {
        val c = controller ?: return
        val indice = ordineCoda.getOrNull(posizione) ?: return
        c.seekTo(indice, 0L)
        c.play()
    }

    // ---------------- Aggiornamento dello schermo ----------------

    private fun mostraScheda() {
        val coda = schede.selectedTabPosition == 1
        elencoBrani.visibility = if (coda) View.GONE else View.VISIBLE
        elencoCoda.visibility = if (coda) View.VISIBLE else View.GONE
        testoSuggerimento.text = getString(
            when {
                coda && ordineCoda.isEmpty() -> R.string.coda_vuota
                coda -> R.string.suggerimento_coda
                esclusioniAttive -> R.string.suggerimento_brani
                else -> R.string.suggerimento_brani_disattivo
            }
        )
    }

    /** Ricostruisce la scheda "Ordine di riproduzione" dall'ordine deciso dal lettore. */
    private fun aggiornaCoda() {
        val c = controller
        val timeline = c?.currentTimeline
        if (c == null || timeline == null || timeline.isEmpty) {
            ordineCoda = emptyList()
            adapterCoda.impostaBrani(emptyList())
            mostraScheda()
            return
        }
        // L'ordine della coda è quello della lista nel lettore (il mescolamento lo facciamo noi).
        val indici = (0 until c.mediaItemCount).toList()
        ordineCoda = indici
        adapterCoda.impostaBrani(indici.map { idx ->
            val elemento = c.getMediaItemAt(idx)
            Brano(elemento.mediaMetadata.title?.toString() ?: "", Uri.parse(elemento.mediaId))
        })
        mostraScheda()
        scorriAlBranoInRiproduzione()
    }

    private fun aggiornaStato() {
        val c = controller
        val attuale = c?.currentMediaItem
        testoInRiproduzione.text = attuale?.mediaMetadata?.title?.toString()
            ?: getString(R.string.niente_in_riproduzione)
        pulsantePlay.text = getString(if (c?.isPlaying == true) R.string.pausa else R.string.play)
        testoModalita.text = getString(
            if (casuale) R.string.modalita_casuale else R.string.modalita_in_ordine
        )
        testoModalita.visibility = if (attuale == null) View.GONE else View.VISIBLE
        adapterBrani.impostaInRiproduzione(attuale?.mediaId)
        adapterCoda.impostaInRiproduzione(attuale?.mediaId)

        // Quando parte un nuovo brano, l'elenco scorre fino a lui.
        if (attuale?.mediaId != ultimoBrano) {
            ultimoBrano = attuale?.mediaId
            scorriAlBranoInRiproduzione()
        }
        aggiornaBarra()
    }

    private fun scorriAlBranoInRiproduzione() {
        scorri(elencoBrani, adapterBrani.posizioneInRiproduzione())
        scorri(elencoCoda, adapterCoda.posizioneInRiproduzione())
    }

    private fun scorri(elenco: RecyclerView, posizione: Int) {
        if (posizione < 0) return
        elenco.post {
            val gestore = elenco.layoutManager as? LinearLayoutManager ?: return@post
            // Il brano finisce a circa un terzo dell'altezza, così si vedono anche i successivi.
            gestore.scrollToPositionWithOffset(posizione, elenco.height / 3)
        }
    }

    private fun aggiornaBarra() {
        val c = controller
        val durata = c?.duration ?: C.TIME_UNSET
        if (c == null || c.currentMediaItem == null || durata == C.TIME_UNSET || durata <= 0) {
            barraAvanzamento.max = 1
            if (!trascinandoBarra) barraAvanzamento.progress = 0
            testoTempo.text = formattaTempo(0)
            testoDurata.text = formattaTempo(0)
            return
        }
        barraAvanzamento.max = durata.toInt()
        if (!trascinandoBarra) {
            barraAvanzamento.progress = c.currentPosition.toInt()
            testoTempo.text = formattaTempo(c.currentPosition)
        }
        testoDurata.text = formattaTempo(durata)
    }

    private fun formattaTempo(ms: Long): String {
        val secondiTotali = (ms / 1000).coerceAtLeast(0)
        val ore = secondiTotali / 3600
        val minuti = (secondiTotali % 3600) / 60
        val secondi = secondiTotali % 60
        return if (ore > 0) "%d:%02d:%02d".format(ore, minuti, secondi)
        else "%d:%02d".format(minuti, secondi)
    }
}
