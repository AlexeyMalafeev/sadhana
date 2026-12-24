package sadhana.core.audio

internal val MusicOptions.majesticClarinet get() = memory && !legacyInstruments

/** A processional in 6/8. Two horn phrases answer each other across four bars. */
internal class MajesticMusic(private val sr: Int, seed: Long, options: MusicOptions) : Music {
    private val rng = Rng(seed)
    override val root = 46 + rng.int(6)
    override val scaleName = PitchSet.DORIAN.label
    private val legacy = options.legacyInstruments
    // The wind player owns its random stream. The horns and strings keep the original seed sequence.
    private val clarinet = if (options.majesticClarinet) MajesticClarinet(sr, seed, root, options.dynamics) else null
    override var energy = Energy.NEUTRAL
        set(value) { field = value; clarinet?.energy = value }
    private val voices = mutableListOf<Voice>()
    private val eighth = (sr * rng.range(.34, .46)).toInt()
    private val horn = listOf(OscSpec(Wave.SINE, 1.0, 1f), OscSpec(Wave.SINE, 2.0, .69f),
        OscSpec(Wave.SINE, 3.0, .51f), OscSpec(Wave.SINE, 4.0, .23f), OscSpec(Wave.SINE, 5.0, .12f))
    private val changes = arrayOf(intArrayOf(0, 7, 12), intArrayOf(-2, 5, 10), intArrayOf(-5, 9, 14),
        intArrayOf(0, 3, 7), intArrayOf(3, 10, 14), intArrayOf(5, 9, 12))
    private val paths = listOf("0123", "0453", "3520", "3410")
    private val refrain = rng.pick(paths)
    private var path = refrain
    private var next = 0
    private var bar = 0
    private var resting = false
    private var call = 0

    override fun restPercussion(rest: Boolean) { resting = rest }

    override fun render(b: Bus, n: Int) {
        while (next < n) {
            val part = bar % 8
            if (part == 0) {
                call = rng.int(2)
                path = if (bar % 16 == 0) refrain else rng.pick(paths)
            }
            val chord = changes[if (atHome) 0 else path[part / 2].digitToInt()]
            val gain = eGain(.65, 1.16)
            if (part % 2 == 0) {
                for (i in chord.indices) {
                    voices += BowedVoice(sr, hz(chord[i] - if (i == 0) 12 else 0),
                        12.0 * eighth / sr + 2.3, false, gain * if (i == 0) .082f else .049f,
                        (i - 1) * .38f, next + i * eighth / 2, Rng(rng.nextLong()))
                }
            }
            if (!atHome) {
                val top = chord[2]
                if (part % 2 == 0) {
                    sound(chord[call], 0, 3, -.32f, .046f * gain)
                    sound(top, 3, 7, .28f, .054f * gain)
                    if (atPeak) sound(top + 12, 3, 5, -.46f, .021f)
                } else if (energy > .32f) {
                    val late = rng.chance(.35)
                    if (!late) sound(chord[1], 1, 2, -.25f, .037f * gain)
                    val answer = if (part == 7) 12 else chord[rng.int(2)]
                    sound(answer, if (late) 4 else 3, 3, -.25f, .042f * gain)
                }
                if (!resting && energy > .24f) {
                    drum(0, .115f * gain, false)
                    if (part % 2 != 0 || atPeak) drum(3, .063f * gain, true)
                    if (part == 7 || rng.chance(.23)) drum(5, .038f * gain, true)
                }
            }
            next += 6 * eighth
            bar++
        }
        next -= n
        voices.renderAll(b, n)
        clarinet?.render(b, n)
    }

    private fun hz(note: Int) = midiToHz((root + note).toDouble())

    private fun sound(note: Int, start: Int, length: Int, pan: Float, gain: Float) {
        voices += PadVoice(sr, hz(note), horn, gain, pan, .54f, 410.0, .36,
            holdSamples = eighth * length, autoReleaseSec = 1.3, cutoffEnd = 1650.0,
            sweepSamples = eighth * 2, delaySamples = next + start * eighth, rng = rng)
    }

    // Circular membrane modes. An edge tap brings out the upper modes.
    private fun drum(start: Int, gain: Float, edge: Boolean) {
        // Preserve the random stream for the next horn and string parts. Each
        // old strike drew five partial phases and one noise seed.
        if (!legacy) {
            repeat(6) { rng.nextLong() }
            return
        }
        voices += BellVoice(sr, hz(-12), doubleArrayOf(1.0, 1.59, 2.14, 2.30, 2.65),
            if (edge) floatArrayOf(.38f, 1f, .6f, .41f, .3f) else floatArrayOf(1f, .54f, .26f, .17f, .09f),
            doubleArrayOf(1.3, .76, .48, .35, .23), level = gain, pan = .07f, send = .32f,
            strike = .06f, delaySamples = next + eighth * start, rng = rng, attackSec = .009)
    }
}

/** Bhimpalasi already uses Majestic's Dorian pitch set. Only the instrument changes from the flute. */
internal class MajesticClarinet(sr: Int, seed: Long, root: Int, dynamics: Boolean) : WindMusic(
    sr, seed, MusicOptions(memory = true, dynamics = dynamics), root, Ragas.all.single { it.name == "Bhimpalasi" },
    accompaniment = false, closerPhrases = false, level = .052f, vibrato = .35f,
) {
    private val reed = Svf()
    private val bore = Svf()

    override fun prepare(hz: Double) {
        reed.set(1450.0, 1.3, sr)
        bore.set(2100.0, .72, sr)
    }

    override fun sample(phase: Float, noise: Float, chiff: Float, pressure: Float): Float {
        // The closed bore favours odd harmonics. Upper partials fade first as breath falls away.
        val body = SineTable.at(phase) + .08f * SineTable.at(2f * phase)
        val odd = .52f * SineTable.at(3f * phase) + .23f * SineTable.at(5f * phase) + .095f * SineTable.at(7f * phase)
        reed.process(noise)
        val air = reed.band * (.025f + .22f * chiff)
        return bore.process(body + pressure * odd + air)
    }
}
