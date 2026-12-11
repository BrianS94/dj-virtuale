package it.officina.djvirtuale

import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/** Mostra l'elenco dei brani; il brano in riproduzione è evidenziato. */
class BraniAdapter(
    private val alTocco: (Int) -> Unit
) : RecyclerView.Adapter<BraniAdapter.Riga>() {

    private var brani: List<Brano> = emptyList()
    private var inRiproduzione: String? = null

    class Riga(view: View) : RecyclerView.ViewHolder(view) {
        val titolo: TextView = view.findViewById(R.id.titoloBrano)
    }

    fun impostaBrani(nuovi: List<Brano>) {
        brani = nuovi
        notifyDataSetChanged()
    }

    fun impostaInRiproduzione(uri: String?) {
        inRiproduzione = uri
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Riga {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.riga_brano, parent, false)
        return Riga(v)
    }

    override fun onBindViewHolder(holder: Riga, position: Int) {
        val brano = brani[position]
        val attivo = brano.uri.toString() == inRiproduzione
        holder.titolo.text = if (attivo) "♪ ${brano.titolo}" else brano.titolo
        holder.titolo.setTypeface(null, if (attivo) Typeface.BOLD else Typeface.NORMAL)
        holder.itemView.setOnClickListener { alTocco(holder.bindingAdapterPosition) }
    }

    override fun getItemCount() = brani.size
}
