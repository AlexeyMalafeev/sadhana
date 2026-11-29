package sadhana.core.audio

/**
 * A singing-bowl soundscape: five bowls tuned to a pentatonic set, struck softly at long
 * intervals and left to ring, sometimes two in close succession. Every minute or two one bowl
 * is "sung" by rubbing its rim: a sustained, slowly beating tone that swells and fades.
 *
 * With [pad], a soft warm pad fills the space between strikes: a low root and three voices
 * on the bowls' notes, one of them moving every 14–24 s. The pad has its own randomness, so
 * the bowls play exactly as they would without it.
 */
class BowlsMusic(private val sr: Int, seed: Long, private val pad: Boolean = false, pure: Boolean = false, harmony: MixHarmony? = null) : Music {
    private val rng = Rng(seed)
    override var energy = Energy.NEUTRAL
    override val root: Int = rng.pick(listOf(48, 49, 50, 51, 52, 53)).let { harmony?.root ?: it }
    /** With pure tuning the bowls are a chain of pure fifths (root, fifth, second, sixth), so any two still blend. */
    override val scaleName = harmony?.raga?.name ?: "Bowl tones (1, 2, 5, 6)"
    private val tuning = Tuning(root, pure, sixth = if (harmony == null) 27.0 / 16 else 5.0 / 3)

    /** Root, second, fifth, sixth and octave: no semitones, so any two bowls blend. */
    private val notes = (harmony?.scale?.let { intArrayOf(it[0], it[1], harmony.second, it.last(), 12) } ?: intArrayOf(0, 2, 7, 9, 12)).map { root + it }
    private val voices = mutableListOf<Voice>()

    private var t = 0L
    private var nextStrike = sec(0.5)
    private var nextSong = sec(rng.range(40.0, 70.0))

    private fun sec(s: Double) = (s * sr).toLong()

    // The pad (only with [pad]).
    private val padRng = Rng(seed xor 0x2545F4914F6CDD1DL)
    private val padNotes = (root..root + 24).filter { Math.floorMod(it - root, 12) in intArrayOf(0, 2, 7, 9) }
    private val padVoices = arrayOfNulls<PadVoice>(3)
    private val padFading = mutableListOf<PadVoice>()
    private val padLfo = Lfo(41.0, padRng.d())
    private var nextPadMove = sec(14.0)
    private val ground = if (pad) PadVoice(sr, midiToHz(root - 12.0), listOf(OscSpec(Wave.TRIANGLE, 1.0, 0.7f), OscSpec(Wave.SINE, 1.0, 0.6f)),
        level = 0.06f, pan = 0f, send = 0.5f, cutoff = 500.0, attackSec = 12.0, rng = padRng) else null

    init { if (pad) for (i in padVoices.indices) padVoices[i] = padVoice(attack = 8.0 + i * 4.0) }

    private fun padVoice(attack: Double): PadVoice {
        val taken = padVoices.filterNotNull().map { it.tag }
        val options = padNotes.filter { m -> taken.none { kotlin.math.abs(it - m) < 3 } }
        val m = if (options.isEmpty()) root + 7 else options[padRng.int(options.size)]
        val specs = listOf(OscSpec(Wave.TRIANGLE, cents(-6.0), 0.5f), OscSpec(Wave.TRIANGLE, cents(6.0), 0.5f), OscSpec(Wave.SINE, 1.0, 0.4f))
        return PadVoice(sr, tuning.hz(m), specs, level = 0.045f, pan = padRng.range(-0.6, 0.6).toFloat(),
            send = 0.65f, cutoff = 1000.0, attackSec = attack, rng = padRng).also { it.tag = m }
    }

    private fun renderPad(b: Bus, n: Int) {
        if (t >= nextPadMove) {
            val i = padRng.int(padVoices.size)
            padVoices[i]?.let { it.release(12.0); padFading += it }
            padVoices[i] = null
            padVoices[i] = padVoice(attack = padRng.range(9.0, 13.0))
            nextPadMove = t + sec(padRng.range(14.0, 24.0))
        }
        val cut = (950.0 + 250.0 * padLfo.step(n.toDouble() / sr)) * eScale(0.75, 1.25)
        val lv = 0.045f * eGain(0.4, 1.2)
        for (v in padVoices) { v?.cutoff = cut; v?.level = lv; v?.render(b, n) }
        ground?.render(b, n)
        padFading.renderAll(b, n)
    }

    /** Bigger bowls ring longer; [k] is the bowl's index, low to high. */
    private fun strike(k: Int, strength: Float, delay: Int) {
        val hz = tuning.hz(notes[k])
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
        val hz = tuning.hz(notes[k])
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
            var k = rng.int(notes.size)
            // At home only the root, the fifth and the octave; at low energy the three larger bowls.
            if (atHome) { if (k % 2 == 1) k = 0 } else if (energy < 0.3f && k > 2) k -= 2
            strike(k, rng.range(0.6, 1.0).toFloat() * eGain(0.7, 1.1), offset)
            // Now and then a second bowl answers.
            if (rng.chance(0.3 * eScale(0.0, 2.0))) {
                val k2 = (k + 1 + rng.int(notes.size - 1)) % notes.size
                strike(k2, rng.range(0.4, 0.7).toFloat(), offset + sec(rng.range(1.5, 4.0)).toInt())
            }
            nextStrike += sec(rng.range(7.0, 18.0) * eScale(1.6, 0.6))
        }
        if (t >= nextSong) {
            val k = rng.int(3)
            sing(if (atHome) 0 else k)
            // At the peak two bowls are sung together.
            if (atPeak) sing(k + 2)
            nextSong = t + sec(rng.range(70.0, 130.0) * eScale(1.5, 0.6))
        }
        if (pad) renderPad(b, n)
        voices.renderAll(b, n)
        t = end
    }
}
