package it.officina.djvirtuale

import android.graphics.Paint
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView

/**
 * Elenco dei brani, usato in due modi:
 * - modalità "Brani": tutti i brani della cartella, in ordine alfabetico, con la spunta per escluderli;
 * - modalità "Coda": i brani nell'ordine in cui verranno suonati, numerati.
 * Il brano in riproduzione è evidenziato. Si può filtrare con la ricerca.
 * Tocco e pressione lunga passano la posizione del brano nell'elenco completo (non filtrato).
 */
class BraniAdapter(
    private val modalitaCoda: Boolean,
    private val alTocco: (Int) -> Unit,
    private val allaPressioneLunga: (Int) -> Unit,
    private val allaSpunta: (Brano, Boolean) -> Unit = { _, _ -> }
) : RecyclerView.Adapter<BraniAdapter.Riga>() {

    /** Elenco completo. */
    private var tutti: List<Brano> = emptyList()
    /** Righe visibili: posizione nell'elenco completo e brano. */
    private var visibili: List<IndexedValue<Brano>> = emptyList()
    private var filtro = ""
    private var esclusi: Set<String> = emptySet()
    private var esclusioniAttive = true
    private var inRiproduzione: String? = null

    class Riga(view: View) : RecyclerView.ViewHolder(view) {
        val numero: TextView = view.findViewById(R.id.numeroBrano)
        val titolo: TextView = view.findViewById(R.id.titoloBrano)
        // Carattere di partenza, per poter tornare dal grassetto al normale quando la riga viene riusata.
        val carattereBase: Typeface? = titolo.typeface
        val escludi: CheckBox = view.findViewById(R.id.escludiBrano)
    }

    fun impostaBrani(nuovi: List<Brano>) {
        tutti = nuovi
        applicaFiltro()
    }

    /** Mostra solo i brani il cui titolo contiene il testo cercato (maiuscole e minuscole uguali). */
    fun impostaFiltro(testo: String) {
        filtro = testo.trim()
        applicaFiltro()
    }

    private fun applicaFiltro() {
        visibili = tutti.withIndex().filter { filtro.isEmpty() || it.value.titolo.contains(filtro, ignoreCase = true) }
        notifyDataSetChanged()
    }

    fun impostaEsclusioni(nuoviEsclusi: Set<String>, attive: Boolean) {
        esclusi = nuoviEsclusi
        esclusioniAttive = attive
        notifyDataSetChanged()
    }

    fun impostaInRiproduzione(uri: String?) {
        if (uri == inRiproduzione) return
        inRiproduzione = uri
        notifyDataSetChanged()
    }

    /** Riga visibile del brano in riproduzione (-1 se non c'è). */
    fun posizioneInRiproduzione(): Int = visibili.indexOfFirst { it.value.uri.toString() == inRiproduzione }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Riga {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.riga_brano, parent, false)
        return Riga(v)
    }

    override fun onBindViewHolder(holder: Riga, position: Int) {
        val (indice, brano) = visibili[position]
        val chiave = brano.uri.toString()
        val attivo = chiave == inRiproduzione
        val escluso = chiave in esclusi

        holder.numero.visibility = if (modalitaCoda) View.VISIBLE else View.GONE
        holder.numero.text = "${indice + 1}."

        holder.titolo.text = if (attivo) "♪ ${brano.titolo}" else brano.titolo
        holder.titolo.setTypeface(holder.carattereBase, if (attivo) Typeface.BOLD else Typeface.NORMAL)
        val contesto = holder.itemView.context
        // Riga del brano in corso: fondo leggermente dorato, oltre al testo in oro.
        holder.itemView.setBackgroundColor(if (attivo) ContextCompat.getColor(contesto, R.color.riga_attiva) else 0)
        holder.titolo.setTextColor(ContextCompat.getColor(contesto, if (attivo) R.color.oro else R.color.crema))
        holder.numero.setTextColor(ContextCompat.getColor(contesto, if (attivo) R.color.oro else R.color.crema_attenuato))
        // Brano escluso: barrato e più chiaro (solo se la lista esclusioni è attiva).
        val barrato = !modalitaCoda && escluso && esclusioniAttive
        holder.titolo.paintFlags = if (barrato) {
            holder.titolo.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        } else {
            holder.titolo.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        }
        holder.titolo.alpha = if (!modalitaCoda && escluso) 0.45f else 1f

        holder.escludi.visibility = if (modalitaCoda) View.GONE else View.VISIBLE
        holder.escludi.setOnCheckedChangeListener(null)
        holder.escludi.isChecked = escluso
        holder.escludi.setOnCheckedChangeListener { _, spuntato -> allaSpunta(brano, spuntato) }

        holder.itemView.setOnClickListener { alTocco(indice) }
        holder.itemView.setOnLongClickListener {
            allaPressioneLunga(indice)
            true
        }
    }

    override fun getItemCount() = visibili.size
}
