package sadhana.core.audio

/** Slow Dorian harmonies and bowed-glass calls, with no pulse or percussive onset. */
internal class MysticalMusic(private val sr: Int, seed: Long) : Music {
    private val rng = Rng(seed)
    override var energy = Energy.NEUTRAL
    override val root = 50 + rng.int(5)
    private val voices = mutableListOf<Voice>()
    private val ground = listOf(OscSpec(Wave.SINE, 1.0, 1f), OscSpec(Wave.TRIANGLE, cents(-5.0), 0.35f))
    private val glass = listOf(OscSpec(Wave.SINE, 1.0, 1f), OscSpec(Wave.SINE, cents(6.0), 0.4f),
        OscSpec(Wave.SINE, 2.0, 0.20f), OscSpec(Wave.SINE, 3.01, 0.08f))
    private val harmonies = arrayOf(intArrayOf(3, 7, 12), intArrayOf(5, 9, 14), intArrayOf(2, 7, 10))
    private val calls = arrayOf(intArrayOf(19, 21, 15), intArrayOf(21, 24, 19), intArrayOf(17, 19, 14))
    private var harmony = 0
    private var next = 0L
    private var time = 0L

    override fun render(b: Bus, n: Int) {
        while (next < time + n) {
            val seconds = rng.range(13.0, 19.0)
            schedule((next - time).toInt(), seconds)
            next += samples(seconds)
            harmony = if (harmony == 0) 1 + rng.int(2) else 0
        }
        voices.renderAll(b, n)
        time += n
    }

    private fun schedule(at: Int, seconds: Double) {
        val chord = harmonies[if (atHome) 0 else harmony]
        val length = samples(seconds + 1.0)
        val gain = eGain(0.7, 1.15)
        swell(0, 0f, 0.09f * gain, at, length, ground)
        swell(chord[1], -0.3f, 0.047f * gain, at, length, ground)
        if (!atHome) {
            swell(chord[0], 0.32f, 0.042f * gain, at + samples(1.2), length, ground)
            if (atPeak) swell(chord[2], -0.42f, 0.025f, at + samples(2.0), length, glass)
            val call = rng.pick(calls.asList())
            val spacing = rng.range(2.0, 2.8)
            val pan = rng.range(0.2, 0.5).toFloat()
            for (i in 0 until if (energy < 0.35f) 1 else call.size) {
                swell(call[i], if (i == 1) -pan else pan, 0.033f * gain,
                    at + samples(3.0 + spacing * i), samples(2.4), glass)
            }
        }
    }

    private fun swell(note: Int, pan: Float, level: Float, delay: Int, hold: Int, sound: List<OscSpec>) {
        voices += PadVoice(sr, midiToHz((root + note).toDouble()), sound, level = level, pan = pan, send = 0.68f,
            cutoff = 1750.0, attackSec = 2.1, holdSamples = hold, autoReleaseSec = 4.0, delaySamples = delay, rng = rng)
    }

    private fun samples(seconds: Double) = (seconds * sr).toInt()
}
