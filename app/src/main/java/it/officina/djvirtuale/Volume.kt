package it.officina.djvirtuale

import android.content.Context
import android.content.SharedPreferences

/**
 * Archivio delle misure di volume (una per brano) e impostazioni del volume uniforme.
 * Le misure si fanno una sola volta per brano e restano salvate sul telefono.
 */
object Volume {
    /** Volume di riferimento: -14 LUFS, come Spotify e YouTube. */
    const val RIFERIMENTO_LUFS = -14f
    /** Massima correzione in su (dB): oltre, i brani molto bassi rischierebbero di distorcere. */
    const val MASSIMO_AUMENTO_DB = 10f

    const val CHIAVE_ATTIVO = "volume_uniforme"

    fun misure(context: Context): SharedPreferences =
        context.getSharedPreferences("misure_volume", Context.MODE_PRIVATE)

    fun impostazioni(context: Context): SharedPreferences =
        context.getSharedPreferences("impostazioni", Context.MODE_PRIVATE)

    fun attivo(context: Context) = impostazioni(context).getBoolean(CHIAVE_ATTIVO, true)

    /** Loudness misurata del brano, oppure null se non ancora analizzato. */
    fun lufs(context: Context, chiave: String): Float? {
        val p = misure(context)
        return if (p.contains(chiave)) p.getFloat(chiave, RIFERIMENTO_LUFS) else null
    }

    fun salva(context: Context, chiave: String, lufs: Float) {
        misure(context).edit().putFloat(chiave, lufs).apply()
    }

    /** Correzione da applicare (in dB): positiva = alzare, negativa = abbassare. */
    fun correzioneDb(lufs: Float): Float =
        (RIFERIMENTO_LUFS - lufs).coerceIn(-30f, MASSIMO_AUMENTO_DB)
}
