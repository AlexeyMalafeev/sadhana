package sadhana.core.audio

/**
 * After the "Night" theme of the Everlasting Summer text RPG: a slow cycle of four rich
 * chords on soft saw pads with a quiet bass, and one to three pentatonic bells per bar falling
 * at random, all in a large reverb. The progression changes after each cycle.
 */
class NightMusic(private val sr: Int, seed: Long, tonality: PitchSet = PitchSet.AEOLIAN) : Music {
    override val scaleName = tonality.label
    private val dorian = tonality == PitchSet.DORIAN
    private val rng = Rng(seed)
    override var energy = Energy.NEUTRAL
    /** Chooses what energy adds or leaves out, so the main sequence of random numbers is undisturbed. */
    private val dyn = Rng(seed xor 0x3C6EF372FE94F82BL)
    /** Tonic, in the octave below A4 (A3 = 57). */
    override val root: Int = 57 + rng.pick(listOf(-5, -3, -2, 0, 2))

    private class Chord(val offset: Int, val intervals: IntArray)

    private val m9 = intArrayOf(0, 3, 7, 10, 14)
    private val m7 = intArrayOf(0, 3, 7, 10)
    private val maj7 = intArrayOf(0, 4, 7, 11)
    private val add9 = intArrayOf(0, 4, 7, 14)
    private val sus4 = intArrayOf(0, 5, 7, 12)
    private val sus2 = intArrayOf(0, 2, 7, 12)

    // In Dorian the raised sixth colours the major IV and its seventh and ninth chords.
    private val sixth = if (dorian) Chord(5, add9) else Chord(8, maj7)
    private val sixthAdd9 = if (dorian) Chord(5, add9) else Chord(8, add9)
    private val fourth7 = Chord(5, if (dorian) intArrayOf(0, 4, 7, 10) else m7)
    private val fourth9 = Chord(5, if (dorian) intArrayOf(0, 4, 7, 10, 14) else m9)

    /** i–VI–III–VII is the original; the others are its relatives. */
    private val originalProgressions = listOf(
        listOf(Chord(0, m9), sixth, Chord(3, maj7), Chord(10, sus4)),
        listOf(Chord(0, m9), fourth7, sixth, Chord(7, sus4)),
        listOf(Chord(0, m9), Chord(3, maj7), sixth, Chord(10, add9)),
        listOf(Chord(0, m9), Chord(10, sus2), sixth, fourth9),
        listOf(Chord(0, m7), sixthAdd9, fourth9, Chord(7, sus4)),
    )
    private val progressions = when (tonality) {
        PitchSet.CELTIC_MINOR -> listOf(Chord(0, m9), Chord(10, add9), Chord(3, maj7), Chord(5, intArrayOf(0, 2, 7, 10)))
        PitchSet.INTEGRAL -> listOf(Chord(0, m9), Chord(8, maj7), Chord(3, maj7), Chord(10, intArrayOf(0, 2, 4, 9)))
        PitchSet.PHRYGIAN -> listOf(Chord(0, m7), Chord(1, maj7), Chord(5, m7), Chord(8, maj7))
        PitchSet.LYDIAN -> listOf(Chord(0, intArrayOf(0, 4, 7, 18)), Chord(2, add9), Chord(9, m7), Chord(7, maj7))
        else -> null
    }?.let { listOf(it, listOf(it[0], it[3], it[1], it[2])) } ?: originalProgressions
    private var progression = rng.pick(progressions)

    private val bpm = 52.0
    private val beat = (60.0 / bpm * sr).toLong()
    private var bar = 0
    private var nextBar = (0.2 * sr).toLong()
    private var t = 0L
    private val voices = mutableListOf<Voice>()
    private val penta = when (tonality) {
        PitchSet.PHRYGIAN -> intArrayOf(0, 1, 3, 7, 10, 12, 13)
        PitchSet.LYDIAN -> intArrayOf(0, 2, 4, 6, 9, 12, 16)
        PitchSet.INTEGRAL -> intArrayOf(0, 2, 3, 7, 8, 12, 15)
        else -> intArrayOf(0, 3, 5, 7, 10, 12, 15)
    }.map { root + 12 + it }

    override fun render(b: Bus, n: Int) {
        while (nextBar < t + n) {
            scheduleBar((nextBar - t).toInt().coerceAtLeast(0))
            nextBar += beat * 4
            bar++
        }
        voices.renderAll(b, n)
        t += n
    }

    private fun scheduleBar(offset: Int) {
        val i = bar % 8
        val cycle = bar / 8
        if (i == 0 && cycle > 0) progression = rng.pick(progressions.filter { it !== progression })
        if (i % 2 == 0) {
            // At home the cycle stops on the tonic chord.
            val chord = if (atHome) progression[0] else progression[i / 2]
            val base = root + chord.offset - (if (chord.offset > 7) 12 else 0)
            val saws = listOf(OscSpec(Wave.SAW, cents(-9.0), 1f), OscSpec(Wave.SAW, 1.0, 1f), OscSpec(Wave.SAW, cents(8.0), 1f))
            val dur = (beat * 8).toInt()
            for ((k, iv) in chord.intervals.take(if (energy < 0.25f) 2 else if (atPeak) 5 else 4).withIndex()) {
                voices += PadVoice(sr, midiToHz(base + 12.0 + iv), saws, level = 0.022f * eGain(0.6, 1.2), pan = (k - 1.5f) * 0.25f, send = 0.65f,
                    cutoff = 700.0, cutoffEnd = 1500.0 * eScale(0.6, 1.4), sweepSamples = (dur * 0.6).toInt(), attackSec = 1.4,
                    holdSamples = dur, autoReleaseSec = 2.2, delaySamples = offset, rng = rng)
            }
            val bass = listOf(OscSpec(Wave.TRIANGLE, 1.0, 1f), OscSpec(Wave.SINE, 1.0, 0.6f))
            voices += PadVoice(sr, midiToHz(base - 12.0), bass, level = 0.11f * eGain(0.6, 1.05), pan = 0f, send = 0.3f, cutoff = 520.0,
                attackSec = 0.05, holdSamples = (beat * 7.5).toInt(), autoReleaseSec = 0.6, delaySamples = offset, rng = rng)
        }
        repeat(1 + rng.int(3)) {
            val at = offset + (rng.int(8) * beat / 2).toInt()
            val v = bell(sr, midiToHz(rng.pick(penta).toDouble()), 0.06f, rng.range(-0.6, 0.6).toFloat(), 0.7f, rng, delay = at)
            // Below neutral some bells are left out, at home all of them.
            if (energy >= Energy.NEUTRAL || (!atHome && dyn.chance(energy * 2.0))) voices += v
        }
        // Above neutral there are more, at the peak some of them an octave higher.
        if (energy > Energy.NEUTRAL) repeat(((energy - Energy.NEUTRAL) * 4f + dyn.f()).toInt()) {
            val at = offset + (dyn.int(8) * beat / 2).toInt()
            val m = dyn.pick(penta) + if (atPeak && dyn.chance(0.5)) 12 else 0
            voices += bell(sr, midiToHz(m.toDouble()), 0.05f, dyn.range(-0.6, 0.6).toFloat(), 0.7f, dyn, delay = at)
        }
    }
}
