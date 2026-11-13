package sadhana.core.audio

import kotlin.math.abs
import kotlin.math.log10
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReverbTest {
    private val sr = 44100

    /** The reverb's answer to a single click on the left send, the right send or both. */
    private fun impulse(seconds: Double, room: Float = Reverb.DEFAULT_ROOM, left: Float = 1f, right: Float = 1f, glideTo: Float? = null): Pair<FloatArray, FloatArray> {
        val reverb = Reverb(sr, room)
        glideTo?.let { reverb.set(it, 0.35f) }
        val frames = (seconds * sr).toInt()
        val outL = FloatArray(frames); val outR = FloatArray(frames)
        val sl = FloatArray(Mixer.BLOCK); val sr2 = FloatArray(Mixer.BLOCK)
        val bl = FloatArray(Mixer.BLOCK); val br = FloatArray(Mixer.BLOCK)
        var pos = 0
        while (pos < frames) {
            val n = minOf(Mixer.BLOCK, frames - pos)
            sl.fill(0f); sr2.fill(0f); bl.fill(0f); br.fill(0f)
            if (pos == 0) { sl[0] = left; sr2[0] = right }
            reverb.process(sl, sr2, bl, br, n, wet = 1f)
            System.arraycopy(bl, 0, outL, pos, n); System.arraycopy(br, 0, outR, pos, n)
            pos += n
        }
        return outL to outR
    }

    private fun energy(x: FloatArray, from: Double, to: Double): Double {
        var s = 0.0
        for (i in (from * sr).toInt() until (to * sr).toInt()) s += x[i] * x[i]
        return s
    }

    /** Seconds for the tail to fall 60 dB, from the slope between two half-second windows. */
    private fun t60(x: FloatArray): Double {
        val dropDb = 10 * log10(energy(x, 0.3, 0.8) / energy(x, 1.3, 1.8))
        return 60.0 / dropDb
    }

    @Test
    fun nothingSoundsBeforeThePreDelay() {
        val (l, r) = impulse(0.5)
        // The shortest comb is 25 ms; the pre-delay adds 20 ms.
        val quiet = ((Reverb.PRE_DELAY_MS + 20) * 0.001 * sr).toInt()
        for (i in 0 until quiet) { assertEquals(0f, l[i], "left $i"); assertEquals(0f, r[i], "right $i") }
        assertTrue(energy(l, 0.045, 0.2) > 0.0)
    }

    @Test
    fun aSmallerRoomRingsShorter() {
        val large = t60(impulse(2.0, room = 0.9f).first)
        val small = t60(impulse(2.0, room = 0.75f).first)
        assertTrue(large in 3.5..5.5, "large room rings $large s")
        assertTrue(small in 1.8..2.9, "small room rings $small s")
    }

    @Test
    fun theRoomGlidesToItsNewSize() {
        // Asked for a small room at the start, the tail ends up decaying as in a room built small.
        val glided = impulse(8.0, room = 0.9f, glideTo = 0.75f).first
        val small = impulse(8.0, room = 0.75f).first
        val ratio = energy(glided, 6.0, 6.5) / energy(glided, 7.0, 7.5)
        val expected = energy(small, 1.0, 1.5) / energy(small, 2.0, 2.5)
        assertTrue(abs(10 * log10(ratio / expected)) < 3.0, "decay after the glide: ${10 * log10(ratio)} dB/s, small room ${10 * log10(expected)} dB/s")
    }

    @Test
    fun theReverbLeansTowardsTheSound() {
        val (l, r) = impulse(2.0, left = 1f, right = 0f)
        val lean = 10 * log10(energy(l, 0.0, 2.0) / energy(r, 0.0, 2.0))
        assertTrue(lean in 6.0..12.0, "left over right: $lean dB")
        val (cl, cr) = impulse(2.0)
        assertTrue(abs(10 * log10(energy(cl, 0.0, 2.0) / energy(cr, 0.0, 2.0))) < 1.0)
    }

    @Test
    fun theTailDiesAwayWithoutBlowingUp() {
        val (l, r) = impulse(20.0)
        assertTrue(l.none { it.isNaN() } && r.none { it.isNaN() })
        assertTrue(l.maxOf { abs(it) } < 0.2f)
        assertTrue(energy(l, 19.0, 20.0) < energy(l, 0.0, 1.0) * 1e-9)
    }

    @Test
    fun itIsTheSameEveryTime() {
        assertContentEquals(impulse(3.0, left = 1f, right = 0.3f).first, impulse(3.0, left = 1f, right = 0.3f).first)
    }
}
