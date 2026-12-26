package it.officina.djvirtuale

import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.divider.MaterialDividerItemDecoration
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.tabs.TabLayout
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

class MainActivity : AppCompatActivity() {

    private val preferenze by lazy { Volume.impostazioni(this) }

    private lateinit var pulsanteCartella: Button
    private var nomeCartella: String? = null
    private lateinit var testoConteggio: TextView
    private lateinit var testoAnalisi: TextView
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
    private lateinit var elencoDaScaricare: RecyclerView
    private lateinit var adapterDaScaricare: BraniAdapter
    /** Esito dell'ultimo controllo col gestore: null = non ancora fatto o non riuscito. */
    private var daScaricare: List<Gestore.Approvata>? = null
    private var gestoreInCorso = false
    private lateinit var adapterBrani: BraniAdapter
    private lateinit var adapterCoda: BraniAdapter

    /** Tutti i brani della cartella, in ordine alfabetico. */
    private var brani: List<Brano> = emptyList()
    /** Indirizzi dei brani esclusi (salvati sul telefono). */
    private var esclusi: MutableSet<String> = mutableSetOf()
    private var esclusioniAttive = true
    /** Riproduzione casuale: il mescolamento lo facciamo noi, così l'ordine è sempre visibile e controllabile. */
    private var casuale = false

    private var futuroController: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var ultimoBrano: String? = null
    private var trascinandoBarra = false
    private val gestoreTempo = Handler(Looper.getMainLooper())
    private var lavoroAnalisi: Job? = null
    /** Vero se dopo la scelta della cartella dobbiamo proseguire con la rinomina dei file. */
    private var rinominaDopoScelta = false
    /** Brano chiesto a voce, in attesa che il lettore sia collegato. */
    private var richiestaVocale: String? = null

    private val sceltaCartella =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                // Permesso di lettura e scrittura (la scrittura serve per rinominare i file).
                try {
                    contentResolver.takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                } catch (e: SecurityException) {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                preferenze.edit().putString(Impostazioni.CARTELLA, uri.toString()).apply()
                caricaBrani(uri, poiRinomina = rinominaDopoScelta)
            }
            rinominaDopoScelta = false
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        setSupportActionBar(findViewById<MaterialToolbar>(R.id.barraTitolo))
        supportActionBar?.subtitle = getString(R.string.versione, BuildConfig.VERSION_NAME)

        pulsanteCartella = findViewById(R.id.pulsanteCartella)
        testoConteggio = findViewById(R.id.testoConteggio)
        testoAnalisi = findViewById(R.id.testoAnalisi)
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
        elencoDaScaricare = findViewById(R.id.elencoDaScaricare)

        // Impostazioni salvate sul telefono
        esclusi = (preferenze.getStringSet(Impostazioni.ESCLUSI, emptySet()) ?: emptySet()).toMutableSet()
        esclusioniAttive = preferenze.getBoolean(Impostazioni.ESCLUSIONI_ATTIVE, true)
        casuale = preferenze.getBoolean(Impostazioni.CASUALE, false)

        // Elenco "Tutti i brani"
        adapterBrani = BraniAdapter(
            modalitaCoda = false,
            alTocco = { pos -> toccoSuBrano(pos) },
            allaPressioneLunga = { pos -> brani.getOrNull(pos)?.let { anticipa(it) } },
            allaSpunta = { brano, spuntato -> cambiaEsclusione(brano, spuntato) }
        )
        elencoBrani.layoutManager = LinearLayoutManager(this)
        elencoBrani.adapter = adapterBrani

        // Elenco "Ordine di riproduzione"
        adapterCoda = BraniAdapter(
            modalitaCoda = true,
            alTocco = { pos -> toccoSuCoda(pos) },
            allaPressioneLunga = { pos -> anticipaDallaCoda(pos) }
        )
        elencoCoda.layoutManager = LinearLayoutManager(this)
        elencoCoda.adapter = adapterCoda

        // Elenco "Da scaricare": canzoni approvate nel gestore ma non ancora sul telefono
        adapterDaScaricare = BraniAdapter(
            modalitaCoda = true,
            alTocco = { pos -> daScaricare?.getOrNull(pos)?.let { apriSuYouTube(it) } },
            allaPressioneLunga = { pos -> daScaricare?.getOrNull(pos)?.let { copiaNome(it.titolo) } }
        )
        elencoDaScaricare.layoutManager = LinearLayoutManager(this)
        elencoDaScaricare.adapter = adapterDaScaricare

        // Sottili linee di separazione tra le righe, per leggere meglio gli elenchi.
        for (elenco in listOf(elencoBrani, elencoCoda, elencoDaScaricare)) {
            elenco.addItemDecoration(
                MaterialDividerItemDecoration(this, LinearLayoutManager.VERTICAL).apply {
                    dividerColor = ContextCompat.getColor(this@MainActivity, R.color.separatore)
                    isLastItemDecorated = false
                }
            )
        }

        // Schede
        schede.addTab(schede.newTab().setText(R.string.scheda_brani))
        schede.addTab(schede.newTab().setText(R.string.scheda_coda))
        schede.addTab(schede.newTab().setText(R.string.scheda_da_scaricare))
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
            preferenze.edit().putBoolean(Impostazioni.ESCLUSIONI_ATTIVE, attivo).apply()
            esclusioniCambiate()
            mostraScheda()
        }
        adapterBrani.impostaEsclusioni(esclusi, esclusioniAttive)

        // Pulsanti
        pulsanteCartella.setOnClickListener { sceltaCartella.launch(null) }
        findViewById<Button>(R.id.pulsanteInOrdine).setOnClickListener { avvia(casuale = false) }
        findViewById<Button>(R.id.pulsanteCasuale).setOnClickListener { avvia(casuale = true) }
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
        if (savedInstanceState == null) leggiRichiestaVocale(intent)

        val salvata = cartellaSalvata()
        if (salvata != null && haPermesso(salvata)) {
            caricaBrani(salvata)
        } else {
            mostraCartella(null)
        }
    }

    // Barra in alto: lente per cercare; nel menu (⋮) volume uniforme e cambio cartella.
    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_principale, menu)
        menu.findItem(R.id.menu_volume).isChecked = Volume.attivo(this)
        val ricerca = menu.findItem(R.id.menu_cerca).actionView as SearchView
        ricerca.queryHint = getString(R.string.cerca)
        ricerca.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(testo: String): Boolean {
                ricerca.clearFocus() // chiude la tastiera
                return true
            }
            override fun onQueryTextChange(testo: String): Boolean {
                adapterBrani.impostaFiltro(testo)
                adapterCoda.impostaFiltro(testo)
                return true
            }
        })
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.menu_cartella -> sceltaCartella.launch(null)
            R.id.menu_copia_elenco -> copiaElenco()
            R.id.menu_rinomina -> chiediRinomina()
            R.id.menu_gestore -> aggiornaDalGestore()
            R.id.menu_ultimo_comando -> MaterialAlertDialogBuilder(this)
                .setTitle(R.string.ultimo_comando)
                .setMessage(preferenze.getString(LettoreComandi.CHIAVE, null) ?: getString(R.string.nessun_comando))
                .setPositiveButton(R.string.ok, null)
                .show()
            R.id.menu_volume -> {
                item.isChecked = !item.isChecked
                Volume.impostazioni(this).edit().putBoolean(Volume.CHIAVE_ATTIVO, item.isChecked).apply()
            }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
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
            eseguiRichiestaVocale()
        }, ContextCompat.getMainExecutor(this))
        gestoreTempo.post(aggiornaTempo)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        leggiRichiestaVocale(intent)
        eseguiRichiestaVocale()
    }

    // ---------------- Comandi vocali ----------------

    /** L'assistente può aprire l'app chiedendo un brano ("riproduci … su DJ virtuale"). */
    private fun leggiRichiestaVocale(intent: Intent) {
        if (intent.action != MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) return
        richiestaVocale = ComandiVocali.testo(intent.getStringExtra(SearchManager.QUERY), intent.extras)
    }

    private fun eseguiRichiestaVocale() {
        val c = controller ?: return
        val testo = richiestaVocale ?: return
        richiestaVocale = null
        val coda = ComandiVocali.codaDi(c)
        lifecycleScope.launch {
            val nuova = withContext(Dispatchers.IO) { ComandiVocali.prepara(this@MainActivity, testo, coda) }
            if (nuova == null) {
                avviso(getString(R.string.voce_non_trovato, testo), lungo = true)
                return@launch
            }
            val attivo = controller ?: return@launch
            attivo.setMediaItems(nuova.elementi, nuova.attuale, nuova.posizioneMs)
            attivo.prepare()
            attivo.play()
        }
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

    /** Copia negli appunti l'elenco dei titoli (uno per riga), per incollarlo in un messaggio. */
    private fun copiaElenco() {
        if (brani.isEmpty()) {
            avvisaListaVuota()
            return
        }
        val testo = brani.joinToString("\n") { it.titolo }
        val appunti = getSystemService(ClipboardManager::class.java)
        appunti.setPrimaryClip(ClipData.newPlainText(getString(R.string.copia_elenco), testo))
        avviso(getString(R.string.elenco_copiato, brani.size), lungo = true)
    }

    private fun haPermesso(uri: Uri): Boolean =
        contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }

    private fun mostraCartella(uri: Uri?) {
        // Il pulsante grande serve solo la prima volta; poi la cartella si cambia dal menu.
        pulsanteCartella.visibility = if (uri == null) View.VISIBLE else View.GONE
        nomeCartella = uri?.let { Uri.decode(it.lastPathSegment ?: "").substringAfter(':').ifBlank { "/" } }
        if (uri == null) testoConteggio.text = getString(R.string.nessuna_cartella)
    }

    private fun caricaBrani(uri: Uri, poiRinomina: Boolean = false) {
        mostraCartella(uri)
        testoConteggio.text = getString(R.string.ricerca_in_corso)
        lifecycleScope.launch {
            val trovati = try {
                withContext(Dispatchers.IO) { LettoreCartella.cercaBrani(this@MainActivity, uri) }
            } catch (e: Exception) {
                avviso(getString(R.string.errore_lettura), lungo = true)
                emptyList()
            }
            brani = trovati
            adapterBrani.impostaBrani(trovati)
            aggiornaConteggio()
            aggiornaStato()
            scorriAlBranoInRiproduzione()
            analizzaVolumi()
            controllaGestore()
            if (poiRinomina) chiediRinomina()
        }
    }

    // ---------------- Gestore delle richieste ----------------

    /** Dal menu: rilegge prima la cartella, così contano anche i file appena scaricati. */
    private fun aggiornaDalGestore() {
        val cartella = cartellaSalvata()
        if (cartella != null && haPermesso(cartella)) caricaBrani(cartella) else controllaGestore()
    }

    /**
     * Legge dal foglio del gestore le canzoni approvate, mostra quelle che mancano sul telefono
     * e comunica al foglio quali ci sono già ("Sul telefono: sì").
     */
    private fun controllaGestore() {
        if (gestoreInCorso) return
        gestoreInCorso = true
        mostraScheda()
        val titoliLocali = brani.map { Gestore.chiave(it.titolo) }.toSet()
        lifecycleScope.launch {
            val approvate = withContext(Dispatchers.IO) { Gestore.leggiApprovate() }
            gestoreInCorso = false
            if (approvate == null) {
                daScaricare = null
            } else {
                val (presenti, mancanti) = approvate.partition { Gestore.chiave(it.titolo) in titoliLocali }
                daScaricare = mancanti
                // Senza brani (cartella non leggibile) non si scrive nulla, per non segnare tutto "no".
                if (titoliLocali.isNotEmpty()) {
                    launch(Dispatchers.IO) { Gestore.segnalaSulTelefono(presenti.map { it.titolo }) }
                }
            }
            val elenco = daScaricare.orEmpty()
            adapterDaScaricare.impostaBrani(elenco.map { Brano(it.titolo, Uri.EMPTY) })
            schede.getTabAt(SCHEDA_DA_SCARICARE)?.text = if (elenco.isEmpty()) getString(R.string.scheda_da_scaricare)
                else getString(R.string.scheda_da_scaricare_n, elenco.size)
            mostraScheda()
        }
    }

    /** Apre la canzone su YouTube (il video, oppure la ricerca se il link manca). */
    private fun apriSuYouTube(canzone: Gestore.Approvata) {
        val link = canzone.link.ifBlank {
            "https://www.youtube.com/results?search_query=" + Uri.encode(canzone.titolo)
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
        } catch (e: Exception) {
            avviso(link, lungo = true)
        }
    }

    /** Copia il nome con cui salvare il file, così il DJ virtuale lo riconosce. */
    private fun copiaNome(titolo: String) {
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(titolo, titolo))
        avviso(getString(R.string.nome_copiato))
    }

    // ---------------- Rinomina dei file in "Canzone - Artista" ----------------

    private fun cartellaSalvata(): Uri? = preferenze.getString(Impostazioni.CARTELLA, null)?.let { Uri.parse(it) }

    private fun puoScrivere(uri: Uri): Boolean =
        contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }

    private fun chiediRinomina() {
        val cartella = cartellaSalvata()
        if (cartella == null || brani.isEmpty()) {
            avvisaListaVuota()
            return
        }
        // La prima volta serve il permesso di modifica: si sceglie di nuovo la stessa cartella.
        if (!puoScrivere(cartella)) {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.rinomina_titolo)
                .setMessage(R.string.rinomina_permesso)
                .setPositiveButton(R.string.ok) { _, _ ->
                    rinominaDopoScelta = true
                    sceltaCartella.launch(cartella)
                }
                .setNegativeButton(R.string.annulla, null)
                .show()
            return
        }
        val cambi = RinominaFile.prepara(this, brani)
        if (cambi.isEmpty()) {
            avviso(getString(R.string.rinomina_niente), lungo = true)
            return
        }
        val esempio = cambi.first()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.rinomina_titolo)
            .setMessage(
                getString(
                    R.string.rinomina_conferma, cambi.size, brani.size - cambi.size,
                    esempio.brano.titolo, esempio.nuovoNome.removeSuffix(esempio.brano.estensione)
                )
            )
            .setPositiveButton(R.string.rinomina_si) { _, _ -> eseguiRinomina(cartella, cambi) }
            .setNegativeButton(R.string.annulla, null)
            .show()
    }

    private fun eseguiRinomina(cartella: Uri, cambi: List<RinominaFile.Cambio>) {
        // La coda punta ai vecchi nomi: fermiamo la musica prima di rinominare.
        controller?.run {
            stop()
            clearMediaItems()
        }
        testoAnalisi.visibility = View.VISIBLE
        testoAnalisi.text = getString(R.string.rinomina_in_corso)
        lifecycleScope.launch {
            val esito = withContext(Dispatchers.IO) { RinominaFile.esegui(this@MainActivity, cambi) }
            // Spunte di esclusione e misure di volume passano ai nuovi nomi.
            val misure = Volume.misure(this@MainActivity)
            val modifica = misure.edit()
            for ((vecchio, nuovo) in esito.rinominati) {
                if (esclusi.remove(vecchio)) esclusi.add(nuovo)
                if (misure.contains(vecchio)) {
                    modifica.putFloat(nuovo, misure.getFloat(vecchio, Volume.RIFERIMENTO_LUFS)).remove(vecchio)
                }
            }
            modifica.apply()
            salvaEsclusi()
            adapterBrani.impostaEsclusioni(esclusi, esclusioniAttive)
            val messaggio = if (esito.errori == 0) {
                getString(R.string.rinomina_fatto, esito.rinominati.size)
            } else {
                getString(R.string.rinomina_fatto_errori, esito.rinominati.size, esito.errori)
            }
            avviso(messaggio, lungo = true)
            caricaBrani(cartella)
        }
    }

    /**
     * Misura il volume dei brani non ancora analizzati, uno alla volta, in sottofondo.
     * Ogni brano si analizza una sola volta: la misura resta salvata sul telefono.
     * Se l'app viene chiusa a metà, la volta dopo riprende da dove era arrivata.
     */
    private fun analizzaVolumi() {
        lavoroAnalisi?.cancel()
        val daAnalizzare = brani.filter { Volume.lufs(this, it.uri.toString()) == null }
        if (daAnalizzare.isEmpty()) {
            testoAnalisi.visibility = View.GONE
            return
        }
        lavoroAnalisi = lifecycleScope.launch {
            testoAnalisi.visibility = View.VISIBLE
            daAnalizzare.forEachIndexed { i, brano ->
                testoAnalisi.text = getString(R.string.analisi_volume, i + 1, daAnalizzare.size)
                val lufs = withContext(Dispatchers.Default) {
                    AnalisiVolume.misura(this@MainActivity, brano.uri)
                }
                // Se un brano non si riesce a misurare, lo segniamo come "nessuna correzione".
                Volume.salva(this@MainActivity, brano.uri.toString(), lufs ?: Volume.RIFERIMENTO_LUFS)
            }
            testoAnalisi.visibility = View.GONE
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
    private fun braniDaSuonare(): List<Brano> = brani.filterNot { eEscluso(it) }

    private fun cambiaEsclusione(brano: Brano, escluso: Boolean) {
        val chiave = brano.uri.toString()
        if (escluso) esclusi.add(chiave) else esclusi.remove(chiave)
        salvaEsclusi()
        esclusioniCambiate()
    }

    private fun salvaEsclusi() {
        preferenze.edit().putStringSet(Impostazioni.ESCLUSI, HashSet(esclusi)).apply()
    }

    /** Dopo una spunta o un cambio dell'interruttore: aggiorna elenco, conteggio e coda. */
    private fun esclusioniCambiate() {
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
        val desiderati = braniDaSuonare()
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
                c.addMediaItem(punto, brano.elemento())
            }
        } else {
            // In ordine: in fondo alla coda.
            c.addMediaItems(daAggiungere.map { it.elemento() })
        }
    }

    private fun avvisaListaVuota() {
        val msg = if (brani.isEmpty()) R.string.prima_scegli_cartella else R.string.tutti_esclusi
        avviso(getString(msg))
    }

    // ---------------- Riproduzione ----------------

    /** Posizione nella coda del lettore del brano con questo indirizzo, o null se non c'è. */
    private fun indiceNelLettore(c: MediaController, chiave: String): Int? =
        (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == chiave }

    /** Ricostruisce un brano da un elemento della coda del lettore. */
    private fun branoDa(elemento: MediaItem) =
        Brano(elemento.mediaMetadata.title?.toString() ?: "", Uri.parse(elemento.mediaId))

    private fun avviso(testo: String, lungo: Boolean = false) {
        Toast.makeText(this, testo, if (lungo) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    }

    /** Pulsanti "In ordine" e "Casuale": in ordine dal primo brano, in casuale da uno a caso. */
    private fun avvia(casuale: Boolean) {
        val coda = braniDaSuonare()
        if (coda.isEmpty()) {
            avvisaListaVuota()
            return
        }
        suona(coda, if (casuale) Random.nextInt(coda.size) else 0, casuale)
    }

    /**
     * Carica la lista nel lettore e parte dal brano indicato.
     * In casuale: il brano scelto per primo, poi tutti gli altri mescolati.
     */
    private fun suona(coda: List<Brano>, posizione: Int, casuale: Boolean) {
        val c = controller ?: return
        this.casuale = casuale
        preferenze.edit().putBoolean(Impostazioni.CASUALE, casuale).apply()
        val primo = coda[posizione]
        val ordine = if (casuale) listOf(primo) + (coda - primo).shuffled() else coda
        c.shuffleModeEnabled = false // il mescolamento lo facciamo noi qui sopra
        c.setMediaItems(ordine.map { it.elemento() }, if (casuale) 0 else posizione, 0L)
        c.prepare()
        c.play()
        // Mostriamo subito l'ordine scelto.
        schede.getTabAt(SCHEDA_CODA)?.select()
    }

    /** Tocco su un brano della scheda "Tutti i brani". */
    private fun toccoSuBrano(posizione: Int) {
        val brano = brani.getOrNull(posizione) ?: return
        val c = controller ?: return
        if (eEscluso(brano)) {
            avviso(getString(R.string.brano_escluso), lungo = true)
            return
        }
        val chiave = brano.uri.toString()
        val indice = indiceNelLettore(c, chiave)
        if (indice != null) {
            c.seekTo(indice, 0L)
            c.play()
        } else {
            val coda = braniDaSuonare()
            suona(coda, coda.indexOf(brano).coerceAtLeast(0), casuale)
        }
    }

    /**
     * Anticipo: il brano diventa il prossimo e viene tolto dal suo posto nella coda,
     * così non viene suonato due volte nella stessa serata.
     */
    private fun anticipa(brano: Brano) {
        val c = controller ?: return
        if (eEscluso(brano)) {
            avviso(getString(R.string.brano_escluso), lungo = true)
            return
        }
        if (c.mediaItemCount == 0) {
            toccoSuBrano(brani.indexOf(brano)) // niente in coda: lo facciamo partire subito
            return
        }
        val chiave = brano.uri.toString()
        val indice = indiceNelLettore(c, chiave)
        val attuale = c.currentMediaItemIndex
        when {
            indice == null -> {
                c.addMediaItem(attuale + 1, brano.elemento())
                avvisaAnticipato(brano)
            }
            indice == attuale ->
                avviso(getString(R.string.gia_in_riproduzione))
            indice == attuale + 1 ->
                avviso(getString(R.string.gia_prossimo))
            indice > attuale -> {
                c.moveMediaItem(indice, attuale + 1)
                avvisaAnticipato(brano)
            }
            else -> {
                // Già suonato in questa serata: chiediamo conferma prima di risuonarlo.
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.gia_suonato_titolo)
                    .setMessage(getString(R.string.gia_suonato_testo, brano.titolo))
                    .setPositiveButton(R.string.si_risuona) { _, _ ->
                        val cc = controller ?: return@setPositiveButton
                        val i = indiceNelLettore(cc, chiave) ?: return@setPositiveButton
                        // Togliendolo da prima, il brano in corso scala di uno: rimetterlo
                        // alla posizione attuale lo mette subito dopo il brano in corso.
                        if (i < cc.currentMediaItemIndex) {
                            cc.moveMediaItem(i, cc.currentMediaItemIndex)
                            avvisaAnticipato(brano)
                        }
                    }
                    .setNegativeButton(R.string.annulla, null)
                    .show()
            }
        }
    }

    private fun anticipaDallaCoda(posizione: Int) {
        val c = controller ?: return
        if (posizione !in 0 until c.mediaItemCount) return
        anticipa(branoDa(c.getMediaItemAt(posizione)))
    }

    private fun avvisaAnticipato(brano: Brano) {
        avviso(getString(R.string.anticipato, brano.titolo))
    }

    /** Tocco su un brano della scheda "Ordine di riproduzione". */
    private fun toccoSuCoda(posizione: Int) {
        val c = controller ?: return
        if (posizione !in 0 until c.mediaItemCount) return
        c.seekTo(posizione, 0L)
        c.play()
    }

    // ---------------- Aggiornamento dello schermo ----------------

    private fun mostraScheda() {
        val scheda = schede.selectedTabPosition
        elencoBrani.visibility = if (scheda == SCHEDA_BRANI) View.VISIBLE else View.GONE
        elencoCoda.visibility = if (scheda == SCHEDA_CODA) View.VISIBLE else View.GONE
        elencoDaScaricare.visibility = if (scheda == SCHEDA_DA_SCARICARE) View.VISIBLE else View.GONE
        testoSuggerimento.text = getString(
            when (scheda) {
                SCHEDA_CODA -> if ((controller?.mediaItemCount ?: 0) == 0) R.string.coda_vuota else R.string.suggerimento_coda
                SCHEDA_DA_SCARICARE -> when {
                    gestoreInCorso -> R.string.gestore_in_corso
                    daScaricare == null -> R.string.gestore_errore
                    daScaricare.isNullOrEmpty() -> R.string.gestore_tutto_ok
                    else -> R.string.gestore_da_scaricare
                }
                else -> if (esclusioniAttive) R.string.suggerimento_brani else R.string.suggerimento_brani_disattivo
            }
        )
    }

    /**
     * Ricostruisce la scheda "Ordine di riproduzione": è la lista del lettore così com'è,
     * perché il mescolamento lo facciamo noi. Riga N della scheda = brano N del lettore.
     */
    private fun aggiornaCoda() {
        val c = controller
        val coda = if (c == null) emptyList() else (0 until c.mediaItemCount).map { branoDa(c.getMediaItemAt(it)) }
        adapterCoda.impostaBrani(coda)
        mostraScheda()
        scorriAlBranoInRiproduzione()
    }

    private fun aggiornaStato() {
        val c = controller
        val attuale = c?.currentMediaItem
        testoInRiproduzione.text = attuale?.mediaMetadata?.title?.toString()
            ?: getString(R.string.niente_in_riproduzione)
        pulsantePlay.text = getString(if (c?.isPlaying == true) R.string.pausa else R.string.play)
        testoModalita.text = getString(if (casuale) R.string.modalita_casuale else R.string.modalita_in_ordine)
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

    private companion object {
        // Schede in alto
        const val SCHEDA_BRANI = 0
        const val SCHEDA_CODA = 1
        const val SCHEDA_DA_SCARICARE = 2
    }
}
