package sadhana.core.audio

import kotlin.math.floor
import kotlin.math.pow

/**
 * A santoor (the hammered dulcimer of Kashmir) played slowly and freely in a five-note raga over
 * a quiet drone on Sa and Pa. There is no beat: gestures of the two light hammers at irregular
 * times, separated by uneven pauses. A gesture is a single strike, a hammer left to bounce on one
 * note (a handful of strikes that quicken and fade), a short run along neighbouring notes, a note
 * with its octave, or a low Sa or Pa. The melody wanders by small steps and drifts back to the
 * middle of the range.
 *
 * Each note is a course of two strings a few cents apart, which gives the instrument its shimmer;
 * each string is a Karplus-Strong waveguide, struck again where it already rings.
 *
 * With [dayPart] the scale is one that belongs to that time of day.
 */
class SantoorMusic(private val sr: Int, seed: Long, pure: Boolean = false, dayPart: DayPart? = null, echo: Boolean = true, private val legacy: Boolean = false) : Music {
    private val repeats = if (echo) EchoLayer(sr, .8414f) else null
    private val rng = Rng(seed)
    private val touch = Rng(seed xor 0x14EBA76F112346ABL)
    private val hammer = if (legacy) null else Hammer(sr)
    override var energy = Energy.NEUTRAL
    override val root: Int = rng.pick(listOf(50, 51, 52, 53, 54))
    private val tuning = Tuning(root, pure)
    private val chosen = rng.pick(pentatonicRagas(dayPart))
    override val scaleName = chosen.label
    private val scale = chosen.notes
    /** From Pa below Sa to two octaves above it. */
    private val pitches = (root - 5..root + 24).filter { Math.floorMod(it - root, 12) in scale }.toIntArray()
    private val home = pitches.indexOf(root)
    private val courses = Array(pitches.size) { k ->
        val hz = tuning.hz(pitches[k])
        val pan = -0.6f + 1.2f * k / (pitches.size - 1)
        val ring = 7.5 - 4.0 * k / (pitches.size - 1)
        val detune = cents(rng.range(2.0, 4.0))
        arrayOf(StruckString(sr, hz, pan - 0.06f, ring, Rng(rng.nextLong())), StruckString(sr, hz * detune, pan + 0.06f, ring * 0.9, Rng(rng.nextLong())))
    }

    private val droneSa = PadVoice(sr, midiToHz(root - 12.0), listOf(OscSpec(Wave.SAW, 1.0, 0.5f), OscSpec(Wave.SAW, cents(5.0), 0.5f)),
        level = 0.05932658f, pan = 0f, send = 0.45f, cutoff = 480.0, attackSec = 12.0, rng = rng)
    private val dronePa = PadVoice(sr, tuning.hz(root - 5), listOf(OscSpec(Wave.SAW, 1.0, 0.5f), OscSpec(Wave.TRIANGLE, 2.0, 0.2f)),
        level = 0.03164084f, pan = 0.2f, send = 0.45f, cutoff = 560.0, attackSec = 16.0, rng = rng)
    private val droneSwell = Lfo(rng.range(22.0, 34.0), rng.d())

    // Strikes still to come, by sample time: a fixed pool, so scheduling never allocates.
    private val dueAt = LongArray(QUEUE)
    private val dueCourse = IntArray(QUEUE)
    private val dueVel = FloatArray(QUEUE)
    private var due = 0

    private var pos = home
    private var nextGesture = (1.2 * sr).toLong()
    private var t = 0L

    private fun strike(course: Int, vel: Float, at: Long) {
        if (due == QUEUE) return
        dueAt[due] = at; dueCourse[due] = course; dueVel[due] = vel
        due++
    }

    /** A small step along the strings, drifting back to the middle when it strays. */
    private fun walk(): Int {
        // The middle it drifts back to: around Sa at low energy, the upper octave at high.
        val mid = home + (if (energy < 0.3f) 1 else if (energy > 0.75f) 6 else 4)
        val pull = if (pos - mid > 3) -1 else if (mid - pos > 3) 1 else 0
        pos = (pos + rng.pick(listOf(-2, -1, -1, 1, 1, 2)) + pull).coerceIn(0, pitches.size - 1)
        return pos
    }

    private fun vel() = rng.range(0.55, 0.9).toFloat() * eGain(0.75, 1.1)

    /** The hammer left to bounce on [course]: strikes that come quicker and softer. Returns its length in samples. */
    private fun bounce(course: Int, at: Long, first: Float): Long {
        val count = 5 + rng.int(5)
        var gap = rng.range(0.1, 0.14)
        var at2 = at
        var v = first
        for (k in 0 until count) {
            val rebound = k > 0 && !legacy
            // Move only the rebound, keeping the next gesture on its original schedule.
            val offset = if (rebound) (gap * sr * touch.range(-.07, .07)).toLong() else 0L
            val force = if (rebound) v * touch.range(.91, 1.09).toFloat() else v
            strike(course, force, at2 + offset)
            at2 += (gap * sr).toLong()
            gap *= 0.84
            v *= 0.83f
        }
        return at2 - at
    }

    /** One gesture starting [at]. Returns how long it lasts, in samples. */
    private fun gesture(at: Long): Long {
        // At home, only Sa, its octave and the Pa below.
        if (atHome) {
            pos = rng.pick(listOf(home, home, home + scale.size, 0))
            strike(pos, vel(), at)
            return 0
        }
        val r0 = rng.d()
        // Low energy: single strikes and the odd low one. High energy: more runs and bounces.
        val r = if (energy < 0.25f) (if (r0 < 0.85) 0.0 else 0.95) else if (energy > 0.75f && r0 < 0.2) 0.5 else r0
        return when {
            r < 0.4 -> { strike(walk(), vel(), at); 0 }
            r < 0.58 -> bounce(walk(), at, vel())
            r < 0.78 -> {
                // A run of three to six neighbouring notes, up or down; at the peak the last one bounces.
                val dir = if (rng.chance(0.5)) 1 else -1
                val count = 3 + rng.int(4)
                var at2 = at
                for (k in 0 until count) {
                    pos = (pos + dir).coerceIn(0, pitches.size - 1)
                    strike(pos, vel() * (0.8f + 0.2f * k / count), at2)
                    at2 += (rng.range(0.14, 0.24) * sr).toLong()
                }
                if (atPeak) at2 += bounce(pos, at2, vel() * 0.8f)
                at2 - at
            }
            r < 0.9 -> {
                // Both hammers: a note and its octave (or the nearest string to it).
                val p = walk()
                val other = if (p + scale.size < pitches.size) p + scale.size else p - scale.size
                strike(p, vel(), at); strike(other, vel() * 0.8f, at + (rng.range(0.0, 0.025) * sr).toLong())
                0
            }
            else -> { strike(if (rng.chance(0.6)) home else 0, rng.range(0.7, 0.95).toFloat(), at); 0 }
        }
    }

    /** Uneven pauses: mostly 0.8–2.6 s, sometimes longer, now and then a rest. */
    private fun pause(): Double {
        val r = rng.d()
        return when {
            r < 0.6 -> rng.range(0.8, 2.6)
            r < 0.9 -> rng.range(2.6, 4.5)
            else -> rng.range(5.0, 8.0)
        } * eScale(2.2, 0.65)
    }

    override fun render(b: Bus, n: Int) {
        val end = t + n
        while (nextGesture < end) {
            val len = gesture(maxOf(nextGesture, t))
            nextGesture += len + (pause() * sr).toLong()
        }
        // Hand over the strikes that fall in this block.
        var k = 0
        while (k < due) {
            if (dueAt[k] < end) {
                val delay = (dueAt[k] - t).toInt().coerceAtLeast(0)
                val bright = (0.1 + 0.2 * dueVel[k]).toFloat()
                hammer?.strike(dueVel[k], delay)
                for (s in courses[dueCourse[k]]) s.strike(dueVel[k], bright, delay)
                due--
                dueAt[k] = dueAt[due]; dueCourse[k] = dueCourse[due]; dueVel[k] = dueVel[due]
            } else k++
        }
        if (repeats == null) strings(b, n) else repeats.render(b, n) { strings(it, n) }
        val cut = 480.0 + 120.0 * droneSwell.step(n.toDouble() / sr)
        droneSa.cutoff = cut; dronePa.cutoff = cut + 80.0
        droneSa.render(b, n); dronePa.render(b, n)
        t = end
    }

    private fun strings(b: Bus, n: Int) {
        for (c in courses) for (s in c) s.render(b, n)
        hammer?.render(b, n)
    }

    private companion object { const val QUEUE = 64 }
}

/**
 * One steel string under a light hammer: a Karplus-Strong loop with a gentle low-pass (the highs
 * die first) and an all-pass for fine tuning. A strike adds to whatever still rings.
 */
private class StruckString(private val sr: Int, hz: Double, pan: Float, private val ringSec: Double, private val rng: Rng) {
    private val damping = 0.16f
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
    private var sinceStrike = Long.MAX_VALUE / 2
    private var pending = -1
    private var pendingVel = 0f
    private var pendingBright = 0.5f
    private val tone = Svf()

    init {
        tone.set(5200.0, 0.6, sr)
        val total = sr / hz
        len = floor(total - damping - 0.5).toInt().coerceAtLeast(2)
        val frac = (total - damping - len).toFloat()
        apCoef = (1f - frac) / (1f + frac)
        buf = FloatArray(len)
        burst = FloatArray(len)
        loopGain = 0.001.pow(1.0 / (ringSec * hz)).toFloat()
        panGains(pan.coerceIn(-1f, 1f)).let { gl = it.first; gr = it.second }
    }

    /** [bright] is the hammer's low-pass coefficient: a harder strike is brighter. */
    fun strike(vel: Float, bright: Float, delay: Int) { pending = delay; pendingVel = vel; pendingBright = bright }

    private fun excite(vel: Float, bright: Float) {
        // Low-passed noise, shaped by where the hammer lands (a ninth of the way along the string).
        var lp = 0f
        val comb = (len / 9).coerceAtLeast(1)
        for (i in 0 until len) { lp += (rng.bipolar() - lp) * bright; burst[i] = lp }
        // A softer hammer passes less of the noise: make up for it, so brightness isn't loudness.
        val gain = vel * 0.55f / kotlin.math.sqrt(bright)
        for (i in 0 until len) {
            val shaped = burst[i] - (if (i >= comb) burst[i - comb] else 0f)
            val j = (idx + i) % len
            buf[j] = buf[j] * 0.4f + shaped * gain
        }
        sinceStrike = 0
    }

    fun render(b: Bus, n: Int) {
        // Effectively silent a little after its ring time: skip it until the next strike.
        if (pending < 0 && sinceStrike > (ringSec * 1.4 * sr).toLong()) return
        for (i in 0 until n) {
            if (pending == i) { excite(pendingVel, pendingBright); pending = -1 }
            val out = buf[idx]
            val lp = (1f - damping) * out + damping * lpPrev
            lpPrev = out
            val ap = apCoef * lp + apX - apCoef * apY
            apX = lp; apY = ap
            buf[idx] = ap * loopGain
            if (++idx >= len) idx = 0
            val y = tone.process(out) * LEVEL
            b.l[i] += y * gl; b.r[i] += y * gr
            b.sl[i] += y * 0.4f * gl; b.sr[i] += y * 0.4f * gr
        }
        if (pending >= n) pending -= n
        sinceStrike += n
    }

    private companion object { const val LEVEL = 0.22083507f }
}

/** One short wooden contact per pair of strings. Sum simultaneous hammers before filtering. */
private class Hammer(sr: Int) {
    private val impulses = FloatArray(Mixer.BLOCK)
    private val body = Svf().apply { set(820.0, 6.0, sr) }
    private val edge = Svf().apply { set(2380.0, 3.0, sr) }
    private val gain = .14f * sr / 44100f
    private var remaining = 0
    private val length = sr / 40

    fun strike(velocity: Float, delay: Int) {
        impulses[delay] += velocity * gain
        remaining = maxOf(remaining, delay + length)
    }

    fun render(b: Bus, n: Int) {
        val count = minOf(n, remaining)
        for (i in 0 until count) {
            val x = impulses[i]
            impulses[i] = 0f
            val y = body.process(x) + .26f * edge.process(x)
            b.l[i] += y; b.r[i] += y
            b.sl[i] += .4f * y; b.sr[i] += .4f * y
        }
        remaining -= count
    }
}
