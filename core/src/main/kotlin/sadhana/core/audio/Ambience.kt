package sadhana.core.audio

import kotlin.math.exp
import kotlin.math.ln

/** A nature sound that can play under any music preset. */
enum class Ambience(val label: String) {
    NONE("Off"), RAIN("Rain"), STREAM("Stream"), FOREST("Forest");
}

internal fun createAmbience(a: Ambience, sr: Int, seed: Long): Voice? = when (a) {
    Ambience.NONE -> null
    Ambience.RAIN -> RainVoice(sr, seed)
    Ambience.STREAM -> StreamVoice(sr, seed)
    Ambience.FOREST -> ForestVoice(sr, seed)
}

/** A preset with an ambience under it; the chimes follow the preset's key. */
internal class Layered(private val music: Music, private val ambience: Voice) : Music {
    override val root get() = music.root
    override fun render(b: Bus, n: Int) { music.render(b, n); ambience.render(b, n) }
}

/** Exponential gaps between random events: [perSec] on average. */
private fun gap(rng: Rng, sr: Int, perSec: Double): Int = (-ln(1.0 - rng.d() * 0.999) / maxOf(perSec, 0.1) * sr).toInt() + 1

/**
 * A fixed pool of short decaying sines, each with its own pitch glide, for drops and bubbles.
 * Starting one never allocates; when the pool is full the quietest is replaced.
 */
private class Blips(size: Int, private val sr: Int) {
    private val phase = FloatArray(size)
    private val inc = FloatArray(size)
    private val glide = FloatArray(size)
    private val amp = FloatArray(size)
    private val decay = FloatArray(size)
    private val gl = FloatArray(size)
    private val gr = FloatArray(size)

    /** [glidePerSec] multiplies the pitch each second (above 1 rises, as a bubble does). */
    fun start(hz: Double, level: Float, decaySec: Double, glidePerSec: Double, pan: Float) {
        var k = 0
        for (j in amp.indices) if (amp[j] < amp[k]) k = j
        phase[k] = 0f
        inc[k] = (hz / sr).toFloat()
        glide[k] = exp(ln(glidePerSec) / sr).toFloat()
        amp[k] = level
        decay[k] = exp(ln(0.001) / (decaySec * sr)).toFloat()
        panGains(pan).let { gl[k] = it.first; gr[k] = it.second }
    }

    /** Adds sample [i] of every active blip into [b] with reverb send [send]. */
    fun add(b: Bus, i: Int, send: Float) {
        var l = 0f
        var r = 0f
        for (k in amp.indices) {
            val a = amp[k]
            if (a < 1e-5f) continue
            var ph = phase[k] + inc[k]
            if (ph >= 1f) ph -= 1f
            phase[k] = ph
            inc[k] = (inc[k] * glide[k]).coerceAtMost(0.45f)
            val y = SineTable.at(ph) * a
            amp[k] = a * decay[k]
            l += y * gl[k]; r += y * gr[k]
        }
        b.l[i] += l; b.r[i] += r
        b.sl[i] += l * send; b.sr[i] += r * send
    }
}

/**
 * Steady rain: a broad hiss (noise between about 400 Hz and 4.5 kHz) that swells and eases
 * over a minute or so, a soft low body, and individual drops ticking on leaves and the odd
 * plip into a puddle.
 */
private class RainVoice(private val sr: Int, seed: Long) : Voice() {
    private val rng = Rng(seed)
    private val hiL = Svf(); private val loL = Svf()
    private val hiR = Svf(); private val loR = Svf()
    private val body = Svf()
    private val intensity = Lfo(rng.range(45.0, 75.0), rng.d())
    private val drops = Blips(24, sr)
    private var nextDrop = 1
    private var nextPlip = sr
    private var level = 0.75f
    override val done = false

    init {
        hiL.set(4500.0, 0.6, sr); hiR.set(4200.0, 0.6, sr)
        loL.set(420.0, 0.6, sr); loR.set(380.0, 0.6, sr)
        body.set(260.0, 0.7, sr)
    }

    override fun render(b: Bus, n: Int) {
        val k = (0.75 + 0.25 * intensity.step(n.toDouble() / sr)).toFloat()
        for (i in 0 until n) {
            level += (k - level) * 0.0002f
            val nl = rng.bipolar(); val nr = rng.bipolar()
            val l = (hiL.process(nl) - loL.process(nl)) * 0.07f * level
            val r = (hiR.process(nr) - loR.process(nr)) * 0.07f * level
            val low = body.process(rng.bipolar()) * 0.04f * level
            b.l[i] += l + low; b.r[i] += r + low
            b.sl[i] += (l + low) * 0.3f; b.sr[i] += (r + low) * 0.3f
            if (--nextDrop <= 0) {
                drops.start(rng.range(1800.0, 5500.0), (0.017 + 0.028 * rng.d()).toFloat() * level, rng.range(0.004, 0.012),
                    rng.range(0.3, 0.8), rng.bipolar() * 0.9f)
                nextDrop = gap(rng, sr, 35.0 * level)
            }
            if (--nextPlip <= 0) {
                drops.start(rng.range(900.0, 1600.0), 0.035f * level, rng.range(0.02, 0.04), rng.range(3.0, 8.0), rng.bipolar() * 0.7f)
                nextPlip = gap(rng, sr, 1.2)
            }
            drops.add(b, i, 0.35f)
        }
    }
}

/**
 * A small stream over stones: a burbling wash (noise through band-passes whose centres jump
 * every few tens of milliseconds and glide between) and bubbles, short rising sines arriving
 * in little clusters.
 */
private class StreamVoice(private val sr: Int, seed: Long) : Voice() {
    private val rng = Rng(seed)
    private val washL = Svf(); private val washR = Svf()
    private val hiss = Svf()
    private var centreL = 800.0; private var targetL = 800.0
    private var centreR = 900.0; private var targetR = 900.0
    private var nextJump = 0
    private val bubbles = Blips(16, sr)
    private var nextBubble = 1
    private var cluster = 0
    private val flow = Lfo(rng.range(30.0, 50.0), rng.d())
    override val done = false

    override fun render(b: Bus, n: Int) {
        nextJump -= n
        if (nextJump <= 0) {
            targetL = rng.range(450.0, 1600.0); targetR = rng.range(450.0, 1600.0)
            nextJump = (rng.range(0.02, 0.07) * sr).toInt()
        }
        centreL += (targetL - centreL) * 0.35; centreR += (targetR - centreR) * 0.35
        washL.set(centreL, 2.5, sr); washR.set(centreR, 2.5, sr)
        hiss.set(3000.0, 0.5, sr)
        val f = (0.8 + 0.2 * flow.step(n.toDouble() / sr)).toFloat()
        for (i in 0 until n) {
            washL.process(rng.bipolar()); washR.process(rng.bipolar())
            val h = hiss.process(rng.bipolar()) * 0.012f
            val l = washL.band * 0.07f * f + h
            val r = washR.band * 0.07f * f + h
            b.l[i] += l; b.r[i] += r
            b.sl[i] += l * 0.25f; b.sr[i] += r * 0.25f
            if (--nextBubble <= 0) {
                bubbles.start(rng.range(350.0, 1400.0), (0.015 + 0.025 * rng.d()).toFloat() * f, rng.range(0.012, 0.045),
                    rng.range(4.0, 20.0), rng.bipolar() * 0.8f)
                // Bubbles come in runs: a few quick ones, then a pause.
                if (cluster > 0) { cluster--; nextBubble = gap(rng, sr, 40.0) }
                else { cluster = rng.int(5); nextBubble = gap(rng, sr, 4.0) }
            }
            bubbles.add(b, i, 0.3f)
        }
    }
}

/**
 * A forest: leaves rustling in a soft breeze (high band of noise in slow gusts), a little low
 * wind, and now and then a bird. Three birds are made up per practice, each with its own call
 * of two to six chirps (a rising, falling or trilled sweep), so the same voices come back.
 */
private class ForestVoice(private val sr: Int, seed: Long) : Voice() {
    private val rng = Rng(seed)
    private val leavesHi = Svf(); private val leavesLo = Svf()
    private val gust = Lfo(rng.range(17.0, 25.0), rng.d())
    private val gust2 = Lfo(rng.range(7.0, 11.0), rng.d())
    private val wind = WindVoice(sr, rng.nextLong(), level = 0.02f, send = 0.5f)
    private var leafGain = 0f
    override val done = false

    private class Bird(val f1: Double, val f2: Double, val chirpSec: Double, val gapSec: Double, val count: Int,
                       val trillHz: Double, val trillDepth: Double, val level: Float)

    private val birds = List(3) {
        val f = rng.range(2200.0, 4800.0)
        val shape = rng.int(3)
        Bird(f1 = f, f2 = when (shape) { 0 -> f * rng.range(1.2, 1.5); 1 -> f / rng.range(1.2, 1.6); else -> f },
            chirpSec = rng.range(0.06, 0.22), gapSec = rng.range(0.06, 0.18), count = 2 + rng.int(5),
            trillHz = if (shape == 2) rng.range(25.0, 45.0) else 0.0, trillDepth = if (shape == 2) rng.range(0.05, 0.1) else 0.0,
            level = rng.range(0.03, 0.05).toFloat())
    }

    // The call in progress.
    private var bird = birds[0]
    private var chirpsLeft = 0
    private var inChirp = 0
    private var chirpLen = 1
    private var untilNext = sr * 4
    private var phase = 0f
    private var trillPhase = 0f
    private var gl = 0.7f
    private var gr = 0.7f
    private var callGain = 1f

    override fun render(b: Bus, n: Int) {
        val s = n.toDouble() / sr
        val g = (0.5 + 0.5 * gust.step(s)).let { it * it } * (0.75 + 0.25 * gust2.step(s))
        leavesHi.set(5500.0, 0.6, sr); leavesLo.set(1400.0, 0.6, sr)
        val target = (0.017 + 0.055 * g).toFloat()
        for (i in 0 until n) {
            leafGain += (target - leafGain) * 0.0005f
            val x = rng.bipolar()
            val y = (leavesHi.process(x) - leavesLo.process(x)) * leafGain
            b.l[i] += y; b.r[i] += y * 0.9f
            b.sl[i] += y * 0.4f; b.sr[i] += y * 0.4f

            if (inChirp > 0) {
                val p = 1.0 - inChirp.toDouble() / chirpLen
                trillPhase += (bird.trillHz / sr).toFloat()
                if (trillPhase >= 1f) trillPhase -= 1f
                val hz = (bird.f1 + (bird.f2 - bird.f1) * p) * (1.0 + bird.trillDepth * SineTable.at(trillPhase))
                phase += (hz / sr).toFloat()
                if (phase >= 1f) phase -= 1f
                val env = SineTable.at((p * 0.5).toFloat()).let { it * it }
                val v = SineTable.at(phase) * env * bird.level * callGain
                b.l[i] += v * gl; b.r[i] += v * gr
                b.sl[i] += v * 0.8f * gl; b.sr[i] += v * 0.8f * gr
                inChirp--
            } else if (--untilNext <= 0) {
                if (chirpsLeft == 0) {
                    // A new call: one of the three birds, somewhere in the trees.
                    bird = birds[rng.int(birds.size)]
                    chirpsLeft = bird.count
                    callGain = rng.range(0.5, 1.0).toFloat()
                    panGains(rng.bipolar() * 0.8f).let { gl = it.first; gr = it.second }
                }
                chirpLen = (bird.chirpSec * rng.range(0.85, 1.15) * sr).toInt().coerceAtLeast(1)
                inChirp = chirpLen
                chirpsLeft--
                untilNext = if (chirpsLeft > 0) (bird.gapSec * sr).toInt() else (rng.range(5.0, 16.0) * sr).toInt()
            }
        }
        wind.render(b, n)
    }
}
