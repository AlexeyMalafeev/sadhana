package sadhana.core.audio

/** Slow minor-mode harmonies and bowed-glass calls, with no pulse or percussive onset. */
internal class MysticalMusic(private val sr: Int, seed: Long) : Music {
    private val rng = Rng(seed)
    override var energy = Energy.NEUTRAL
    override val root = 50 + rng.int(5)
    private val voices = mutableListOf<Voice>()
    private val ground = listOf(OscSpec(Wave.SINE, 1.0, 1f), OscSpec(Wave.TRIANGLE, cents(-5.0), 0.35f))
    private val glass = listOf(OscSpec(Wave.SINE, 1.0, 1f), OscSpec(Wave.SINE, cents(6.0), 0.4f),
        OscSpec(Wave.SINE, 2.0, 0.20f), OscSpec(Wave.SINE, 3.01, 0.08f))
    private val chosen = rng.pick(MODES.take(3))
    override val scaleName = chosen.label
    private val mode = chosen.notes
    // Zero-based scale degrees. The low tonic continues through each change.
    private val harmonies = arrayOf(intArrayOf(2, 4, 7), intArrayOf(3, 5, 8),
        intArrayOf(1, 4, 6), intArrayOf(2, 6, 8), intArrayOf(3, 4, 7))
    private var harmony = rng.int(harmonies.size)
    private var next = 0L
    private var time = 0L

    override fun render(b: Bus, n: Int) {
        while (next < time + n) {
            val seconds = rng.range(13.0, 19.0)
            schedule((next - time).toInt(), seconds)
            next += samples(seconds)
            harmony = (harmony + 1 + rng.int(harmonies.size - 1)) % harmonies.size
        }
        voices.renderAll(b, n)
        time += n
    }

    private fun schedule(at: Int, seconds: Double) {
        val chord = harmonies[if (atHome) 0 else harmony]
        val length = samples(seconds + 1.0)
        val gain = eGain(0.7, 1.15)
        swell(0, 0f, 0.09f * gain, at, length, ground)
        swell(pitch(chord[1]), -0.3f, 0.047f * gain, at, length, ground)
        if (!atHome) {
            swell(pitch(chord[0]), 0.32f, 0.042f * gain, at + samples(1.2), length, ground)
            if (atPeak) swell(pitch(chord[2]), -0.42f, 0.025f, at + samples(2.0), length, glass)
            val call = glassPhrase(rng, chord, sparse = energy < 0.35f)
            var onset = rng.range(1.5, 4.0)
            var pan = rng.range(-0.5, 0.5).toFloat()
            for (degree in call) {
                swell(pitch(degree), pan, 0.033f * gain, at + samples(onset), samples(rng.range(1.6, 3.0)), glass)
                onset += rng.range(1.6, 3.1)
                pan = -pan
            }
        }
    }

    private fun pitch(degree: Int) = mode[degree % mode.size] + 12 * (degree / mode.size)

    private fun swell(note: Int, pan: Float, level: Float, delay: Int, hold: Int, sound: List<OscSpec>) {
        voices += PadVoice(sr, midiToHz((root + note).toDouble()), sound, level = level, pan = pan, send = 0.68f,
            cutoff = 1750.0, attackSec = 2.1, holdSamples = hold, autoReleaseSec = 4.0, delaySamples = delay, rng = rng)
    }

    private fun samples(seconds: Double) = (seconds * sr).toInt()
}

/** Walk through the mode above the drone, then land on a nearby tone of the current chord. */
internal fun glassPhrase(rng: Rng, chord: IntArray, sparse: Boolean): IntArray {
    val count = if (sparse) 1 else 2 + rng.int(4)
    var degree = chord[rng.int(chord.size)] + 7
    var direction = if (rng.chance(0.5)) 1 else -1
    val phrase = IntArray(count)
    phrase[0] = degree
    for (i in 1 until count) {
        val stride = if (rng.chance(0.55)) 1 else 2 + rng.int(2)
        if (rng.chance(0.35)) direction = -direction
        if (degree + direction * stride !in 6..17) direction = -direction
        degree += direction * stride
        if (i == count - 1) {
            degree = (6..17).filter { it != phrase[i - 1] && chord.any { tone -> tone % 7 == it % 7 } }
                .minBy { kotlin.math.abs(it - degree) }
        }
        phrase[i] = degree
    }
    return phrase
}
