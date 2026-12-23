package sadhana.core.audio

/** The original crystal layers with independent timing and gaps over the same pads. */
internal class CelestialMusic(private val sr: Int, seed: Long, private val legacy: Boolean) : Music {
    private val rng = Rng(seed)
    override val root = 49 + rng.int(6)
    override val scaleName = "Lydian"
    override var energy = Energy.NEUTRAL
    private val voices = mutableListOf<Voice>()
    private val air = listOf(OscSpec(Wave.SINE, 1.0, 1f), OscSpec(Wave.SINE, 1.004, .62f),
        OscSpec(Wave.SINE, 2.0, .23f), OscSpec(Wave.SINE, 3.0, .14f))
    private val mode = intArrayOf(0, 2, 4, 6, 7, 9, 11)
    private val path = rng.pick(listOf(intArrayOf(0, 1, 5, 4), intArrayOf(0, 4, 2, 1), intArrayOf(0, 5, 1, 4)))
    private val pulse = (sr * rng.range(.85, 1.28)).toInt()
    private val timing = Rng(seed xor 0x241BE7L)
    private var next = 0
    private var bar = 0
    private var figure = intArrayOf()

    override fun render(b: Bus, n: Int) {
        while (next < n) {
            val degree = if (atHome) 0 else path[bar % path.size]
            val gain = eGain(.62, 1.14)
            for (i in 0..2) {
                val note = degree + i * 2
                voices += PadVoice(sr, hz(note, if (i == 0 || note >= 7) -12 else 0), air,
                    gain * if (i == 0) .065f else .042f, (i - 1) * .38f, .68f, 1850.0, 2.4,
                    holdSamples = pulse * 7, autoReleaseSec = 3.6, delaySamples = next, rng = rng)
            }
            if (bar % 4 == 0) figure = intArrayOf(7 + rng.int(3), 5 + rng.int(2), 4, rng.int(3) + 1, 0)
            if (!atHome) {
                val pan = if (bar % 2 == 0) -.56f else .56f
                // Vary the spacing of each layer separately. Keep the sound and
                // pitch draws independent of which notes are faded out.
                var lead = if (legacy) 0 else delay(.35, 2.1)
                var reflection = if (legacy) 0 else delay(.4, 2.7)
                val foregroundReply = !legacy && !timing.chance(.70)
                val leadLevel = if (foregroundReply) .46f else 1f
                val replyLevel = if (foregroundReply) 2.1f else 1f
                for (i in figure.indices) {
                    if (energy < .35f && i % 2 != 0) continue
                    val at = next + if (legacy) pulse * (1 + i) else lead
                    val echoAt = if (legacy) at + pulse * 3 / 2 else next + reflection
                    val volume = if (legacy || energy < .35f || timing.chance(.76)) leadLevel else 0f
                    crystal(degree + figure[i], at, pan, .054f * gain * volume)
                    if (energy > .38f) {
                        val reply = if (legacy || timing.chance(.62)) replyLevel else 0f
                        crystal(degree + figure[4 - i], echoAt, -pan, .022f * gain * reply)
                    }
                    if (atPeak) crystal(degree + figure[i] + 7, at + pulse / 3, -pan, .012f * volume)
                    if (!legacy) {
                        lead += delay(.42, 1.78)
                        reflection += delay(.48, 1.72)
                    }
                }
            }
            next += pulse * 8
            bar++
        }
        next -= n
        voices.renderAll(b, n)
    }

    private fun delay(min: Double, max: Double) = (pulse * timing.range(min, max)).toInt()

    private fun hz(degree: Int, shift: Int) = midiToHz((root + mode[degree % 7] + 12 * (degree / 7) + shift).toDouble())

    private fun crystal(degree: Int, at: Int, pan: Float, gain: Float) {
        if (gain == 0f) {
            // Keep the following pad identical without rendering an inaudible bell.
            repeat(6) { rng.nextLong() } // gain, four phases and the noise seed
            return
        }
        voices += BellVoice(sr, hz(degree, 12), doubleArrayOf(1.0, 2.003, 3.98, 5.46),
            floatArrayOf(1f, .34f, .14f, .055f), doubleArrayOf(6.8, 3.5, 1.7, .7),
            level = gain * rng.range(.72, 1.0).toFloat(), pan = pan, send = .84f,
            delaySamples = at, rng = rng, attackSec = .035)
    }
}
