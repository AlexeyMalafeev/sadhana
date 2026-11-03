package sadhana.core.audio

/**
 * After the "Night" theme of the Everlasting Summer text RPG: a slow cycle of four rich minor-key
 * chords on soft saw pads with a quiet bass, and one to three pentatonic bells per bar falling
 * at random, all in a large reverb. The progression changes every couple of cycles.
 */
class NightMusic(private val sr: Int, seed: Long) : Music {
    private val rng = Rng(seed)
    /** Tonic of the minor key, in the octave below A4 (A3 = 57). */
    override val root: Int = 57 + rng.pick(listOf(-5, -3, -2, 0, 2))

    private class Chord(val offset: Int, val intervals: IntArray)

    private val m9 = intArrayOf(0, 3, 7, 10, 14)
    private val m7 = intArrayOf(0, 3, 7, 10)
    private val maj7 = intArrayOf(0, 4, 7, 11)
    private val add9 = intArrayOf(0, 4, 7, 14)
    private val sus4 = intArrayOf(0, 5, 7, 12)
    private val sus2 = intArrayOf(0, 2, 7, 12)

    /** i–VI–III–VII is the original; the others are its relatives. */
    private val progressions = listOf(
        listOf(Chord(0, m9), Chord(8, maj7), Chord(3, maj7), Chord(10, sus4)),
        listOf(Chord(0, m9), Chord(5, m7), Chord(8, maj7), Chord(7, sus4)),
        listOf(Chord(0, m9), Chord(3, maj7), Chord(8, maj7), Chord(10, add9)),
        listOf(Chord(0, m9), Chord(10, sus2), Chord(8, maj7), Chord(5, m9)),
        listOf(Chord(0, m7), Chord(8, add9), Chord(5, m9), Chord(7, sus4)),
    )
    private var progression = progressions[0]

    private val bpm = 52.0
    private val beat = (60.0 / bpm * sr).toLong()
    private var bar = 0
    private var nextBar = (0.2 * sr).toLong()
    private var t = 0L
    private val voices = mutableListOf<Voice>()
    private val penta = intArrayOf(0, 3, 5, 7, 10, 12, 15).map { root + 12 + it }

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
        if (i == 0 && cycle > 0 && cycle % 2 == 0) progression = rng.pick(progressions)
        if (i % 2 == 0) {
            val chord = progression[i / 2]
            val base = root + chord.offset - (if (chord.offset > 7) 12 else 0)
            val saws = listOf(OscSpec(Wave.SAW, cents(-9.0), 1f), OscSpec(Wave.SAW, 1.0, 1f), OscSpec(Wave.SAW, cents(8.0), 1f))
            val dur = (beat * 8).toInt()
            for ((k, iv) in chord.intervals.take(4).withIndex()) {
                voices += PadVoice(sr, midiToHz(base + 12.0 + iv), saws, level = 0.022f, pan = (k - 1.5f) * 0.25f, send = 0.65f,
                    cutoff = 700.0, cutoffEnd = 1500.0, sweepSamples = (dur * 0.6).toInt(), attackSec = 1.4,
                    holdSamples = dur, autoReleaseSec = 2.2, delaySamples = offset, rng = rng)
            }
            val bass = listOf(OscSpec(Wave.TRIANGLE, 1.0, 1f), OscSpec(Wave.SINE, 1.0, 0.6f))
            voices += PadVoice(sr, midiToHz(base - 12.0), bass, level = 0.11f, pan = 0f, send = 0.3f, cutoff = 520.0,
                attackSec = 0.05, holdSamples = (beat * 7.5).toInt(), autoReleaseSec = 0.6, delaySamples = offset, rng = rng)
        }
        repeat(1 + rng.int(3)) {
            val at = offset + (rng.int(8) * beat / 2).toInt()
            voices += bell(sr, midiToHz(rng.pick(penta).toDouble()), 0.06f, rng.range(-0.6, 0.6).toFloat(), 0.7f, rng, delay = at)
        }
    }
}
