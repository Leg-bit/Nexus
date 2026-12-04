package com.nexus.media

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import com.nexus.media.player.audio.DspProcessor
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

@OptIn(UnstableApi::class)
class DspProcessorTest {
    private val rate = 44100

    private fun process(p: DspProcessor, input: ShortArray): ShortArray {
        p.configure(AudioFormat(rate, 1, C.ENCODING_PCM_16BIT))
        p.flush()
        val buf = ByteBuffer.allocateDirect(input.size * 2).order(ByteOrder.nativeOrder())
        input.forEach { buf.putShort(it) }
        buf.flip()
        p.queueInput(buf)
        val out = p.output.order(ByteOrder.nativeOrder())
        return ShortArray(out.remaining() / 2) { out.short }
    }

    private fun tone(hz: Int, n: Int = 16384) = ShortArray(n) { (6000 * sin(2 * PI * hz * it / rate)).toInt().toShort() }

    /** RMS of the second half, after the filters have settled. */
    private fun rms(s: ShortArray): Double {
        val h = s.size / 2
        var acc = 0.0
        for (i in h until s.size) acc += s[i].toDouble() * s[i]
        return sqrt(acc / (s.size - h))
    }

    @Test fun offIsBitExact() {
        val p = DspProcessor()
        p.setParams(false, 0f, FloatArray(10))
        val x = tone(1000, 2048)
        assertArrayEquals(x, process(p, x))
    }

    @Test fun flatEqKeepsLevel() {
        val p = DspProcessor()
        p.setParams(true, 0f, FloatArray(10))
        val x = tone(1000, 4096)
        val y = process(p, x)
        for (i in x.indices) assertTrue("sample $i", abs(x[i] - y[i]) <= 2)
    }

    @Test fun boostedBandStandsOutFromOthers() {
        val g = FloatArray(10).also { it[5] = 12f }   // +12 dB at 1 kHz
        val boosted = DspProcessor().also { it.setParams(true, 0f, g) }
        val at1k = rms(process(boosted, tone(1000)))
        val boosted2 = DspProcessor().also { it.setParams(true, 0f, g) }
        val at125 = rms(process(boosted2, tone(125)))
        assertTrue("1 kHz should be clearly louder than 125 Hz (ratio ${at1k / at125})", at1k / at125 > 3.0)
    }

    @Test fun neverLeavesShortRangeEvenWhenBoostedHard() {
        val g = FloatArray(10) { 12f }
        val p = DspProcessor().also { it.setParams(true, 6f, g) }
        val y = process(p, ShortArray(4096) { if (it % 2 == 0) Short.MAX_VALUE else Short.MIN_VALUE })
        assertTrue(y.all { it in Short.MIN_VALUE..Short.MAX_VALUE })
    }
}
