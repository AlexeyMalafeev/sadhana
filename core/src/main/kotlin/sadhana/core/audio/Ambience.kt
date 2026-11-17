package sadhana.core.audio

import kotlin.math.exp
import kotlin.math.ln

/** A nature sound that can play under any music preset. */
enum class Ambience(val label: String) {
    NONE("Off"), RAIN("Rain"), STREAM("Stream"), FOREST("Forest"), WIND("Wind"),
    OCEAN("Ocean"), CRICKETS("Crickets"), FIRE("Fire"), SHUFFLE("Shuffle");

    fun resolve(previous: Ambience? = null): Ambience = if (this == SHUFFLE)
        entries.filter { it != NONE && it != SHUFFLE && it != previous }.random()
    else this
}

internal fun createAmbience(a: Ambience, sr: Int, seed: Long): Voice? = when (a) {
    Ambience.SHUFFLE -> error("Resolve shuffled nature sounds before playback")
    Ambience.NONE -> null
    Ambience.RAIN -> RainVoice(sr, seed)
    Ambience.STREAM -> StreamVoice(sr, seed)
    Ambience.FOREST -> ForestVoice(sr, seed)
    Ambience.WIND -> WindAmbience(sr, seed)
    Ambience.OCEAN -> OceanVoice(sr, seed)
    Ambience.CRICKETS -> CricketsVoice(sr, seed)
    Ambience.FIRE -> FireVoice(sr, seed)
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
 * A creek. Two layers, after how running water actually sounds:
 * - the rush: wide noise in the low and middle range (about 200 Hz to 2 kHz, more low than
 *   high) whose loudness flickers many times a second, which is what water has and wind
 *   lacks, on a slow swell of the flow;
 * - the babble: six fixed spots in the stream (water over a stone, a little eddy), each with
 *   its own pitch between 250 and 1300 Hz and its own place in the stereo field, letting out
 *   short rounded "bloops" in irregular runs and pauses. Each spot's pitch drifts slowly, and
 *   its bubbles stay within a few semitones of it and rise only a little, so they gurgle
 *   rather than fizz.
 * The first version (dense, short, high bubbles everywhere) sounded like water boiling in a
 * pan; the one before it (a jumping band-pass wash alone) sounded like wind.
 */
private class StreamVoice(private val sr: Int, seed: Long) : Voice() {
    private val rng = Rng(seed)
    private val rushHiL = Svf(); private val rushLoL = Svf()
    private val rushHiR = Svf(); private val rushLoR = Svf()
    private var flicker = 1f
    private var flickerTarget = 1f
    private var nextFlicker = 0
    private val flow = Lfo(rng.range(35.0, 60.0), rng.d())
    private val bubbles = Blips(32, sr)

    private val spots = 6
    private val spotHz = DoubleArray(spots) { 250.0 * Math.pow(1300.0 / 250.0, (it + rng.d()) / spots) }
    private val spotHome = spotHz.copyOf()
    private val spotPan = FloatArray(spots) { -0.8f + 1.6f * rng.f() }
    private val spotLevel = FloatArray(spots) { rng.range(0.6, 1.0).toFloat() }
    private val spotNext = IntArray(spots) { (rng.range(0.0, 1.0) * sr).toInt() }
    private val spotRun = IntArray(spots)
    override val done = false

    init {
        rushHiL.set(2000.0, 0.6, sr); rushHiR.set(1800.0, 0.6, sr)
        rushLoL.set(200.0, 0.6, sr); rushLoR.set(220.0, 0.6, sr)
    }

    override fun render(b: Bus, n: Int) {
        val f = (0.85 + 0.15 * flow.step(n.toDouble() / sr)).toFloat()
        // Each spot's pitch wanders slowly around its home.
        for (k in 0 until spots) {
            spotHz[k] = (spotHz[k] * (1.0 + rng.range(-0.004, 0.004))).coerceIn(spotHome[k] * 0.85, spotHome[k] * 1.18)
        }
        for (i in 0 until n) {
            if (--nextFlicker <= 0) {
                flickerTarget = 0.55f + 0.45f * rng.f()
                nextFlicker = (rng.range(0.02, 0.06) * sr).toInt()
            }
            flicker += (flickerTarget - flicker) * 0.004f
            val nl = rng.bipolar(); val nr = rng.bipolar()
            val g = 0.12f * f * flicker
            val l = (rushHiL.process(nl) - rushLoL.process(nl)) * g
            val r = (rushHiR.process(nr) - rushLoR.process(nr)) * g
            b.l[i] += l; b.r[i] += r
            b.sl[i] += l * 0.25f; b.sr[i] += r * 0.25f

            for (k in 0 until spots) {
                if (--spotNext[k] > 0) continue
                val hz = spotHz[k] * Math.pow(2.0, rng.range(-0.2, 0.2))
                val life = rng.range(0.03, 0.07)
                bubbles.start(hz, (0.035 + 0.035 * rng.d()).toFloat() * spotLevel[k] * f, life,
                    Math.pow(1.0 + rng.range(0.04, 0.12), 1.0 / life), spotPan[k])
                // A run of a few bubbles in quick succession, then a pause.
                if (spotRun[k] > 0) { spotRun[k]--; spotNext[k] = (rng.range(0.04, 0.12) * sr).toInt() }
                else { spotRun[k] = rng.int(6); spotNext[k] = (rng.range(0.2, 1.0) * sr).toInt() }
            }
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

/**
 * Waves on a beach. Two trains of breakers, each wave 9–16 s long with a pause after it, so they
 * overlap irregularly: a wave gathers as a low roar that grows and brightens, breaks, and runs up
 * the sand as a hiss of foam that fades more slowly than the roar. Under them, the steady low
 * rumble of surf further out.
 */
private class OceanVoice(private val sr: Int, seed: Long) : Voice() {
    private val rng = Rng(seed)
    private val breakers = Array(2) { Breaker(it) }
    private val far = Svf()
    private val farSwell = Lfo(rng.range(40.0, 70.0), rng.d())
    private var farGain = 0f
    override val done = false

    private inner class Breaker(k: Int) {
        val roarL = Svf(); val roarR = Svf()
        val foamHiL = Svf(); val foamLoL = Svf(); val foamHiR = Svf(); val foamLoR = Svf()
        var len = rng.range(9.0, 16.0)
        /** Seconds into the wave; negative while waiting for it. The second train starts half a wave later. */
        var at = if (k == 0) 0.0 else -len * rng.range(0.4, 0.6)
        var strength = rng.range(0.6, 1.0)
        var breakAt = rng.range(0.36, 0.46)
        var gl = 0.7f; var gr = 0.7f
        var roar = 0f; var foam = 0f
        var roarTarget = 0f; var foamTarget = 0f

        init {
            foamHiL.set(6500.0, 0.6, sr); foamHiR.set(6000.0, 0.6, sr)
            foamLoL.set(1700.0, 0.6, sr); foamLoR.set(1900.0, 0.6, sr)
            place()
        }

        fun place() { panGains(rng.bipolar() * 0.45f).let { gl = it.first; gr = it.second } }

        fun step(sec: Double) {
            at += sec
            if (at >= len) {
                len = rng.range(9.0, 16.0)
                at = -rng.range(0.0, 3.5)
                strength = rng.d().let { 0.45 + 0.55 * it }
                breakAt = rng.range(0.36, 0.46)
                place()
            }
            val p = at / len
            // The roar gathers, peaks as the wave breaks and falls away; the foam follows and lingers.
            val r = when {
                p < 0.0 -> 0.0
                p < breakAt -> (p / breakAt).let { it * it * (0.4 + 0.6 * it) }
                else -> exp(-(p - breakAt) / 0.16)
            }
            val f = if (p < breakAt - 0.04) 0.0 else minOf(1.0, (p - breakAt + 0.04) / 0.08) * exp(-maxOf(0.0, p - breakAt - 0.04) / 0.105)
            roarTarget = (0.25 * strength * r).toFloat()
            foamTarget = (0.095 * strength * f).toFloat()
            val cut = 260.0 + 1900.0 * r * strength
            roarL.set(cut, 0.6, sr); roarR.set(cut * 0.93, 0.6, sr)
        }
    }

    override fun render(b: Bus, n: Int) {
        val sec = n.toDouble() / sr
        for (w in breakers) w.step(sec)
        far.set(330.0, 0.6, sr)
        val farTarget = (0.15 + 0.02 * farSwell.step(sec)).toFloat()
        for (i in 0 until n) {
            farGain += (farTarget - farGain) * 0.0002f
            val low = far.process(rng.bipolar()) * farGain
            var l = low
            var r = low
            for (k in breakers.indices) {
                val w = breakers[k]
                w.roar += (w.roarTarget - w.roar) * 0.0004f
                w.foam += (w.foamTarget - w.foam) * 0.0004f
                val nl = rng.bipolar(); val nr = rng.bipolar()
                l += (w.roarL.process(nl) * w.roar + (w.foamHiL.process(nl) - w.foamLoL.process(nl)) * w.foam) * w.gl
                r += (w.roarR.process(nr) * w.roar + (w.foamHiR.process(nr) - w.foamLoR.process(nr)) * w.foam) * w.gr
            }
            b.l[i] += l; b.r[i] += r
            b.sl[i] += l * 0.3f; b.sr[i] += r * 0.3f
        }
    }
}

/**
 * Crickets on a warm night. Four field crickets, each with its own pitch (4.2–5.4 kHz), place
 * and distance, chirp two or three times a second, a chirp being two to four quick pulses; each
 * sings for a while and then falls silent for a few seconds, so the chorus keeps changing.
 * Behind them a tree cricket's steady, lower trill swells and fades, and a little night air.
 */
private class CricketsVoice(private val sr: Int, seed: Long) : Voice() {
    private val rng = Rng(seed)
    private val singers = 4
    private val inc = FloatArray(singers) { (rng.range(4200.0, 5400.0) / sr).toFloat() }
    private val phase = FloatArray(singers)
    private val level = FloatArray(singers) { (0.016 * Math.pow(0.62, it.toDouble()) * rng.range(0.85, 1.15)).toFloat() }
    private val send = FloatArray(singers) { 0.35f + 0.18f * it }
    private val gl = FloatArray(singers)
    private val gr = FloatArray(singers)
    /** Samples per pulse, pulses per chirp and samples per chirp. */
    private val pulseLen = IntArray(singers) { (sr / rng.range(26.0, 36.0)).toInt() }
    private val pulses = IntArray(singers) { 2 + rng.int(3) }
    private val chirpHome = IntArray(singers) { (rng.range(0.38, 0.62) * sr).toInt() }
    private val chirpLen = IntArray(singers) { chirpHome[it] }
    private val at = IntArray(singers)
    /** Chirps left in this spell of singing, and samples of silence left after it. */
    private val chirpsLeft = IntArray(singers) { 10 + rng.int(40) }
    private val silent = IntArray(singers) { (rng.range(0.0, 6.0) * it * sr).toInt() }

    private val trillInc = (rng.range(2900.0, 3400.0) / sr).toFloat()
    private val trillPulse = (rng.range(40.0, 55.0) / sr).toFloat()
    private var trillPhase = 0f
    private var trillPulsePhase = 0f
    private val trillSwell = Lfo(rng.range(22.0, 40.0), rng.d())
    private var trillGain = 0f
    private val air = WindVoice(sr, rng.nextLong(), level = 0.012f, send = 0.5f)
    override val done = false

    init {
        for (k in 0 until singers) panGains(-0.75f + 1.5f * ((k * 2 + 1) % singers + rng.f()) / singers).let { gl[k] = it.first; gr[k] = it.second }
    }

    override fun render(b: Bus, n: Int) {
        val trillTarget = (0.003 + 0.003 * (0.5 + 0.5 * trillSwell.step(n.toDouble() / sr))).toFloat()
        for (i in 0 until n) {
            var l = 0f; var r = 0f; var sl = 0f; var sr2 = 0f
            for (k in 0 until singers) {
                if (silent[k] > 0) { silent[k]--; continue }
                val a = at[k]
                val pulse = a / pulseLen[k]
                if (pulse < pulses[k]) {
                    // Each pulse sounds for the first two thirds of its slot; the first of a chirp is softer.
                    val x = (a - pulse * pulseLen[k]).toFloat() / pulseLen[k] * 1.5f
                    if (x < 1f) {
                        var ph = phase[k] + inc[k]
                        if (ph >= 1f) ph -= 1f
                        phase[k] = ph
                        val env = SineTable.at(x * 0.5f).let { it * it }
                        val y = SineTable.at(ph) * env * level[k] * (if (pulse == 0) 0.6f else 1f)
                        l += y * gl[k]; r += y * gr[k]
                        sl += y * send[k] * gl[k]; sr2 += y * send[k] * gr[k]
                    }
                }
                if (++at[k] >= chirpLen[k]) {
                    at[k] = 0
                    chirpLen[k] = (chirpHome[k] * rng.range(0.96, 1.04)).toInt()
                    if (--chirpsLeft[k] <= 0) {
                        chirpsLeft[k] = 10 + rng.int(50)
                        silent[k] = (rng.range(2.0, 12.0) * sr).toInt()
                    }
                }
            }
            trillGain += (trillTarget - trillGain) * 0.0002f
            trillPhase += trillInc; if (trillPhase >= 1f) trillPhase -= 1f
            trillPulsePhase += trillPulse; if (trillPulsePhase >= 1f) trillPulsePhase -= 1f
            val t = SineTable.at(trillPhase) * SineTable.at(trillPulsePhase * 0.5f).let { it * it } * trillGain
            b.l[i] += l + t * 0.8f; b.r[i] += r + t * 0.6f
            b.sl[i] += sl + t * 0.8f; b.sr[i] += sr2 + t * 0.8f
        }
        air.render(b, n)
    }
}

/**
 * A wood fire. A low, soft roar that flutters as flames do (its loudness moves several times a
 * second), a faint hiss, and crackles: short bursts of noise a few milliseconds long, many small
 * and now and then a loud snap with a dull pop under it. How busy the fire is wanders over a few
 * seconds, so crackles come in flurries and lulls.
 */
private class FireVoice(private val sr: Int, seed: Long) : Voice() {
    private val rng = Rng(seed)
    private val roarL = Svf(); private val roarR = Svf()
    private val hissHi = Svf(); private val hissLo = Svf()
    private val snapLo = Svf()
    private var flutter = 0.8f
    private var flutterTarget = 0.8f
    private var nextFlutter = 0
    private val breath = Lfo(rng.range(25.0, 45.0), rng.d())
    private var busy = 0.5
    private var busyTarget = 0.5
    private var nextBusy = 0
    private var nextCrackle = sr / 2

    private val slots = 6
    private val amp = FloatArray(slots)
    private val decay = FloatArray(slots)
    private val gl = FloatArray(slots)
    private val gr = FloatArray(slots)
    private val pops = Blips(4, sr)
    override val done = false

    init {
        roarL.set(420.0, 0.6, sr); roarR.set(380.0, 0.6, sr)
        hissHi.set(5000.0, 0.6, sr); hissLo.set(1500.0, 0.6, sr)
        snapLo.set(900.0, 0.6, sr)
    }

    override fun render(b: Bus, n: Int) {
        val sec = n.toDouble() / sr
        nextBusy -= n
        if (nextBusy <= 0) {
            busyTarget = rng.range(0.15, 1.0)
            nextBusy = (rng.range(2.0, 6.0) * sr).toInt()
        }
        busy += (busyTarget - busy) * (sec / 1.5)
        val base = (0.85 + 0.15 * breath.step(sec)).toFloat()
        for (i in 0 until n) {
            if (--nextFlutter <= 0) {
                flutterTarget = 0.5f + 0.5f * rng.f()
                nextFlutter = (rng.range(0.05, 0.18) * sr).toInt()
            }
            flutter += (flutterTarget - flutter) * 0.0015f
            val g = base * flutter
            val nl = rng.bipolar(); val nr = rng.bipolar()
            val hiss = (hissHi.process(nl) - hissLo.process(nl)) * 0.012f * g
            var l = roarL.process(nl) * 0.18f * g + hiss
            var r = roarR.process(nr) * 0.18f * g + hiss

            if (--nextCrackle <= 0) {
                // Mostly small ticks; one in a dozen or so is a loud snap, longer, with a pop under it.
                var k = 0
                for (j in 1 until slots) if (amp[j] < amp[k]) k = j
                val u = rng.d()
                val size = u * u * u * u
                val pan = rng.bipolar() * 0.7f
                amp[k] = (0.02 + 0.1 * size).toFloat()
                decay[k] = exp(ln(0.001) / ((0.0015 + 0.012 * size + 0.003 * rng.d()) * sr)).toFloat()
                panGains(pan).let { gl[k] = it.first; gr[k] = it.second }
                if (size > 0.45) pops.start(rng.range(90.0, 170.0), (0.05 * size).toFloat(), rng.range(0.04, 0.09), 0.4, pan)
                nextCrackle = gap(rng, sr, 3.0 + 24.0 * busy * busy)
            }
            var cl = 0f; var cr = 0f
            for (k in 0 until slots) {
                val a = amp[k]
                if (a < 1e-5f) continue
                val y = rng.bipolar() * a
                amp[k] = a * decay[k]
                cl += y * gl[k]; cr += y * gr[k]
            }
            // Crackles are thin and dry: take the lows out of them (the pops supply those).
            val mono = (cl + cr) * 0.5f
            val lows = snapLo.process(mono)
            l += cl - lows; r += cr - lows
            b.l[i] += l; b.r[i] += r
            b.sl[i] += l * 0.2f; b.sr[i] += r * 0.2f
            pops.add(b, i, 0.3f)
        }
    }
}
