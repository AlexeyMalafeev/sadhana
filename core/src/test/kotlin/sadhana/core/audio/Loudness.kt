package sadhana.core.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/**
 * Integrated loudness after ITU-R BS.1770-4, in LUFS: K-weighting (a high shelf of +4 dB above
 * about 1.7 kHz and a high-pass at 38 Hz, roughly how loud the ear finds each band), mean square
 * over 400 ms blocks with 75% overlap, then the absolute gate at −70 LUFS and the relative gate
 * 10 LU below the ungated mean, so near-silent stretches don't count.
 *
 * With [phone] the signal first goes through a 4th-order high-pass at 150 Hz, a rough stand-in for
 * a phone speaker, which reproduces almost nothing below that.
 */
fun loudness(x: FloatArray, sr: Int, phone: Boolean = false): Double {
    val frames = x.size / 2
    val chain = { buildList {
        if (phone) { add(Biquad.highPass(150.0, 0.5412, sr)); add(Biquad.highPass(150.0, 1.3066, sr)) }
        add(Biquad.kShelf(sr))
        add(Biquad.kHighPass(sr))
    } }
    val left = chain(); val right = chain()
    val sq = DoubleArray(frames)
    for (f in 0 until frames) {
        var l = x[f * 2].toDouble(); var r = x[f * 2 + 1].toDouble()
        for (b in left) l = b.process(l)
        for (b in right) r = b.process(r)
        sq[f] = l * l + r * r
    }
    val block = (0.4 * sr).toInt(); val hop = block / 4
    val blocks = ArrayList<Double>()
    var start = 0
    while (start + block <= frames) {
        var s = 0.0
        for (i in start until start + block) s += sq[i]
        blocks += s / block
        start += hop
    }
    fun lufs(ms: Double) = -0.691 + 10 * log10(ms + 1e-20)
    val absGated = blocks.filter { lufs(it) > -70.0 }
    if (absGated.isEmpty()) return -70.0
    val relGate = lufs(absGated.average()) - 10.0
    val gated = absGated.filter { lufs(it) > relGate }
    return lufs(gated.average())
}

/** A direct-form-I biquad. */
private class Biquad(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) {
    private val b0 = b0 / a0; private val b1 = b1 / a0; private val b2 = b2 / a0
    private val a1 = a1 / a0; private val a2 = a2 / a0
    private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0

    fun process(x: Double): Double {
        val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = x; y2 = y1; y1 = y
        return y
    }

    companion object {
        fun highPass(fc: Double, q: Double, sr: Int): Biquad {
            val w = 2 * PI * fc / sr; val c = cos(w); val alpha = sin(w) / (2 * q)
            return Biquad((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + alpha, -2 * c, 1 - alpha)
        }

        // The two K-weighting stages as libebur128 derives them for any sample rate.
        fun kShelf(sr: Int): Biquad {
            val k = tan(PI * 1681.974450955533 / sr); val q = 0.7071752369554196
            val vh = 10.0.pow(3.999843853973347 / 20); val vb = vh.pow(0.4996667741545416)
            return Biquad(vh + vb * k / q + k * k, 2 * (k * k - vh), vh - vb * k / q + k * k, 1 + k / q + k * k, 2 * (k * k - 1), 1 - k / q + k * k)
        }

        fun kHighPass(sr: Int): Biquad {
            val k = tan(PI * 38.13547087602444 / sr); val q = 0.5003270373238773
            return Biquad(1.0, -2.0, 1.0, 1 + k / q + k * k, 2 * (k * k - 1), 1 - k / q + k * k)
        }
    }
}
