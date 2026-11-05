package sadhana.core.audio

/**
 * A kalimba playing slow two-bar patterns in a pentatonic scale over a faint drone. A pattern
 * repeats three to six times, changing a note now and then, before a new one takes over,
 * sometimes after a bar of rest. Tines are laid out as on the instrument, low in the middle
 * and alternating outwards, which sets each note's place in the stereo field.
 */
class KalimbaMusic(private val sr: Int, seed: Long) : Music {
    private val rng = Rng(seed)
    override val root: Int = rng.pick(listOf(55, 56, 57, 58, 60))
    private val scale = rng.pick(listOf(intArrayOf(0, 2, 4, 7, 9), intArrayOf(0, 3, 5, 7, 10), intArrayOf(0, 2, 5, 7, 9)))
    private val keys = (root..root + 24).filter { Math.floorMod(it - root, 12) in scale }.toIntArray()

    private val stepLen = (60.0 / rng.range(62.0, 70.0) / 2 * sr).toLong()
    private val pattern = IntArray(16) { -1 }
    private var repeatsLeft = 0
    private var step = 0
    private var resting = false
    private var nextStep = (1.0 * sr).toLong()
    private var t = 0L

    private val tines = mutableListOf<Voice>()
    private val drone = listOf(
        PadVoice(sr, midiToHz(root - 12.0), listOf(OscSpec(Wave.TRIANGLE, 1.0, 0.7f), OscSpec(Wave.SINE, 1.0, 0.5f)),
            level = 0.065f, pan = 0f, send = 0.5f, cutoff = 700.0, attackSec = 12.0, rng = rng),
        PadVoice(sr, midiToHz(root - 5.0), listOf(OscSpec(Wave.TRIANGLE, 1.0, 0.6f)),
            level = 0.035f, pan = 0.15f, send = 0.6f, cutoff = 700.0, attackSec = 18.0, rng = rng),
    )

    private fun newPattern() {
        pattern.fill(-1)
        // An anchor low note on the downbeat, then a loose rising-and-falling line.
        val anchor = rng.int(3)
        pattern[0] = anchor
        pattern[8] = if (rng.chance(0.5)) anchor else (anchor + 2 + rng.int(2)).coerceAtMost(keys.size - 1)
        var k = anchor + 2
        for (s in listOf(2, 3, 5, 6, 10, 11, 13, 14)) {
            if (!rng.chance(0.55)) continue
            k = (k + rng.pick(listOf(-2, -1, 1, 1, 2, 3))).coerceIn(anchor + 1, keys.size - 1)
            pattern[s] = k
        }
        repeatsLeft = 3 + rng.int(4)
    }

    private fun mutate() {
        val s = 1 + rng.int(15)
        pattern[s] = if (pattern[s] >= 0 && rng.chance(0.4)) -1 else (2 + rng.int(keys.size - 2))
    }

    private fun pluck(keyIndex: Int, vel: Float, delay: Int) {
        val midi = keys[keyIndex]
        val hz = midiToHz(midi.toDouble())
        val bright = (1.0 - (midi - root) / 48.0)
        val side = if (keyIndex % 2 == 0) -1f else 1f
        tines += BellVoice(sr, hz,
            ratios = doubleArrayOf(1.0, 2.0, 5.93),
            amps = floatArrayOf(1f, 0.05f, 0.18f),
            t60 = doubleArrayOf(3.2 * bright, 1.2, 0.3),
            level = 0.2f * vel, pan = side * (0.1f + 0.5f * keyIndex / keys.size), send = 0.4f,
            strike = 0.02f * vel, delaySamples = delay, rng = rng)
    }

    override fun render(b: Bus, n: Int) {
        val end = t + n
        while (nextStep < end) {
            val offset = (nextStep - t).toInt().coerceAtLeast(0)
            if (step == 0) {
                if (repeatsLeft == 0) {
                    newPattern()
                    resting = rng.chance(0.3)
                } else {
                    resting = false
                    repeatsLeft--
                    if (rng.chance(0.4)) mutate()
                }
            }
            val key = pattern[step]
            if (!resting && key >= 0) {
                val jitter = (rng.range(-0.012, 0.012) * sr).toInt()
                pluck(key, (if (step % 4 == 0) 0.9 else 0.65 + rng.range(0.0, 0.25)).toFloat(), (offset + jitter).coerceAtLeast(0))
            }
            step = (step + 1) % 16
            nextStep += stepLen
        }
        for (d in drone) d.render(b, n)
        tines.renderAll(b, n)
        t = end
    }
}
