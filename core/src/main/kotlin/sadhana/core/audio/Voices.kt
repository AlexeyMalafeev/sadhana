package sadhana.core.audio

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

/** Stereo dry signal plus a stereo send into the reverb. */
class Bus(size: Int) {
    val l = FloatArray(size)
    val r = FloatArray(size)
    val sl = FloatArray(size)
    val sr = FloatArray(size)

    fun clear(n: Int) {
        l.fill(0f, 0, n); r.fill(0f, 0, n); sl.fill(0f, 0, n); sr.fill(0f, 0, n)
    }
}

abstract class Voice(delaySamples: Int = 0) {
    /** Silent samples before the voice starts; lets sequenced notes land between blocks. */
    protected var delay = delaySamples
    internal val waiting get() = delay > 0
    abstract val done: Boolean
    abstract fun render(b: Bus, n: Int)

    /** Renders after the start delay; [start] is the first sample index to write. */
    protected inline fun forEachSample(n: Int, body: (Int) -> Unit) {
        val start = minOf(delay, n)
        delay -= start
        for (i in start until n) body(i)
    }
}

class OscSpec(val wave: Wave, val ratio: Double, val gain: Float)

fun cents(c: Double) = 2.0.pow(c / 1200.0)

/**
 * A sustained, filtered voice: several oscillators (detuned for chorus), a lowpass, a slow
 * envelope and stereo placement. Drones, pads and basses are all made of these.
 */
class PadVoice(
    private val sr: Int,
    hz: Double,
    specs: List<OscSpec>,
    var level: Float,
    pan: Float,
    var send: Float,
    var cutoff: Double,
    attackSec: Double,
    private val q: Double = 0.7,
    /** If >= 0, release automatically after this many samples. */
    private var holdSamples: Int = -1,
    private val autoReleaseSec: Double = 2.0,
    /** Optional cutoff sweep from [cutoff] to this value over [sweepSamples]. */
    private val cutoffEnd: Double = -1.0,
    private val sweepSamples: Int = 0,
    delaySamples: Int = 0,
    rng: Rng? = null,
) : Voice(delaySamples) {
    private val oscs = Array(specs.size) { Osc(hz * specs[it].ratio, specs[it].wave, rng?.f() ?: 0f) }
    private val gains = FloatArray(specs.size) { specs[it].gain }
    private val env = Env(sr).apply { attack(attackSec) }
    private val filter = Svf()
    private val gl: Float
    private val gr: Float
    private val cutoffStart = cutoff
    private var age = 0

    /** Free for the owner's bookkeeping (e.g. which note this is). */
    var tag = 0

    init { panGains(pan).let { gl = it.first; gr = it.second } }

    fun release(sec: Double) = env.release(sec)
    val releasing get() = env.releasing
    override val done get() = env.finished

    override fun render(b: Bus, n: Int) {
        if (delay >= n) { delay -= n; return }
        if (sweepSamples > 0 && cutoffEnd > 0) {
            val t = (age.toDouble() / sweepSamples).coerceAtMost(1.0)
            cutoff = cutoffStart + (cutoffEnd - cutoffStart) * t
        }
        filter.set(cutoff, q, sr)
        val lv = level
        val s = send
        forEachSample(n) { i ->
            var x = 0f
            for (k in oscs.indices) x += oscs[k].next(sr) * gains[k]
            val y = filter.process(x) * env.next() * lv
            b.l[i] += y * gl; b.r[i] += y * gr
            b.sl[i] += y * s * gl; b.sr[i] += y * s * gr
            if (holdSamples >= 0 && --holdSamples < 0) env.release(autoReleaseSec)
        }
        age += n
    }
}

/**
 * Struck metal: inharmonic partials decaying exponentially. Each partial can be a slightly
 * detuned pair, which gives singing bowls their slow beating shimmer.
 */
class BellVoice(
    sr: Int,
    hz: Double,
    ratios: DoubleArray,
    amps: FloatArray,
    t60: DoubleArray,
    beats: DoubleArray? = null,
    private val level: Float,
    pan: Float,
    private val send: Float,
    private val strike: Float = 0f,
    delaySamples: Int = 0,
    rng: Rng = Rng(1),
    attackSec: Double = 0.004,
    attackSpread: Float? = null,
) : Voice(delaySamples) {
    private val count = ratios.size * (if (beats != null) 2 else 1)
    private val phase = FloatArray(count) { rng.f() }
    private val inc = FloatArray(count)
    private val amp = FloatArray(count)
    private val decay = FloatArray(count)
    private val gl: Float
    private val gr: Float
    private val attackLen = (sr * attackSec).toInt()
    private var age = 0
    private val noise = Rng(rng.nextLong())
    private var noiseLp = 0f
    private val strikeDecay = exp(ln(0.001) / (0.02 * sr)).toFloat()
    private var strikeAmp = strike

    init {
        panGains(pan).let { gl = it.first; gr = it.second }
        for (p in ratios.indices) {
            val d = exp(ln(0.001) / (t60[p] * sr)).toFloat()
            if (beats == null) {
                inc[p] = (hz * ratios[p] / sr).toFloat(); amp[p] = amps[p]; decay[p] = d
            } else {
                val j = p * 2
                // A hammer sets both piano strings moving together before their pitches drift apart.
                // Limit the initial offset in cycles, retaining the pair's independent pitches.
                if (attackSpread == 0f) phase[j + 1] = phase[j]
                else if (attackSpread != null) {
                    val offset = (phase[j + 1] * 2f - 1f) * attackSpread
                    phase[j + 1] = (phase[j] + offset + 1f) % 1f
                }
                inc[j] = (hz * ratios[p] / sr).toFloat(); amp[j] = amps[p] * 0.5f; decay[j] = d
                inc[j + 1] = ((hz * ratios[p] + beats[p]) / sr).toFloat(); amp[j + 1] = amps[p] * 0.5f; decay[j + 1] = d
            }
        }
    }

    override var done = false
        private set

    override fun render(b: Bus, n: Int) {
        if (delay >= n) { delay -= n; return }
        forEachSample(n) { i ->
            var x = 0f
            for (k in 0 until count) {
                var ph = phase[k] + inc[k]
                if (ph >= 1f) ph -= 1f
                phase[k] = ph
                x += SineTable.at(ph) * amp[k]
                amp[k] *= decay[k]
            }
            if (age < attackLen) x *= age.toFloat() / attackLen
            if (strikeAmp > 1e-5f) {
                noiseLp += (noise.bipolar() - noiseLp) * 0.25f
                x += noiseLp * strikeAmp
                strikeAmp *= strikeDecay
            }
            age++
            val y = x * level
            b.l[i] += y * gl; b.r[i] += y * gr
            b.sl[i] += y * send * gl; b.sr[i] += y * send * gr
        }
        if (amp.all { it < 1e-5f } && strikeAmp < 1e-5f) done = true
    }
}

/**
 * A deep gong struck once with a soft mallet. Twelve partials, each a slowly beating pair: the
 * tonic and its octave sound at once and ring longest; the inharmonic ones above them swell in
 * over the first second (the gong's bloom) and fade sooner, the highest first.
 */
class GongVoice(private val sr: Int, hz: Double, private val level: Float, delaySamples: Int = 0, rng: Rng = Rng(1)) : Voice(delaySamples) {
    private val count = RATIOS.size * 2
    private val phase = FloatArray(count) { rng.f() }
    private val inc = FloatArray(count)
    private val amp = FloatArray(count)
    // Each partial's envelope is the difference of two decays: the slow one is its ring, the fast one its swell.
    private val ring = FloatArray(count) { 1f }
    private val swell = FloatArray(count) { 1f }
    private val ringK = FloatArray(count)
    private val swellK = FloatArray(count)
    private val pan = FloatArray(count)
    private val noise = Rng(rng.nextLong())
    private var thump = 0.5f
    private var thumpLp = 0f
    private val thumpK = exp(ln(0.001) / (0.06 * sr)).toFloat()
    private var left = (RING.max() * 1.2 * sr).toLong()

    init {
        for (p in RATIOS.indices) for (h in 0..1) {
            val j = p * 2 + h
            inc[j] = ((hz * RATIOS[p] + h * rng.range(0.3, 1.2) * (1 + p * 0.25)) / sr).toFloat()
            amp[j] = AMPS[p] * 0.5f
            ringK[j] = exp(ln(0.001) / (RING[p] * sr)).toFloat()
            swellK[j] = exp(-1.0 / (SWELL[p] * sr)).toFloat()
            pan[j] = if (p < 2) 0.5f else (0.5f + (if (h == 0) -0.22f else 0.22f) * minOf(1f, p / 6f))
        }
    }

    override val done get() = left <= 0

    override fun render(b: Bus, n: Int) {
        if (delay >= n) { delay -= n; return }
        forEachSample(n) { i ->
            var l = 0f
            var r = 0f
            for (k in 0 until count) {
                var ph = phase[k] + inc[k]
                if (ph >= 1f) ph -= 1f
                phase[k] = ph
                ring[k] *= ringK[k]; swell[k] *= swellK[k]
                val y = SineTable.at(ph) * amp[k] * (ring[k] - swell[k])
                l += y * (1f - pan[k]); r += y * pan[k]
            }
            // The mallet: a short, dull thump.
            if (thump > 1e-5f) {
                thumpLp += (noise.bipolar() - thumpLp) * 0.03f
                val y = thumpLp * thump * 4f
                l += y * 0.5f; r += y * 0.5f
                thump *= thumpK
            }
            l *= level; r *= level
            b.l[i] += l; b.r[i] += r
            b.sl[i] += l * 0.45f; b.sr[i] += r * 0.45f
            left--
        }
    }

    private companion object {
        val RATIOS = doubleArrayOf(1.0, 2.0, 2.71, 3.0, 3.56, 4.24, 5.0, 5.43, 6.3, 7.38, 8.6, 10.2)
        val AMPS = floatArrayOf(1f, 0.75f, 0.4f, 0.5f, 0.34f, 0.32f, 0.26f, 0.2f, 0.16f, 0.12f, 0.08f, 0.05f)
        /** Seconds for each partial to fade by 60 dB. */
        val RING = doubleArrayOf(16.0, 14.0, 11.0, 12.0, 9.5, 8.5, 7.5, 6.5, 5.5, 4.5, 3.5, 2.8)
        /** Time constant of each partial's swell, seconds. */
        val SWELL = doubleArrayOf(0.006, 0.006, 0.12, 0.05, 0.25, 0.35, 0.3, 0.5, 0.6, 0.75, 0.9, 1.0)
    }
}

/** Filtered noise with slowly wandering colour and loudness, like distant wind or breath. */
class WindVoice(private val sr: Int, seed: Long, private val level: Float, private val send: Float) : Voice() {
    private val rng = Rng(seed)
    private val filter = Svf()
    private val colour = Lfo(37.0, rng.d())
    private val swell = Lfo(29.0, rng.d())
    private val drift = Lfo(53.0, rng.d())
    private var gain = 0f
    override val done = false

    override fun render(b: Bus, n: Int) {
        val sec = n.toDouble() / sr
        filter.set(650.0 + 400.0 * colour.step(sec), 1.4, sr)
        val sw = (0.5 + 0.5 * swell.step(sec)).let { it * it }.toFloat()
        val target = level * sw
        val pan = (0.6 * drift.step(sec)).toFloat()
        val (gl, gr) = panGains(pan)
        for (i in 0 until n) {
            gain += (target - gain) * 0.0005f
            filter.process(rng.bipolar())
            val y = filter.band * gain
            b.l[i] += y * gl; b.r[i] += y * gr
            b.sl[i] += y * send * gl; b.sr[i] += y * send * gr
        }
    }
}

/** Renders voices and drops the finished ones. */
internal fun MutableList<out Voice>.renderAll(b: Bus, n: Int) {
    for (v in this) v.render(b, n)
    removeAll { it.done }
}
