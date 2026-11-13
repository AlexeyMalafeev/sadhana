package sadhana.core.audio

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.tanh

/**
 * Tanpura strings that wander: the instrument's buzzing, ringing tone, but instead of the
 * traditional four-note cycle (which repeats and draws attention), each pluck picks a note of
 * a pentatonic raga scale by a slow random walk, at irregular times. There is no cycle, no
 * fixed gap and no pattern to latch onto: gaps of one to four seconds, the odd quick pair, the
 * odd longer rest. The walk leans back towards Sa and often comes to rest on Sa or Pa; a low
 * Sa is plucked now and then to ground it, and a faint reed drone keeps the sound continuous.
 * About once a minute a swarmandal (a small harp) is swept across the scale.
 *
 * Each string is a Karplus-Strong waveguide; the "jawari" buzz of the curved bridge is
 * approximated by a soft saturator feeding a resonant band that sweeps upward after each pluck.
 *
 * As Bansuri's accompaniment ([solo] false) it plucks only Pa, Sa and upper Sa, still at
 * irregular times, and leaves out the harp, so it never competes with the flute; [second] moves
 * its Pa to Ma (5) for the ragas that have no Pa.
 *
 * With [dayPart] the scale is one that belongs to that time of day.
 */
class TanpuraMusic(
    private val sr: Int, seed: Long, fixedRoot: Int? = null, private val level: Float = 1f,
    private val solo: Boolean = true, pure: Boolean = false, second: Int = 7, dayPart: DayPart? = null,
) : Music {
    private val rng = Rng(seed)
    override var energy = Energy.NEUTRAL
    override val root: Int = rng.pick(listOf(48, 49, 50, 51, 52)).let { fixedRoot ?: it }
    private val tuning = Tuning(root, pure)

    private val scale = if (solo) rng.pick(pentatonicRagas(dayPart)) else intArrayOf(0, second)
    /** From Pa below Sa to Pa above the upper Sa. */
    private val pitches = (root - 5..root + 19).filter { Math.floorMod(it - root, 12) in scale }.toIntArray()
    private val home = pitches.indexOf(root)
    private val strings = Array(pitches.size) { k ->
        TanpuraString(sr, tuning.hz(pitches[k]), pan = -0.45f + 0.9f * k / (pitches.size - 1), rng = Rng(rng.nextLong()))
    }
    private val lowSa = TanpuraString(sr, midiToHz(root - 12.0), pan = 0f, rng = Rng(rng.nextLong()))
    private val steps = intArrayOf(-2, -1, -1, 1, 1, 2, 0)
    private var pos = home
    private var nextPluck = sec(0.4)
    private var nextLow = sec(rng.range(2.0, 5.0))

    private val droneSa = PadVoice(sr, midiToHz(root - 12.0), listOf(OscSpec(Wave.SAW, 1.0, 0.5f), OscSpec(Wave.SAW, cents(5.0), 0.5f)),
        level = 0.025f * level, pan = 0f, send = 0.4f, cutoff = 500.0, attackSec = 15.0, rng = rng)
    private val dronePa = PadVoice(sr, tuning.hz(root - 12 + second), listOf(OscSpec(Wave.SAW, 1.0, 0.5f)),
        level = 0.012f * level, pan = 0.2f, send = 0.4f, cutoff = 600.0, attackSec = 20.0, rng = rng)
    private val strokes = mutableListOf<Voice>()
    private var nextStroke = sec(rng.range(30.0, 60.0))
    private var t = 0L

    private fun sec(s: Double) = (s * sr).toLong()

    /** The next note: a small step, pulled home when far, and now and then straight to Sa or Pa. */
    private fun step() {
        pos = when {
            !solo -> rng.int(pitches.size)
            atHome -> if (rng.chance(0.6)) home else 0  // Sa, or Pa below
            rng.chance(0.15) -> if (rng.chance(0.6)) home else pitches.indexOf(root + 7).takeIf { it >= 0 } ?: home
            else -> {
                val pull = if (pos - home > 4) -1 else if (home - pos > 2) 1 else 0
                // At low energy the walk keeps to the lower strings.
                (pos + steps[rng.int(steps.size)] + pull).coerceIn(0, if (energy < 0.3f) minOf(home + 2, pitches.size - 1) else pitches.size - 1)
            }
        }
    }

    /** Irregular gaps: mostly 1–2.6 s, sometimes longer, now and then a quick pair or a rest. */
    private fun gap(): Double {
        val r = rng.d()
        return when {
            r < 0.12 -> rng.range(0.3, 0.6)
            r < 0.65 -> rng.range(1.0, 2.6)
            r < 0.92 -> rng.range(2.6, 4.2)
            else -> rng.range(5.0, 9.0)
        } * (if (solo) 1.0 else 1.4) * eScale(1.8, 0.75)
    }

    /** A swarmandal stroke: a quick glissando across the scale, [up] or down, starting in [after] seconds. Returns [up]. */
    private fun stroke(up: Boolean = rng.chance(0.6), after: Double = 0.0): Boolean {
        val notes = (root + 12..root + 31).filter { Math.floorMod(it - root, 12) in scale }
        val count = minOf(notes.size, 6 + rng.int(6))
        val startIdx = if (up) 0 else notes.size - 1
        val gap = rng.range(0.045, 0.08)
        for (k in 0 until count) {
            val m = notes[if (up) startIdx + k else startIdx - k]
            val p = (k.toFloat() / count - 0.5f) * (if (up) 1.2f else -1.2f)
            strokes += BellVoice(sr, tuning.hz(m),
                ratios = doubleArrayOf(1.0, 2.0, 3.0, 4.01), amps = floatArrayOf(1f, 0.45f, 0.25f, 0.12f),
                t60 = doubleArrayOf(3.5, 2.2, 1.3, 0.8), level = 0.028f * level * (1f - 0.3f * k / count),
                pan = p, send = 0.7f, strike = 0.01f, delaySamples = ((after + k * gap) * sr).toInt(), rng = rng)
        }
        return up
    }

    private fun pluck(s: TanpuraString, vel: Double, at: Long) =
        s.pluck(vel.toFloat(), rng.range(0.35, 0.65).toFloat(), rng.range(0.18, 0.4).toFloat(), delay = (at - t).toInt().coerceAtLeast(0))

    override fun render(b: Bus, n: Int) {
        val end = t + n
        while (nextPluck < end) {
            pluck(strings[pos], rng.range(0.6, 1.0) * eScale(0.75, 1.1), nextPluck)
            step()
            nextPluck += sec(gap())
        }
        while (nextLow < end) {
            pluck(lowSa, rng.range(0.7, 0.95), nextLow)
            nextLow += sec(rng.range(5.0, 14.0))
        }
        if (solo && t >= nextStroke) {
            // No harp at low energy; at the peak a second sweep answers the first, the other way.
            if (energy >= 0.3f) { val up = stroke(); if (atPeak) stroke(!up, after = 1.5) }
            nextStroke = t + sec(rng.range(45.0, 100.0) * eScale(2.0, 0.6))
        }

        for (s in strings) s.render(b, n, level * 1.35f)
        lowSa.render(b, n, level * 1.35f)
        droneSa.render(b, n); dronePa.render(b, n)
        strokes.renderAll(b, n)
        t = end
    }
}

/** Five-note raga scales for the plucked and struck presets: any of four, or with [dayPart] those of that time of day. */
internal fun pentatonicRagas(dayPart: DayPart?): List<IntArray> = when (dayPart) {
    null -> listOf(
        intArrayOf(0, 2, 4, 7, 9),   // Bhupali
        intArrayOf(0, 2, 5, 7, 9),   // Durga
        intArrayOf(0, 2, 5, 7, 10),  // Madhmad Sarang
        intArrayOf(0, 3, 5, 7, 10),  // Dhani
    )
    DayPart.MORNING -> listOf(
        intArrayOf(0, 2, 4, 7, 9),   // Deshkar
        intArrayOf(0, 1, 4, 7, 8),   // Bibhas
        intArrayOf(0, 1, 5, 7, 8),   // Gunkali
    )
    DayPart.AFTERNOON -> listOf(
        intArrayOf(0, 2, 5, 7, 10),  // Madhmad Sarang
        intArrayOf(0, 3, 5, 7, 10),  // Dhani
    )
    DayPart.EVENING -> listOf(
        intArrayOf(0, 2, 4, 7, 9),   // Bhupali
        intArrayOf(0, 2, 4, 7, 11),  // Hamsadhwani
    )
    DayPart.NIGHT -> listOf(
        intArrayOf(0, 2, 5, 7, 9),   // Durga
        intArrayOf(0, 2, 3, 7, 9),   // Shivaranjani
    )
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
        if (silentFor > 0 && pendingPluck < 0) { sincePluck += n; return }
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
