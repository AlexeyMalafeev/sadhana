package sadhana.core.audio

/**
 * Overlapping loops, after Brian Eno's *Music for Airports*: a few very short pieces of music,
 * each on a loop of its own length, started at different moments and left to run. Because the
 * lengths share no common measure (17 to 43 seconds, none a simple multiple of another), the
 * pieces fall together differently every time round, and the whole does not repeat for days.
 *
 * Four loops hold one long, soft note each (Sa low, Pa, and two more notes of the chord); three
 * play a phrase of two to four piano-like notes higher up. All notes come from one five-note
 * chord, so any overlap is consonant. Nothing is decided after the start: the piece is its loops.
 */
class LoopsMusic(private val sr: Int, seed: Long, pure: Boolean = false, private val legacy: Boolean = false) : Music {
    private val rng = Rng(seed)
    override var energy = Energy.NEUTRAL
    override val root: Int = rng.pick(listOf(48, 49, 50, 51, 52, 53))
    private val tuning = Tuning(root, pure)
    private val chosen = rng.pick(listOf(PitchSet.MAJOR_NINTH, PitchSet.SIX_NINE, PitchSet.MINOR_NINTH,
        PitchSet.MINOR_ELEVENTH, PitchSet.SUSPENDED))
    override val scaleName = chosen.label
    private val chord = chosen.notes

    /**
     * One loop: every [length] samples it plays [notes] (MIDI) at [offsets] samples from its start.
     * It sounds only while the energy is at least [from]; [held] loops sing, the others strike.
     */
    private class Loop(val length: Long, val notes: IntArray, val offsets: IntArray, val held: Boolean, val from: Float, val pan: Float, var next: Long)

    private val loops: List<Loop>
    private val voices = mutableListOf<Voice>()
    private var t = 0L

    init {
        // Seven lengths spread over 17–43 s, one from each seventh of the span, dealt out at random.
        val lengths = MutableList(LOOPS) { 17.0 + 26.0 * (it + 0.1 + 0.8 * rng.d()) / LOOPS }
        for (i in lengths.indices.reversed()) { val j = rng.int(i + 1); val x = lengths[i]; lengths[i] = lengths[j]; lengths[j] = x }
        val upper = (root + 12..root + 28).filter { Math.floorMod(it - root, 12) in chord }
        // The held notes: Sa, Pa, then two of the chord's colours an octave up.
        val heldNotes = intArrayOf(root, root + 7, root + 12 + chord[1 + rng.int(2)], root + 12 + chord[4])
        val heldFrom = floatArrayOf(0f, 0f, 0.15f, 0.3f)
        val phraseFrom = floatArrayOf(0.2f, 0.4f, 0.6f)
        loops = List(LOOPS) { k ->
            val length = (lengths[k] * sr).toLong()
            // The first loop enters at once, the others somewhere in their first turn.
            val first = if (k == 0) (0.5 * sr).toLong() else (rng.range(2.0, lengths[k]) * sr).toLong()
            if (k < HELD) {
                Loop(length, intArrayOf(heldNotes[k]), intArrayOf(0), true, heldFrom[k], pan = floatArrayOf(0f, -0.3f, 0.35f, -0.15f)[k], next = first)
            } else {
                // A phrase: two to four notes by small steps through the chord, 0.7–1.8 s apart.
                val count = 2 + rng.int(3)
                var p = rng.int(upper.size)
                val notes = IntArray(count)
                val offsets = IntArray(count)
                var at = 0.0
                for (i in 0 until count) {
                    notes[i] = upper[p]
                    offsets[i] = (at * sr).toInt()
                    at += rng.range(0.7, 1.8)
                    p = (p + rng.pick(listOf(-2, -1, 1, 2))).coerceIn(0, upper.size - 1)
                }
                Loop(length, notes, offsets, false, phraseFrom[k - HELD], pan = rng.bipolar() * 0.5f, next = first)
            }
        }
    }

    /** A long soft note, somewhere between a voice and a bowed glass: slow in, held, slow out. */
    private fun sing(midi: Int, pan: Float, delay: Int, gain: Float) {
        val hz = tuning.hz(midi)
        voices += PadVoice(sr, hz,
            listOf(OscSpec(Wave.SINE, 1.0, 0.55f), OscSpec(Wave.TRIANGLE, cents(4.0), 0.4f), OscSpec(Wave.SINE, 2.0, 0.1f)),
            level = 0.12f * gain, pan = pan, send = 0.7f, cutoff = 1400.0, attackSec = 1.6,
            holdSamples = (5.0 * sr).toInt(), autoReleaseSec = 5.0, delaySamples = delay, rng = rng)
    }

    /** A soft piano-like note: harmonic partials, the upper ones fading first. */
    private fun play(midi: Int, pan: Float, delay: Int, gain: Float) {
        val long = 1.0 - (midi - root - 12) / 40.0
        if (!legacy) {
            // Consume the original five draws so the pad phases stay unchanged.
            val hammer = Rng(rng.nextLong())
            repeat(4) { rng.nextLong() }
            voices += choirPluck(sr, tuning.hz(midi), false, 0.21f * gain, pan, delay, hammer, decaySec = 6.0 * long)
            return
        }
        voices += BellVoice(sr, tuning.hz(midi),
            ratios = doubleArrayOf(1.0, 2.0, 3.0, 4.02), amps = floatArrayOf(1f, 0.3f, 0.1f, 0.04f),
            t60 = doubleArrayOf(6.0 * long, 3.2 * long, 1.8, 1.0),
            level = 0.18f * gain, pan = pan, send = 0.6f, strike = 0.008f, delaySamples = delay, rng = rng)
    }

    override fun render(b: Bus, n: Int) {
        val end = t + n
        val gain = eGain(0.8, 1.1)
        for (loop in loops) {
            while (loop.next < end) {
                // At home only Sa and Pa are left; each loop joins as the energy passes its own level.
                if (energy >= loop.from) {
                    val at = (loop.next - t).toInt().coerceAtLeast(0)
                    for (i in loop.notes.indices) {
                        if (loop.held) {
                            sing(loop.notes[i], loop.pan, at, gain)
                            // At the peak the held notes are doubled, softly, an octave above.
                            if (atPeak) sing(loop.notes[i] + 12, -loop.pan, at, gain * 0.4f)
                        } else play(loop.notes[i], loop.pan, at + loop.offsets[i], gain)
                    }
                }
                loop.next += loop.length
            }
        }
        voices.renderAll(b, n)
        t = end
    }

    private companion object {
        const val LOOPS = 7
        const val HELD = 4
    }
}
