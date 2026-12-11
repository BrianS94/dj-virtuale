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
 * Il brano in riproduzione è evidenziato.
 */
class BraniAdapter(
    private val modalitaCoda: Boolean,
    private val alTocco: (Int) -> Unit,
    private val allaSpunta: (Brano, Boolean) -> Unit = { _, _ -> }
) : RecyclerView.Adapter<BraniAdapter.Riga>() {

    private var brani: List<Brano> = emptyList()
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
        brani = nuovi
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

    /** Posizione nell'elenco del brano in riproduzione (-1 se non c'è). */
    fun posizioneInRiproduzione(): Int = brani.indexOfFirst { it.uri.toString() == inRiproduzione }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Riga {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.riga_brano, parent, false)
        return Riga(v)
    }

    override fun onBindViewHolder(holder: Riga, position: Int) {
        val brano = brani[position]
        val chiave = brano.uri.toString()
        val attivo = chiave == inRiproduzione
        val escluso = chiave in esclusi

        holder.numero.visibility = if (modalitaCoda) View.VISIBLE else View.GONE
        holder.numero.text = "${position + 1}."

        holder.titolo.text = if (attivo) "♪ ${brano.titolo}" else brano.titolo
        holder.titolo.setTypeface(holder.carattereBase, if (attivo) Typeface.BOLD else Typeface.NORMAL)
        val contesto = holder.itemView.context
        holder.titolo.setTextColor(ContextCompat.getColor(contesto, if (attivo) R.color.oro else R.color.crema))
        holder.numero.setTextColor(ContextCompat.getColor(contesto, if (attivo) R.color.oro else R.color.crema_attenuato))
        // Brano escluso: barrato e più chiaro (solo se la lista esclusioni è attiva).
        val barrato = !modalitaCoda && escluso && esclusioniAttive
        holder.titolo.paintFlags = if (barrato) {
            holder.titolo.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        } else {
            holder.titolo.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        }
        holder.titolo.alpha = if (!modalitaCoda && escluso) 0.5f else 1f

        holder.escludi.visibility = if (modalitaCoda) View.GONE else View.VISIBLE
        holder.escludi.setOnCheckedChangeListener(null)
        holder.escludi.isChecked = escluso
        holder.escludi.setOnCheckedChangeListener { _, spuntato -> allaSpunta(brano, spuntato) }

        holder.itemView.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) alTocco(pos)
        }
    }

    override fun getItemCount() = brani.size
}
