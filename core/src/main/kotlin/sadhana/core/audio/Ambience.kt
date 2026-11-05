package sadhana.core.audio

import kotlin.math.exp
import kotlin.math.ln

/** A nature sound that can play under any music preset. */
enum class Ambience(val label: String) {
    NONE("Off"), RAIN("Rain"), STREAM("Stream"), FOREST("Forest"), WIND("Wind");
}

internal fun createAmbience(a: Ambience, sr: Int, seed: Long): Voice? = when (a) {
    Ambience.NONE -> null
    Ambience.RAIN -> RainVoice(sr, seed)
    Ambience.STREAM -> StreamVoice(sr, seed)
    Ambience.FOREST -> ForestVoice(sr, seed)
    Ambience.WIND -> WindAmbience(sr, seed)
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
 * A small stream over stones. Running water is mostly bubbles: tiny resonating air pockets,
 * each a short sine that rises in pitch as it collapses, by the hundred per second. Their rate
 * surges and eases every fraction of a second as the water tumbles, a few larger bubbles
 * gurgle lower down, and a faint splashy sparkle (high noise in quick random flecks) sits on
 * top. There is no steady noise bed, which is what would make it sound like wind.
 */
private class StreamVoice(private val sr: Int, seed: Long) : Voice() {
    private val rng = Rng(seed)
    private val bubbles = Blips(48, sr)
    private val sparkle = Svf()
    private val sparkleLow = Svf()
    private var fleck = 0f
    private var fleckTarget = 0f
    private var nextFleck = 0
    private var nextBubble = 1
    private var nextGurgle = sr / 2
    private var surge = 1.0
    private var nextSurge = 0
    private val flow = Lfo(rng.range(30.0, 50.0), rng.d())
    override val done = false

    init {
        sparkle.set(7000.0, 0.6, sr)
        sparkleLow.set(2500.0, 0.6, sr)
    }

    /** One bubble: rises by 15–45% over its life, smaller ones higher, shorter and quieter. */
    private fun bubble(lowHz: Double, highHz: Double, minSec: Double, maxSec: Double, level: Float) {
        val x = rng.d()
        val hz = lowHz * Math.pow(highHz / lowHz, x * x)
        val life = maxSec - (maxSec - minSec) * x
        val rise = Math.pow(1.0 + rng.range(0.15, 0.45), 1.0 / life)
        bubbles.start(hz, level * (1.2f - x.toFloat()), life, rise, rng.bipolar() * 0.85f)
    }

    override fun render(b: Bus, n: Int) {
        val f = 0.85 + 0.15 * flow.step(n.toDouble() / sr)
        nextSurge -= n
        if (nextSurge <= 0) {
            surge = rng.range(0.35, 1.7)
            nextSurge = (rng.range(0.08, 0.4) * sr).toInt()
        }
        val rate = 170.0 * f * surge
        for (i in 0 until n) {
            if (--nextBubble <= 0) {
                bubble(500.0, 3200.0, 0.004, 0.02, 0.07f)
                nextBubble = gap(rng, sr, rate)
            }
            if (--nextGurgle <= 0) {
                bubble(180.0, 480.0, 0.035, 0.08, 0.11f)
                nextGurgle = gap(rng, sr, 1.8 * surge)
            }
            if (--nextFleck <= 0) {
                fleckTarget = rng.f().let { it * it * it }
                nextFleck = (rng.range(0.004, 0.015) * sr).toInt()
            }
            fleck += (fleckTarget - fleck) * 0.02f
            val x = rng.bipolar()
            val sp = (sparkle.process(x) - sparkleLow.process(x)) * fleck * 0.03f
            b.l[i] += sp; b.r[i] += sp * 0.8f
            b.sl[i] += sp * 0.2f; b.sr[i] += sp * 0.2f
            bubbles.add(b, i, 0.3f)
        }
    }
}

/**
 * Calm wind across open ground: a soft, wide rush of noise whose loudness and brightness rise
 * and fall with irregular gusts (a new gust strength every 4–10 s, approached over a few
 * seconds), and a faint hollow tone that rises in pitch as a gust strengthens, as wind does
 * around a corner. Nothing changes faster than a second or two.
 */
private class WindAmbience(private val sr: Int, seed: Long) : Voice() {
    private val rng = Rng(seed)
    private val bodyL = Svf(); private val bodyR = Svf()
    private val howl = Svf()
    private var gust = 0.4
    private var gustTarget = 0.4
    private var nextGust = 0
    private val sway = Lfo(rng.range(50.0, 80.0), rng.d())
    private val slow = Lfo(rng.range(90.0, 140.0), rng.d())
    private var gain = 0f
    private var howlGain = 0f
    override val done = false

    override fun render(b: Bus, n: Int) {
        val sec = n.toDouble() / sr
        nextGust -= n
        if (nextGust <= 0) {
            // Mostly moderate, now and then a stronger gust or a lull.
            gustTarget = rng.d().let { 0.15 + 0.85 * it * it }
            nextGust = (rng.range(4.0, 10.0) * sr).toInt()
        }
        gust += (gustTarget - gust) * (sec / 3.0)
        val g = (gust * (0.85 + 0.15 * slow.step(sec))).coerceIn(0.05, 1.0)
        bodyL.set(260.0 + 900.0 * g, 0.6, sr); bodyR.set(240.0 + 850.0 * g, 0.6, sr)
        howl.set(300.0 + 450.0 * g, 5.0, sr)
        val target = (0.07 + 0.16 * g).toFloat()
        val howlTarget = (0.04 * g * g).toFloat()
        val p = (0.35 * sway.step(sec)).toFloat()
        val (pl, pr) = panGains(p)
        for (i in 0 until n) {
            gain += (target - gain) * 0.0002f
            howlGain += (howlTarget - howlGain) * 0.0002f
            val l = bodyL.process(rng.bipolar()) * gain
            val r = bodyR.process(rng.bipolar()) * gain
            howl.process(rng.bipolar())
            val h = howl.band * howlGain
            b.l[i] += l + h * pl; b.r[i] += r + h * pr
            b.sl[i] += (l + h) * 0.35f; b.sr[i] += (r + h) * 0.35f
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
