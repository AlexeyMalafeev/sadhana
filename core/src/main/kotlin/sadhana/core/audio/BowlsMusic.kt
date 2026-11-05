package sadhana.core.audio

/**
 * A singing-bowl soundscape: five bowls tuned to a pentatonic set, struck softly at long
 * intervals and left to ring, sometimes two in close succession. Every minute or two one bowl
 * is "sung" by rubbing its rim: a sustained, slowly beating tone that swells and fades.
 */
class BowlsMusic(private val sr: Int, seed: Long) : Music {
    private val rng = Rng(seed)
    override val root: Int = rng.pick(listOf(48, 49, 50, 51, 52, 53))

    /** Root, second, fifth, sixth and octave: no semitones, so any two bowls blend. */
    private val notes = intArrayOf(0, 2, 7, 9, 12).map { root + it }
    private val voices = mutableListOf<Voice>()

    private var t = 0L
    private var nextStrike = sec(0.5)
    private var nextSong = sec(rng.range(40.0, 70.0))

    private fun sec(s: Double) = (s * sr).toLong()

    /** Bigger bowls ring longer; [k] is the bowl's index, low to high. */
    private fun strike(k: Int, strength: Float, delay: Int) {
        val hz = midiToHz(notes[k].toDouble())
        val ring = 1.6 - k * 0.12
        voices += BellVoice(sr, hz,
            ratios = doubleArrayOf(1.0, 2.74, 5.18, 8.16),
            amps = floatArrayOf(1f, 0.5f, 0.28f, 0.1f),
            t60 = doubleArrayOf(14.0 * ring, 8.0 * ring, 4.5 * ring, 2.2 * ring),
            beats = doubleArrayOf(0.6 + rng.range(0.0, 0.5), 1.3 + rng.range(0.0, 0.6), 2.2, 3.1),
            level = 0.34f * strength, pan = (k - 2) * 0.3f + rng.range(-0.1, 0.1).toFloat(), send = 0.45f,
            strike = 0.06f * strength, delaySamples = delay, rng = rng)
    }

    /** A rubbed bowl: the fundamental and the second partial, each a beating pair, swelling slowly. */
    private fun sing(k: Int) {
        val hz = midiToHz(notes[k].toDouble())
        val hold = sec(rng.range(12.0, 22.0)).toInt()
        val pan = (k - 2) * 0.3f
        for ((ratio, gain) in listOf(1.0 to 1f, 2.74 to 0.45f)) {
            voices += PadVoice(sr, hz * ratio, listOf(OscSpec(Wave.SINE, 1.0, 0.5f), OscSpec(Wave.SINE, 1.0 + 0.8 / (hz * ratio), 0.5f)),
                level = 0.08f * gain, pan = pan, send = 0.55f, cutoff = 8000.0, attackSec = 9.0,
                holdSamples = hold, autoReleaseSec = 12.0, rng = rng)
        }
    }

    override fun render(b: Bus, n: Int) {
        val end = t + n
        while (nextStrike < end) {
            val offset = (nextStrike - t).toInt().coerceAtLeast(0)
            val k = rng.int(notes.size)
            strike(k, rng.range(0.6, 1.0).toFloat(), offset)
            // Now and then a second bowl answers.
            if (rng.chance(0.3)) {
                val k2 = (k + 1 + rng.int(notes.size - 1)) % notes.size
                strike(k2, rng.range(0.4, 0.7).toFloat(), offset + sec(rng.range(1.5, 4.0)).toInt())
            }
            nextStrike += sec(rng.range(7.0, 18.0))
        }
        if (t >= nextSong) {
            sing(rng.int(3))
            nextSong = t + sec(rng.range(70.0, 130.0))
        }
        voices.renderAll(b, n)
        t = end
    }
}
