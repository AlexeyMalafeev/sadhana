package sadhana.core.audio

import kotlin.math.PI
import kotlin.math.sin

/**
 * A reverb after Freeverb (Jezar at Dreampoint, public domain): eight damped comb filters and
 * four allpasses per channel, with three additions. The send is delayed by [PRE_DELAY_MS], so a
 * pluck is heard before its room; the left and right sends feed their own side (with some of the
 * other), so a sound's reverb leans where the sound is; and every comb's length drifts slowly,
 * which keeps a struck note from ringing on the combs' fixed resonances.
 *
 * Nothing here is random: the same input always gives the same output.
 */
class Reverb(private val sr: Int, roomSize: Float = DEFAULT_ROOM, damp: Float = 0.35f) {
    private val scale = sr / 44100.0
    private val combTunings = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
    private val allpassTunings = intArrayOf(556, 441, 341, 225)
    private val spread = 23
    private val combs = combTunings.size
    private val allpasses = allpassTunings.size

    // Combs and allpasses are indexed channel * count + k; channel 0 is left.
    private val combLen = FloatArray(2 * combs) { ((combTunings[it % combs] + (it / combs) * spread) * scale).toInt().toFloat() }
    private val depth = (MOD_DEPTH_MS * 0.001 * sr).toFloat()
    private val combBuf = Array(2 * combs) { FloatArray(combLen[it].toInt() + depth.toInt() + 4) }
    private val combPos = IntArray(2 * combs)
    private val combStore = FloatArray(2 * combs)
    /** Each comb drifts at its own rate (0.11–0.47 Hz) from its own starting point. */
    private val modPhase = DoubleArray(2 * combs) { it * 2.399963 }
    private val modInc = DoubleArray(2 * combs) { 2 * PI * (0.11 + 0.36 * ((it * 7) % 16) / 15.0) / sr }
    private val modNow = FloatArray(2 * combs) { depth * sin(modPhase[it]).toFloat() }

    private val allBuf = Array(2 * allpasses) { FloatArray(((allpassTunings[it % allpasses] + (it / allpasses) * spread) * scale).toInt()) }
    private val allPos = IntArray(2 * allpasses)

    private val preL = FloatArray((PRE_DELAY_MS * 0.001 * sr).toInt().coerceAtLeast(1))
    private val preR = FloatArray(preL.size)
    private var prePos = 0

    private val inL = FloatArray(CHUNK)
    private val inR = FloatArray(CHUNK)
    private val wetL = FloatArray(CHUNK)
    private val wetR = FloatArray(CHUNK)

    private var feedback = 0f
    private var feedbackTarget = 0f
    private var damp1 = 0f

    init {
        set(roomSize, damp)
        feedback = feedbackTarget
    }

    /**
     * [roomSize] 0–1 sets how long the tail rings (0.9: about 4.5 s; 0.75: about 2.3 s), [damp]
     * how fast its highs fade. A new room size is approached over a few seconds, without a click.
     */
    fun set(roomSize: Float, damp: Float) {
        feedbackTarget = roomSize * 0.28f + 0.7f
        damp1 = damp * 0.4f
    }

    /** Reads the send buses and adds the wet signal into the outputs. */
    fun process(sendL: FloatArray, sendR: FloatArray, outL: FloatArray, outR: FloatArray, n: Int, wet: Float) {
        var done = 0
        while (done < n) {
            val m = minOf(CHUNK, n - done)
            chunk(sendL, sendR, outL, outR, done, m, wet)
            done += m
        }
    }

    private fun chunk(sendL: FloatArray, sendR: FloatArray, outL: FloatArray, outR: FloatArray, from: Int, n: Int, wet: Float) {
        val step = GLIDE_PER_SEC * n / sr
        feedback = if (feedback < feedbackTarget) minOf(feedbackTarget, feedback + step) else maxOf(feedbackTarget, feedback - step)

        // Pre-delay, then each side gets its own send and a quarter of the other.
        var p = prePos
        for (i in 0 until n) {
            val l = preL[p]
            val r = preR[p]
            preL[p] = sendL[from + i]
            preR[p] = sendR[from + i]
            if (++p >= preL.size) p = 0
            inL[i] = (l * OWN + r * OTHER) * INPUT_GAIN
            inR[i] = (r * OWN + l * OTHER) * INPUT_GAIN
        }
        prePos = p

        wetL.fill(0f, 0, n)
        wetR.fill(0f, 0, n)
        for (c in 0 until 2 * combs) comb(c, if (c < combs) inL else inR, if (c < combs) wetL else wetR, n)
        for (a in 0 until 2 * allpasses) allpass(a, if (a < allpasses) wetL else wetR, n)
        for (i in 0 until n) {
            outL[from + i] += wetL[i] * wet
            outR[from + i] += wetR[i] * wet
        }
    }

    /** A feedback comb read at a slowly drifting, fractional delay (four-point Hermite). */
    private fun comb(c: Int, input: FloatArray, acc: FloatArray, n: Int) {
        val buf = combBuf[c]
        val size = buf.size
        val len = combLen[c]
        val fb = feedback
        val d1 = damp1
        val d2 = 1f - d1
        var w = combPos[c]
        var store = combStore[c]
        // The drift moves in a straight line across the block towards the LFO's next value.
        modPhase[c] += modInc[c] * n
        if (modPhase[c] > 2 * PI) modPhase[c] -= 2 * PI
        var off = modNow[c]
        val dOff = (depth * sin(modPhase[c]).toFloat() - off) / n
        for (i in 0 until n) {
            off += dOff
            var rp = w - (len + off)
            if (rp < 0f) rp += size
            val i1 = rp.toInt()
            val t = rp - i1
            val i0 = if (i1 == 0) size - 1 else i1 - 1
            val i2 = if (i1 + 1 >= size) i1 + 1 - size else i1 + 1
            val i3 = if (i1 + 2 >= size) i1 + 2 - size else i1 + 2
            val y0 = buf[i0]; val y1 = buf[i1]; val y2 = buf[i2]; val y3 = buf[i3]
            val a = (3f * (y1 - y2) - y0 + y3) * 0.5f
            val b = 2f * y2 + y0 - (5f * y1 + y3) * 0.5f
            val out = ((a * t + b) * t + (y2 - y0) * 0.5f) * t + y1
            store = out * d2 + store * d1
            buf[w] = input[i] + store * fb
            if (++w >= size) w = 0
            acc[i] += out
        }
        modNow[c] = off
        combPos[c] = w
        combStore[c] = store
    }

    private fun allpass(a: Int, x: FloatArray, n: Int) {
        val buf = allBuf[a]
        var p = allPos[a]
        for (i in 0 until n) {
            val b = buf[p]
            buf[p] = x[i] + b * 0.5f
            if (++p >= buf.size) p = 0
            x[i] = b - x[i]
        }
        allPos[a] = p
    }

    companion object {
        /** The room every preset had before rooms became a per-preset choice. */
        const val DEFAULT_ROOM = 0.9f
        const val PRE_DELAY_MS = 20.0
        /** How far each comb's length drifts either way. */
        const val MOD_DEPTH_MS = 0.18
        private const val CHUNK = 256
        private const val OWN = 0.75f
        private const val OTHER = 0.25f
        /** A centred sound enters at the level it had when the send was summed to mono. */
        private const val INPUT_GAIN = 0.03f
        /** Comb feedback moves at most this much a second: 0.9 to 0.75 takes about four seconds. */
        private const val GLIDE_PER_SEC = 0.01f
    }
}
