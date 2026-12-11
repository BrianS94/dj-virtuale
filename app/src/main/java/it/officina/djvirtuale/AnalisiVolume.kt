package it.officina.djvirtuale

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Misura il volume percepito di un brano (loudness integrata, standard EBU R128 / ITU-R BS.1770).
 * Il risultato è in LUFS: per esempio -9 per un brano moderno molto "forte",
 * -20 per una vecchia registrazione degli anni '30.
 * Il file originale non viene mai modificato: viene solo letto.
 */
object AnalisiVolume {

    /** Restituisce la loudness in LUFS, oppure null se il brano non si può analizzare. */
    fun misura(context: Context, uri: Uri): Float? {
        val estrattore = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            estrattore.setDataSource(context, uri, null)
            val traccia = (0 until estrattore.trackCount).firstOrNull {
                estrattore.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            estrattore.selectTrack(traccia)
            val formato = estrattore.getTrackFormat(traccia)
            val mime = formato.getString(MediaFormat.KEY_MIME) ?: return null

            val dec = MediaCodec.createDecoderByType(mime)
            decoder = dec
            dec.configure(formato, null, null, 0)
            dec.start()

            var misuratore: Misuratore? = null
            var pcmFloat = false
            val info = MediaCodec.BufferInfo()
            var fineIngresso = false
            var fineUscita = false

            while (!fineUscita) {
                if (!fineIngresso) {
                    val iIn = dec.dequeueInputBuffer(10_000)
                    if (iIn >= 0) {
                        val buffer = dec.getInputBuffer(iIn)!!
                        val letti = estrattore.readSampleData(buffer, 0)
                        if (letti < 0) {
                            dec.queueInputBuffer(iIn, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            fineIngresso = true
                        } else {
                            dec.queueInputBuffer(iIn, 0, letti, estrattore.sampleTime, 0)
                            estrattore.advance()
                        }
                    }
                }
                val iOut = dec.dequeueOutputBuffer(info, 10_000)
                when {
                    iOut == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = dec.outputFormat
                        pcmFloat = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                        misuratore = Misuratore(
                            f.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                            f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        )
                    }
                    iOut >= 0 -> {
                        if (misuratore == null) {
                            misuratore = Misuratore(
                                formato.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                                formato.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            )
                        }
                        val buffer = dec.getOutputBuffer(iOut)!!
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        buffer.order(ByteOrder.nativeOrder())
                        if (pcmFloat) {
                            val fb = buffer.asFloatBuffer()
                            while (fb.hasRemaining()) misuratore.campione(fb.get().toDouble())
                        } else {
                            val sb = buffer.asShortBuffer()
                            while (sb.hasRemaining()) misuratore.campione(sb.get() / 32768.0)
                        }
                        dec.releaseOutputBuffer(iOut, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) fineUscita = true
                    }
                }
            }
            return misuratore?.risultato()
        } catch (e: Exception) {
            return null
        } finally {
            try { decoder?.stop() } catch (_: Exception) {}
            try { decoder?.release() } catch (_: Exception) {}
            estrattore.release()
        }
    }

    /** Filtro digitale a due poli (biquad), usato per la "pesatura K" dello standard. */
    private class Biquad(
        private val b0: Double, private val b1: Double, private val b2: Double,
        private val a1: Double, private val a2: Double
    ) {
        private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
        fun filtra(x: Double): Double {
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            return y
        }
    }

    /** Pesatura K (BS.1770): esaltazione degli acuti + taglio dei bassissimi. */
    private fun filtriK(frequenza: Int): Pair<Biquad, Biquad> {
        val fs = frequenza.toDouble()
        // 1) Esaltazione degli acuti: +4 dB sopra circa 1500 Hz
        val g = 4.0; val q1 = 1 / sqrt(2.0); val fc1 = 1500.0
        val a = 10.0.pow(g / 40)
        val w1 = 2 * PI * fc1 / fs
        val al1 = sin(w1) / (2 * q1)
        val c1 = cos(w1)
        val a0s = (a + 1) - (a - 1) * c1 + 2 * sqrt(a) * al1
        val scaffale = Biquad(
            a * ((a + 1) + (a - 1) * c1 + 2 * sqrt(a) * al1) / a0s,
            -2 * a * ((a - 1) + (a + 1) * c1) / a0s,
            a * ((a + 1) + (a - 1) * c1 - 2 * sqrt(a) * al1) / a0s,
            2 * ((a - 1) - (a + 1) * c1) / a0s,
            ((a + 1) - (a - 1) * c1 - 2 * sqrt(a) * al1) / a0s
        )
        // 2) Taglio delle frequenze sotto circa 38 Hz
        val q2 = 0.5; val fc2 = 38.0
        val w2 = 2 * PI * fc2 / fs
        val al2 = sin(w2) / (2 * q2)
        val c2 = cos(w2)
        val a0h = 1 + al2
        val passaAlto = Biquad(
            (1 + c2) / 2 / a0h, -(1 + c2) / a0h, (1 + c2) / 2 / a0h,
            -2 * c2 / a0h, (1 - al2) / a0h
        )
        return scaffale to passaAlto
    }

    /**
     * Raccoglie i campioni (alternati per canale) e calcola la loudness integrata:
     * blocchi da 400 ms sovrapposti al 75%, soglia assoluta -70 LUFS e soglia relativa -10 LU.
     */
    private class Misuratore(frequenza: Int, private val canali: Int) {
        private val filtri = List(canali) { filtriK(frequenza) }
        private val campioniPerPasso = frequenza / 10 // 100 ms
        private val energiaPasso = DoubleArray(canali)
        private var contatorePasso = 0
        private var canaleAttuale = 0
        private val ultimiPassi = ArrayDeque<Double>() // energia media degli ultimi 4 passi (= 400 ms)
        private val blocchi = ArrayList<Double>()

        fun campione(valore: Double) {
            val (scaffale, passaAlto) = filtri[canaleAttuale]
            val y = passaAlto.filtra(scaffale.filtra(valore))
            energiaPasso[canaleAttuale] += y * y
            canaleAttuale++
            if (canaleAttuale == canali) {
                canaleAttuale = 0
                contatorePasso++
                if (contatorePasso == campioniPerPasso) chiudiPasso()
            }
        }

        private fun chiudiPasso() {
            // Somma dei canali (peso 1 per sinistro, destro e centrale)
            var somma = 0.0
            for (c in 0 until canali) {
                somma += energiaPasso[c] / campioniPerPasso
                energiaPasso[c] = 0.0
            }
            contatorePasso = 0
            ultimiPassi.addLast(somma)
            if (ultimiPassi.size > 4) ultimiPassi.removeFirst()
            if (ultimiPassi.size == 4) blocchi.add(ultimiPassi.sum() / 4)
        }

        private fun lufs(energia: Double) = -0.691 + 10 * log10(energia)

        fun risultato(): Float? {
            val sopraAssoluta = blocchi.filter { it > 0 && lufs(it) > -70.0 }
            if (sopraAssoluta.isEmpty()) return null
            val sogliaRelativa = lufs(sopraAssoluta.average()) - 10.0
            val validi = sopraAssoluta.filter { lufs(it) > sogliaRelativa }
            if (validi.isEmpty()) return null
            return lufs(validi.average()).toFloat()
        }
    }
}
