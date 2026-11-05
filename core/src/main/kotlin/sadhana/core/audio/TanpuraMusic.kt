package sadhana.core.audio

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.tanh

/**
 * Two tanpuras, as on a concert stage: four strings each, tuned Pa (or Ma, or Ni), Sa, Sa,
 * low Sa, plucked in endless cycles. Each string is a Karplus-Strong waveguide; the "jawari"
 * buzz of the curved bridge is approximated by a soft saturator feeding a resonant band that
 * sweeps upward after each pluck.
 *
 * A single tanpura repeats the same four notes, so the variety comes from what a real
 * performance has: the second, higher tanpura cycles at its own slightly different speed, so
 * the two drift in and out of step and the combined pattern keeps changing, and it comes and
 * goes; each player's tempo wanders slowly; every pluck differs a little in strength,
 * brightness and buzz; every few minutes the first string is retuned; and now and then a
 * swarmandal (a small harp) is swept across the scale. A faint reed drone underneath keeps the
 * sound continuous. As accompaniment (Bansuri) it keeps its tuning and leaves out the harp,
 * so it never clashes with the raga.
 */
class TanpuraMusic(
    private val sr: Int, seed: Long, fixedRoot: Int? = null, private val level: Float = 1f,
    /** False for accompaniment: no retuning, no harp. */
    private val solo: Boolean = true,
) : Music {
    private val rng = Rng(seed)
    override val root: Int = rng.pick(listOf(48, 49, 50, 51, 52)).let { fixedRoot ?: it }
    /** The first string, in semitones below Sa: 5 (Pa), 7 (Ma) or 1 (Ni). */
    private var firstBelow = if (rng.chance(0.75)) 5 else 7

    private val lower = Player(root, gain = 1f, pan = 0f, spread = 0.35f, cycleSec = rng.range(4.7, 5.2), startSec = 0.3)
    private val upper = Player(root + 12, gain = 0f, pan = 0.1f, spread = 0.55f, cycleSec = rng.range(4.3, 4.6), startSec = rng.range(1.5, 3.0))
    private var upperTarget = 0f
    private var nextUpperChange = sec(rng.range(25.0, 50.0))
    private var nextRetune = sec(rng.range(150.0, 240.0))

    private val droneSa = PadVoice(sr, midiToHz(root - 12.0), listOf(OscSpec(Wave.SAW, 1.0, 0.5f), OscSpec(Wave.SAW, cents(5.0), 0.5f)),
        level = 0.025f * level, pan = 0f, send = 0.4f, cutoff = 500.0, attackSec = 15.0, rng = rng)
    private var droneFirst = firstDrone(20.0)
    private val droneFading = mutableListOf<PadVoice>()

    private fun firstDrone(attack: Double) = PadVoice(sr, midiToHz(root - firstBelow.toDouble()), listOf(OscSpec(Wave.SAW, 1.0, 0.5f)),
        level = 0.012f * level, pan = 0.2f, send = 0.4f, cutoff = 600.0, attackSec = attack, rng = rng)
    private val strokes = mutableListOf<Voice>()
    private var nextStroke = sec(rng.range(30.0, 60.0))
    private var t = 0L

    private fun sec(s: Double) = (s * sr).toLong()

    /** One tanpura: its four strings, its own cycle and tempo drift. */
    private inner class Player(private val sa: Int, var gain: Float, pan: Float, private val spread: Float, cycleSec: Double, startSec: Double) {
        private val pans = floatArrayOf(pan - spread, pan - spread / 3, pan + spread / 3, pan + spread)
        val strings = arrayOf(string(sa - firstBelow, 0), string(sa, 1), string(sa, 2), string(sa - 12, 3))
        /** Strings retired by a retuning, left to ring out. */
        val ringing = mutableListOf<TanpuraString>()
        private val baseCycle = cycleSec
        private val drift = Lfo(rng.range(80.0, 150.0), rng.d())
        private var cycleStart = sec(startSec)
        private var cycleLen = cycle(0.0)
        private var next = 0
        private var nextAt = cycleStart

        private fun string(m: Int, k: Int) = TanpuraString(sr, midiToHz(m.toDouble()), pans[k], Rng(rng.nextLong()))

        /** One cycle of four plucks; the gap after the fourth is a little longer. Tempo wanders ±6%. */
        private fun cycle(sec: Double) = ((baseCycle * (1.0 + 0.06 * drift.step(sec)) + rng.range(-0.1, 0.1)) * sr).toLong()

        fun retune() {
            ringing += strings[0]
            strings[0] = string(sa - firstBelow, 0)
        }

        fun render(b: Bus, n: Int, end: Long) {
            while (nextAt < end) {
                // The first string is plucked a touch harder; the rest vary freely.
                val vel = (if (next == 0) rng.range(0.8, 1.0) else rng.range(0.6, 0.95)).toFloat()
                strings[next].pluck(vel, rng.range(0.35, 0.65).toFloat(), rng.range(0.18, 0.4).toFloat(),
                    delay = (nextAt - t).toInt().coerceAtLeast(0))
                next++
                if (next == 4) { next = 0; cycleStart += cycleLen; cycleLen = cycle(cycleLen.toDouble() / sr) }
                nextAt = cycleStart + cycleLen * next * 10 / 46 + (rng.range(-0.04, 0.04) * sr).toLong()
            }
            val g = gain * level
            for (s in strings) s.render(b, n, g)
            for (s in ringing) s.render(b, n, g)
            if (ringing.isNotEmpty() && ringing[0].silentFor > sec(1.0)) ringing.removeAt(0)
        }
    }

    /** A swarmandal stroke: a quick glissando across the scale, up or down. */
    private fun stroke() {
        val scale = when (firstBelow) { 7 -> intArrayOf(0, 2, 5, 7, 9); 1 -> intArrayOf(0, 2, 4, 7, 11); else -> intArrayOf(0, 2, 4, 7, 9) }
        val notes = (root + 12..root + 31).filter { Math.floorMod(it - root, 12) in scale }
        val up = rng.chance(0.6)
        val count = minOf(notes.size, 6 + rng.int(6))
        val startIdx = if (up) 0 else notes.size - 1
        val gap = rng.range(0.045, 0.08)
        for (k in 0 until count) {
            val m = notes[if (up) startIdx + k else startIdx - k]
            val p = (k.toFloat() / count - 0.5f) * (if (up) 1.2f else -1.2f)
            strokes += BellVoice(sr, midiToHz(m.toDouble()),
                ratios = doubleArrayOf(1.0, 2.0, 3.0, 4.01), amps = floatArrayOf(1f, 0.45f, 0.25f, 0.12f),
                t60 = doubleArrayOf(3.5, 2.2, 1.3, 0.8), level = 0.028f * level * (1f - 0.3f * k / count),
                pan = p, send = 0.7f, strike = 0.01f, delaySamples = (k * gap * sr).toInt(), rng = rng)
        }
    }

    override fun render(b: Bus, n: Int) {
        val end = t + n
        if (t >= nextUpperChange) {
            // The second tanpura joins, plays a while, sometimes softly, then rests.
            upperTarget = if (upperTarget > 0f && rng.chance(0.5)) 0f else rng.pick(listOf(0.35f, 0.5f, 0.6f))
            nextUpperChange = t + sec(if (upperTarget == 0f) rng.range(30.0, 60.0) else rng.range(50.0, 110.0))
        }
        upper.gain += (upperTarget - upper.gain) * (n.toFloat() / (6f * sr))
        if (solo && t >= nextRetune) {
            firstBelow = when (firstBelow) { 5 -> if (rng.chance(0.7)) 7 else 1; else -> 5 }
            lower.retune(); upper.retune()
            droneFirst.release(8.0); droneFading += droneFirst; droneFirst = firstDrone(10.0)
            nextRetune = t + sec(if (firstBelow == 5) rng.range(180.0, 300.0) else rng.range(70.0, 130.0))
        }
        if (solo && t >= nextStroke) { stroke(); nextStroke = t + sec(rng.range(45.0, 100.0)) }

        lower.render(b, n, end)
        upper.render(b, n, end)
        droneSa.render(b, n); droneFirst.render(b, n)
        droneFading.renderAll(b, n)
        strokes.renderAll(b, n)
        t = end
    }
}

private class TanpuraString(private val sr: Int, hz: Double, pan: Float, private val rng: Rng) {
    private val damping = 0.3f
    private val len: Int
    private val apCoef: Float
    private val buf: FloatArray
    private val burst: FloatArray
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
    private var pendingBright = 0.5f
    private var pendingBuzz = 0.3f
    private var buzzMix = 0.3f
    var silentFor = 0L
        private set

    init {
        val total = sr / hz
        len = floor(total - damping - 0.5).toInt()
        val frac = (total - damping - len).toFloat()
        apCoef = (1f - frac) / (1f + frac)
        buf = FloatArray(len)
        burst = FloatArray(len)
        loopGain = 0.001.pow(1.0 / (11.0 * hz)).toFloat()
        panGains(pan).let { gl = it.first; gr = it.second }
        tone.set(4500.0, 0.6, sr)
    }

    /** [bright] is the pluck's low-pass coefficient (higher is brighter); [buzz] the jawari mix. */
    fun pluck(vel: Float, bright: Float, buzz: Float, delay: Int) {
        pendingPluck = delay; pendingVel = vel; pendingBright = bright; pendingBuzz = buzz
    }

    private fun excite(vel: Float, bright: Float) {
        // Soft, slightly lowpassed noise, shaped by a pluck-position comb (1/7 of the string).
        var lp = 0f
        val comb = len / 7
        for (i in 0 until len) { lp += (rng.bipolar() - lp) * bright; burst[i] = lp }
        for (i in 0 until len) {
            val shaped = burst[i] - (if (i >= comb) burst[i - comb] else 0f)
            buf[(idx + i) % len] = buf[(idx + i) % len] * 0.4f + shaped * vel * 0.45f
        }
        sincePluck = 0
        silentFor = 0
    }

    fun render(b: Bus, n: Int, level: Float) {
        val secSince = sincePluck.toDouble() / sr
        val centre = 900.0 + 2300.0 * (1.0 - exp(-secSince / 1.4))
        jiva.set(centre, 2.0, sr)
        val g = 0.9f * level
        for (i in 0 until n) {
            if (pendingPluck == i) { excite(pendingVel, pendingBright); buzzMix = pendingBuzz; pendingPluck = -1 }
            val out = buf[idx]
            val lp = (1f - damping) * out + damping * lpPrev
            lpPrev = out
            val ap = apCoef * lp + apX - apCoef * apY
            apX = lp; apY = ap
            buf[idx] = ap * loopGain
            if (++idx >= len) idx = 0

            val buzz = tanh(out * 2.5f) * 0.5f
            jiva.process(buzz)
            val y = tone.process(out + jiva.band * buzzMix) * g
            b.l[i] += y * gl; b.r[i] += y * gr
            b.sl[i] += y * 0.45f * gl; b.sr[i] += y * 0.45f * gr
        }
        if (pendingPluck >= n) pendingPluck -= n
        sincePluck += n
        // Rings for about 11 s; after 14 s without a pluck it is effectively silent.
        if (sincePluck > 14L * sr) silentFor += n
    }
}
