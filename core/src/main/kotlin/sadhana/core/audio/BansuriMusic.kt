package sadhana.core.audio

/**
 * A bansuri, the bamboo flute, playing slow unmetered phrases in a raga-like scale over a
 * soft celestial pad. Phrases of three to seven notes wander by small steps, sometimes gliding
 * between notes (meend), and come to rest on Sa, Pa or the raga's resting tone; long silences
 * separate them, as in an alap.
 *
 * With [MusicOptions.memory] the phrases are composed by [Alap] instead: they follow the raga's
 * ascent and descent, come back varied, and open the range slowly as an alap does. With
 * [MusicOptions.dayPart] the raga is one that belongs to that time of day; without it, one of
 * the original six.
 */
class BansuriMusic(
    sr: Int, seed: Long, o: MusicOptions = MusicOptions(), harmony: MixHarmony? = null,
    accompaniment: Boolean = true, closerPhrases: Boolean = false,
) : WindMusic(sr, seed, o, harmony?.root, harmony?.raga, accompaniment, closerPhrases, level = .11f) {
    private val breath = Svf()
    private val tone = Svf()

    override fun prepare(hz: Double) {
        breath.set(hz * 2.0, 1.2, sr)
        tone.set(3200.0, 0.7, sr)
    }

    override fun sample(phase: Float, noise: Float, chiff: Float, pressure: Float): Float {
        val p2 = (phase * 2f).let { it - it.toInt() }
        val p3 = (phase * 3f).let { it - it.toInt() }
        val body = SineTable.at(phase) + 0.2f * SineTable.at(p2) + 0.07f * SineTable.at(p3)
        breath.process(noise)
        val air = breath.band * (0.11f + 0.8f * chiff)
        return tone.process(body + air)
    }
}

/** The original Bansuri player. Both instruments share its phrase clock, glides and breath envelope. */
abstract class WindMusic internal constructor(
    protected val sr: Int, seed: Long, o: MusicOptions, fixedRoot: Int?, fixedRaga: Raga?,
    accompaniment: Boolean, private val closerPhrases: Boolean, private val level: Float,
    private val vibrato: Float = 1f,
) : Music {
    protected abstract fun prepare(hz: Double)
    protected abstract fun sample(phase: Float, noise: Float, chiff: Float, pressure: Float): Float

    // Keep both seeded draws even when another part supplies the key, for exact replay.
    private val rng = Rng(seed)
    override val root: Int = rng.pick(listOf(48, 49, 50, 51, 52)).let { fixedRoot ?: it }
    private val padSeed = rng.nextLong()
    private val raga = rng.pick(o.dayPart?.let { Ragas.at(it) } ?: Ragas.original).let { fixedRaga ?: it }
    override val scaleName = raga.name
    /** The raga's name, for the tests and the demo renderer. */
    internal val ragaName get() = raga.name
    override var energy = Energy.NEUTRAL
    private val tuning = Tuning(root, o.pureTuning)
    private val pad = if (accompaniment) {
        val phases = Rng(padSeed)
        val tones = listOf(OscSpec(Wave.TRIANGLE, cents(-3.0), 0.6f), OscSpec(Wave.SINE, cents(3.0), 1f),
            OscSpec(Wave.SINE, 2.0, 0.18f))
        intArrayOf(0, if (raga.maDrone) 5 else 7, 12).mapIndexed { i, interval ->
            PadVoice(sr, tuning.hz(root + interval), tones, 0.055f / (i + 1), (i - 1) * 0.4f,
                send = 0.65f, cutoff = 1400.0, attackSec = 3.0 + i, rng = phases)
        }
    } else emptyList()

    /** Playable notes from Pa below the flute's Sa to Pa an octave and a half above. The plain walk uses the notes of the descent. */
    private val sa = root + 12
    private val alap = if (o.memory) Alap(raga, sa, seed xor 0x3C6EF372FE94F82BL, sr, followEnergy = o.dynamics) else null
    private val pitches = (sa - 5..sa + 19).filter { Math.floorMod(it - sa, 12) in raga.avaroha }.toIntArray()
    private val saIndex = pitches.indexOf(sa)
    private val upperSa = pitches.indexOf(sa + 12)
    private val restIndices = pitches.indices.filter { Math.floorMod(pitches[it] - sa, 12) in raga.rests }.toIntArray()
    private val durations = doubleArrayOf(0.6, 0.9, 1.2, 1.6, 2.2)
    private val steps = intArrayOf(-2, -1, -1, 1, 1, 2, 0, -3, 3)

    internal val metered = o.meteredFlute
    private var pulse: FlutePulse? = null
    private val echoEnabled = o.melodyEcho && fixedRaga == null && (accompaniment || closerPhrases)
    private var repeats = if (echoEnabled && !(o.tabla && accompaniment)) EchoLayer(sr, .7943f) else null

    internal fun joinTabla(entrance: Long, beat: Long) {
        if (metered) pulse = FlutePulse(entrance, beat)
        if (echoEnabled) repeats = EchoLayer(beat.toInt(), .7943f)
    }

    // The current phrase.
    private val phraseNote = IntArray(8)
    private val phraseDur = LongArray(8)
    private val phraseGlide = BooleanArray(8)
    private var phraseLen = 0
    private var phrasePos = 0
    private var position = saIndex
    private var nextEvent = sec(if (closerPhrases) rng.range(2.0, 4.0) else rng.range(10.0, 16.0))

    // Only decorate a beat that fits inside a sustained note, clear of its attack and release.
    internal fun holdsThroughBeat(at: Long, beat: Long): Boolean {
        if (phrasePos == 0) return false
        val start = nextEvent - phraseDur[phrasePos - 1]
        return at >= start + beat / 4 && at + beat <= nextEvent
    }

    // Breath and pitch.
    private val env = Env(sr)
    private var phase = 0f
    private var hz = midiToHz(sa.toDouble())
    private var targetHz = hz
    private var glide = 0.0
    private var vibPhase = 0f
    private var vibDepth = 0f
    private var vibTarget = 0f
    private var chiff = 0f
    private val noise = Rng(rng.nextLong())
    private val gl: Float
    private val gr: Float
    private val send = 0.55f

    private var t = 0L

    init { panGains(0.1f).let { gl = it.first; gr = it.second } }

    private fun sec(s: Double) = (s * sr).toLong()

    private fun composePhrase() {
        // Shorter phrases at low energy, longer at high.
        phraseLen = (3 + rng.int(5) + (if (energy < 0.25f) -2 else if (energy > 0.75f) 1 else 0)).coerceIn(2, 8)
        // How far above Sa the line may stray: it stays low when the energy is low, and at the peak climbs to the upper Sa.
        val ceiling = if (energy < 0.3f) 2 else if (energy > 0.75f) 9 else 5
        var p = position
        for (k in 0 until phraseLen) {
            if (k > 0) {
                val step = steps[rng.int(steps.size)]
                // Lean back towards Sa when the line strays far.
                val pull = if (p - saIndex > ceiling) -1 else if (saIndex - p > 3) 1 else if (atPeak && p < upperSa) 1 else 0
                p = (p + step + pull).coerceIn(0, pitches.size - 1)
            }
            phraseNote[k] = pitches[p]
            phraseDur[k] = sec(durations[rng.int(durations.size)])
            phraseGlide[k] = k > 0 && rng.chance(0.35)
        }
        // End on the nearest resting tone, held.
        val last = phraseLen - 1
        var restIdx = saIndex
        for (r in restIndices) if (kotlin.math.abs(r - p) < kotlin.math.abs(restIdx - p)) restIdx = r
        phraseNote[last] = pitches[restIdx]
        phraseDur[last] = sec(rng.range(2.5, 5.0))
        position = restIdx
        phrasePos = 0
    }

    /** The next phrase from the alap, which remembers what it has played. */
    private fun composeMelody(a: Alap) {
        a.compose(energy, t)
        phraseLen = a.len
        for (k in 0 until phraseLen) { phraseNote[k] = a.note[k]; phraseDur[k] = a.dur[k]; phraseGlide[k] = a.glide[k] }
        phrasePos = 0
    }

    // The choir supplies one phrase at a time, tuned to its current chord.
    private var suppliedHz: DoubleArray? = null

    internal fun accompany(notes: DoubleArray, lengths: DoubleArray, delay: Int) {
        require(notes.size in 1..phraseDur.size && notes.size == lengths.size)
        suppliedHz = notes
        phrasePos = 0
        phraseLen = notes.size
        nextEvent = t + delay
        for (i in notes.indices) {
            phraseDur[i] = sec(lengths[i])
            phraseGlide[i] = rng.chance(0.35)
        }
    }

    private fun phraseStart(now: Long, gap: Long) = pulse?.phraseStart(now + gap, now + sec(1.0)) ?: (now + gap)

    private fun playNote(k: Int) {
        targetHz = suppliedHz?.get(k) ?: tuning.hz(phraseNote[k])
        if (k == 0) {
            // A breathy onset with a small scoop up into the note.
            hz = targetHz * cents(-60.0)
            glide = 1.0 - Math.exp(-1.0 / (0.08 * sr))
            env.attack(0.18)
            chiff = 0.5f
            vibDepth = 0f
        } else {
            glide = 1.0 - Math.exp(-1.0 / ((if (phraseGlide[k]) 0.22 else 0.025) * sr))
            if (!phraseGlide[k]) chiff = 0.2f
            vibDepth *= 0.3f
        }
        // Vibrato only on the longer notes, as players do.
        vibTarget = if (phraseDur[k] > sec(1.1)) rng.range(0.004, 0.008).toFloat() else 0.0015f
    }

    override fun render(b: Bus, n: Int) {
        for (voice in pad) voice.render(b, n)
        repeats?.render(b, n) { renderWind(it, n) } ?: renderWind(b, n)
    }

    private fun renderWind(b: Bus, n: Int) {
        prepare(hz)
        val vibInc = 5.2f / sr
        val vibRate = 1f / (0.9f * sr)
        val chiffDecay = 1f - 1f / (0.05f * sr)
        val lv = level * eGain(0.8, 1.1)
        for (i in 0 until n) {
            val now = t + i
            if (now >= nextEvent) {
                if (phraseLen == 0 && atHome && !closerPhrases) { nextEvent = phraseStart(now, sec(4.0)); alap?.pause() }  // the flute rests
                else {
                    if (phrasePos == 0 && phraseLen == 0) { if (alap != null) composeMelody(alap) else composePhrase() }
                    if (phrasePos < phraseLen) {
                        // Choose vibrato from the written length so timing does not change the next random draw.
                        playNote(phrasePos)
                        val duration = phraseDur[phrasePos]
                        nextEvent = pulse?.noteEnd(now, duration) ?: (now + duration)
                        phraseDur[phrasePos] = nextEvent - now
                        phrasePos++
                    } else {
                        env.release(1.0)
                        phraseLen = 0; phrasePos = 0
                        // A phrase that answers or repeats the last one follows it closely.
                        val answer = alap?.shortGap == true
                        val gap = when {
                            closerPhrases && answer -> rng.range(1.3, 2.2)
                            closerPhrases -> rng.range(2.5, 5.0) * eScale(1.5, 0.8)
                            answer -> rng.range(1.8, 3.5)
                            else -> rng.range(5.0, 14.0) * eScale(2.2, 0.6)
                        }
                        nextEvent = if (suppliedHz == null) phraseStart(now, sec(gap)) else Long.MAX_VALUE
                    }
                }
            }
            hz += (targetHz - hz) * glide
            vibDepth += (vibTarget - vibDepth) * vibRate
            vibPhase += vibInc
            if (vibPhase >= 1f) vibPhase -= 1f
            val f = hz * (1f + SineTable.at(vibPhase) * vibDepth * vibrato)
            phase += (f / sr).toFloat()
            if (phase >= 1f) phase -= 1f
            val pressure = env.next()
            val y = sample(phase, noise.bipolar(), chiff, pressure) * pressure * lv
            chiff *= chiffDecay
            b.l[i] += y * gl; b.r[i] += y * gr
            b.sl[i] += y * send * gl; b.sr[i] += y * send * gr
        }
        t += n
    }
}

/** Absolute sample positions keep odd-length beats in step across long performances. */
internal class FlutePulse(private val entrance: Long, private val beat: Long) {
    fun phraseStart(at: Long, earliest: Long): Long {
        if (at < entrance) return at
        val halfCycle = 3 * beat
        val nearest = entrance + (at - entrance + halfCycle / 2) / halfCycle * halfCycle
        return if (nearest < earliest) nearest + halfCycle else nearest
    }

    fun noteEnd(start: Long, duration: Long): Long {
        val end = start + duration
        if (end < entrance) return end
        val tick = ((end - entrance) * 2 + beat / 2) / beat
        return entrance + tick * beat / 2
    }
}
