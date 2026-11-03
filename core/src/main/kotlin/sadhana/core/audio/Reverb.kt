package sadhana.core.audio

/**
 * Freeverb (Jezar at Dreampoint, public domain): eight damped comb filters and four allpasses
 * per channel. Long, soft tails suit ambient music.
 */
class Reverb(sr: Int, roomSize: Float = 0.9f, damp: Float = 0.35f) {
    private val scale = sr / 44100.0
    private val combTunings = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
    private val allpassTunings = intArrayOf(556, 441, 341, 225)
    private val spread = 23

    private val combsL = combTunings.map { Comb((it * scale).toInt()) }
    private val combsR = combTunings.map { Comb(((it + spread) * scale).toInt()) }
    private val allL = allpassTunings.map { Allpass((it * scale).toInt()) }
    private val allR = allpassTunings.map { Allpass(((it + spread) * scale).toInt()) }

    init { set(roomSize, damp) }

    fun set(roomSize: Float, damp: Float) {
        val fb = roomSize * 0.28f + 0.7f
        val d = damp * 0.4f
        (combsL + combsR).forEach { it.feedback = fb; it.damp1 = d; it.damp2 = 1f - d }
    }

    /** Reads the send buses and adds the wet signal into the outputs. */
    fun process(sendL: FloatArray, sendR: FloatArray, outL: FloatArray, outR: FloatArray, n: Int, wet: Float) {
        for (i in 0 until n) {
            val input = (sendL[i] + sendR[i]) * 0.015f
            var l = 0f
            var r = 0f
            for (c in combsL) l += c.process(input)
            for (c in combsR) r += c.process(input)
            for (a in allL) l = a.process(l)
            for (a in allR) r = a.process(r)
            outL[i] += l * wet
            outR[i] += r * wet
        }
    }

    private class Comb(size: Int) {
        private val buf = FloatArray(size)
        private var idx = 0
        private var store = 0f
        var feedback = 0.84f
        var damp1 = 0.2f
        var damp2 = 0.8f

        fun process(x: Float): Float {
            val out = buf[idx]
            store = out * damp2 + store * damp1
            buf[idx] = x + store * feedback
            if (++idx >= buf.size) idx = 0
            return out
        }
    }

    private class Allpass(size: Int) {
        private val buf = FloatArray(size)
        private var idx = 0

        fun process(x: Float): Float {
            val b = buf[idx]
            buf[idx] = x + b * 0.5f
            if (++idx >= buf.size) idx = 0
            return b - x
        }
    }
}
