package sadhana.core.audio

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.tanh

/**
 * A tanpura: four strings tuned Pa (or Ma), Sa, Sa, low Sa, plucked in an endless cycle.
 * Each string is a Karplus-Strong waveguide; the "jawari" buzz of the curved bridge is
 * approximated by a soft saturator feeding a resonant band that sweeps upward after each pluck.
 * A faint reed drone underneath keeps the sound continuous.
 */
class TanpuraMusic(private val sr: Int, seed: Long, fixedRoot: Int? = null, level: Float = 1f) : Music {
    private val rng = Rng(seed)
    override val root: Int = rng.pick(listOf(48, 49, 50, 51, 52)).let { fixedRoot ?: it }
    private val first = if (rng.chance(0.75)) root - 5 else root - 7

    private val strings = listOf(first, root, root, root - 12).mapIndexed { k, m ->
        TanpuraString(sr, midiToHz(m.toDouble()), pan = listOf(-0.35f, -0.1f, 0.15f, 0.35f)[k], Rng(rng.nextLong()), level)
    }
    private val drone = listOf(
        PadVoice(sr, midiToHz(root - 12.0), listOf(OscSpec(Wave.SAW, 1.0, 0.5f), OscSpec(Wave.SAW, cents(5.0), 0.5f)),
            level = 0.025f * level, pan = 0f, send = 0.4f, cutoff = 500.0, attackSec = 15.0, rng = rng),
        PadVoice(sr, midiToHz(first - 12.0 + 12), listOf(OscSpec(Wave.SAW, 1.0, 0.5f)),
            level = 0.012f * level, pan = 0.2f, send = 0.4f, cutoff = 600.0, attackSec = 20.0, rng = rng),
    )
    private var cycleStart = (0.3 * sr).toLong()
    private var cycleLen = cycle()
    private var nextString = 0
    private var nextAt = cycleStart
    private var t = 0L

    /** One cycle of four plucks; the gap after the fourth is a little longer. */
    private fun cycle() = (rng.range(4.6, 5.2) * sr).toLong()

    override fun render(b: Bus, n: Int) {
        val end = t + n
        while (nextAt < end) {
            strings[nextString].pluck(rng.range(0.75, 1.0).toFloat(), delay = (nextAt - t).toInt().coerceAtLeast(0))
            nextString++
            if (nextString == 4) { nextString = 0; cycleStart += cycleLen; cycleLen = cycle() }
            nextAt = cycleStart + cycleLen * nextString * 10 / 46 + (rng.range(-0.03, 0.03) * sr).toLong()
        }
        for (s in strings) s.render(b, n)
        for (d in drone) d.render(b, n)
        t = end
    }
}

private class TanpuraString(private val sr: Int, hz: Double, pan: Float, private val rng: Rng, private val level: Float) {
    private val damping = 0.3f
    private val len: Int
    private val apCoef: Float
    private val buf: FloatArray
    private var idx = 0
    private var lpPrev = 0f
    private var apX = 0f
    private var apY = 0f
    private val loopGain: Float
    private val gl: Float
    private val gr: Float
    private val jiva = Svf()
    private val tone = Svf()
    private var sincePluck = Long.MAX_VALUE / 2
    private var pendingPluck = -1
    private var pendingVel = 0f

    init {
        val total = sr / hz
        len = floor(total - damping - 0.5).toInt()
        val frac = (total - damping - len).toFloat()
        apCoef = (1f - frac) / (1f + frac)
        buf = FloatArray(len)
        loopGain = 0.001.pow(1.0 / (11.0 * hz)).toFloat()
        panGains(pan).let { gl = it.first; gr = it.second }
        tone.set(4500.0, 0.6, sr)
    }

    fun pluck(vel: Float, delay: Int) { pendingPluck = delay; pendingVel = vel }

    private fun excite(vel: Float) {
        // Soft, slightly lowpassed noise, shaped by a pluck-position comb (1/7 of the string).
        var lp = 0f
        val comb = len / 7
        val burst = FloatArray(len) { lp += (rng.bipolar() - lp) * 0.5f; lp }
        for (i in 0 until len) {
            val shaped = burst[i] - (if (i >= comb) burst[i - comb] else 0f)
            buf[(idx + i) % len] = buf[(idx + i) % len] * 0.4f + shaped * vel * 0.45f
        }
        sincePluck = 0
    }

    fun render(b: Bus, n: Int) {
        val secSince = sincePluck.toDouble() / sr
        val centre = 900.0 + 2300.0 * (1.0 - exp(-secSince / 1.4))
        jiva.set(centre, 2.0, sr)
        for (i in 0 until n) {
            if (pendingPluck == i) { excite(pendingVel); pendingPluck = -1 }
            val out = buf[idx]
            val lp = (1f - damping) * out + damping * lpPrev
            lpPrev = out
            val ap = apCoef * lp + apX - apCoef * apY
            apX = lp; apY = ap
            buf[idx] = ap * loopGain
            if (++idx >= len) idx = 0

            val buzz = tanh(out * 2.5f) * 0.5f
            jiva.process(buzz)
            val y = tone.process(out + jiva.band * 0.3f) * 0.9f * level
            b.l[i] += y * gl; b.r[i] += y * gr
            b.sl[i] += y * 0.45f * gl; b.sr[i] += y * 0.45f * gr
        }
        if (pendingPluck >= n) pendingPluck -= n
        sincePluck += n
    }
}
