package com.nexus.media.player.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

/**
 * In-line audio processor: 10-band graphic equalizer (peaking biquads) with preamp, plus a spectrum tap
 * for the visualizer (no RECORD_AUDIO needed). When both are off the audio is copied untouched.
 */
@UnstableApi
class DspProcessor : BaseAudioProcessor() {
    companion object {
        val FREQS = intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
        const val BANDS = 10
        const val FFT_N = 1024
        const val BARS = 32
        private const val Q = 1.41
    }

    @Volatile var spectrumOn = false
    @Volatile var onBars: ((FloatArray) -> Unit)? = null
    @Volatile private var enabled = false
    @Volatile private var preampDb = 0f
    @Volatile private var gains = FloatArray(BANDS)
    @Volatile private var dirty = true

    fun setParams(enabled: Boolean, preampDb: Float, gains: FloatArray) {
        this.gains = gains.copyOf(BANDS)
        this.preampDb = preampDb
        this.enabled = enabled
        dirty = true
    }

    private var sr = 44100
    private var ch = 2
    private var isFloat = false
    private val coef = Array(BANDS) { DoubleArray(5) }
    private val use = BooleanArray(BANDS)
    private val z1 = Array(8) { DoubleArray(BANDS) }
    private val z2 = Array(8) { DoubleArray(BANDS) }
    private var preLin = 1.0

    private val re = DoubleArray(FFT_N)
    private val im = DoubleArray(FFT_N)
    private val win = DoubleArray(FFT_N) { 0.5 - 0.5 * cos(2 * PI * it / (FFT_N - 1)) }
    private val mono = FloatArray(FFT_N)
    private var monoN = 0

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val okEnc = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!okEnc || inputAudioFormat.channelCount !in 1..8) return AudioFormat.NOT_SET   // bypass
        sr = inputAudioFormat.sampleRate
        ch = inputAudioFormat.channelCount
        isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        dirty = true
        return inputAudioFormat
    }

    override fun onFlush() {
        for (c in 0 until 8) { z1[c].fill(0.0); z2[c].fill(0.0) }
        monoN = 0
    }

    private fun updateCoefs() {
        dirty = false
        val g = gains
        for (b in 0 until BANDS) {
            val f = FREQS[b].toDouble()
            use[b] = kotlin.math.abs(g[b]) >= 0.05f && f < sr * 0.45
            if (!use[b]) continue
            val a = 10.0.pow(g[b] / 40.0)
            val w0 = 2 * PI * f / sr
            val alpha = sin(w0) / (2 * Q)
            val a0 = 1 + alpha / a
            val k = coef[b]
            k[0] = (1 + alpha * a) / a0
            k[1] = -2 * cos(w0) / a0
            k[2] = (1 - alpha * a) / a0
            k[3] = -2 * cos(w0) / a0
            k[4] = (1 - alpha / a) / a0
        }
        // auto headroom: lower the level by the largest boost so boosted bands do not clip
        val boost = maxOf(0f, g.max())
        preLin = 10.0.pow((preampDb - boost) / 20.0)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val eqOn = enabled
        val spec = spectrumOn
        if (!eqOn && !spec) { out.put(inputBuffer); out.flip(); return }
        if (dirty) updateCoefs()
        inputBuffer.order(ByteOrder.nativeOrder())
        val bps = if (isFloat) 4 else 2
        val frames = size / (bps * ch)
        for (n in 0 until frames) {
            for (c in 0 until ch) {
                var x = if (isFloat) inputBuffer.getFloat().toDouble() else inputBuffer.getShort() / 32768.0
                if (eqOn) {
                    x *= preLin
                    val s1 = z1[c]; val s2 = z2[c]
                    for (b in 0 until BANDS) {
                        if (!use[b]) continue
                        val k = coef[b]
                        val y = k[0] * x + s1[b]
                        s1[b] = k[1] * x - k[3] * y + s2[b]
                        s2[b] = k[2] * x - k[4] * y
                        x = y
                    }
                    if (x > 1.0) x = 1.0 else if (x < -1.0) x = -1.0
                }
                if (c == 0 && spec) pushMono(x.toFloat())
                if (isFloat) out.putFloat(x.toFloat())
                else out.putShort((x * 32767.0).toInt().coerceIn(-32768, 32767).toShort())
            }
        }
        inputBuffer.position(inputBuffer.limit())
        out.flip()
    }

    private fun pushMono(v: Float) {
        mono[monoN++] = v
        if (monoN < FFT_N) return
        monoN = 0
        for (i in 0 until FFT_N) { re[i] = mono[i] * win[i]; im[i] = 0.0 }
        fft()
        val half = FFT_N / 2
        val bars = FloatArray(BARS)
        for (b in 0 until BARS) {
            val s = (1 + (half - 1) * (b.toDouble() / BARS).pow(2.0)).toInt()
            val e = maxOf(s + 1, (1 + (half - 1) * ((b + 1).toDouble() / BARS).pow(2.0)).toInt())
            var m = 0.0
            for (k in s until minOf(e, half)) m = maxOf(m, hypot(re[k], im[k]))
            val db = 20 * log10(m / (FFT_N / 4.0) + 1e-6)
            bars[b] = ((db + 70) / 60).toFloat().coerceIn(0f, 1f)
        }
        onBars?.invoke(bars)
    }

    private fun fft() {
        val n = FFT_N
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang); val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0; var ci = 0.0
                for (k in 0 until len / 2) {
                    val a = i + k; val b = a + len / 2
                    val vr = re[b] * cr - im[b] * ci
                    val vi = re[b] * ci + im[b] * cr
                    re[b] = re[a] - vr; im[b] = im[a] - vi
                    re[a] += vr; im[a] += vi
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }
}
