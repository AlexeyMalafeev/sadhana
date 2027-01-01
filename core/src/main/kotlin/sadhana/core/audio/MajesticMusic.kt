package sadhana.core.audio

internal val MusicOptions.majesticClarinet get() = memory && !legacyInstruments

/** A processional in 6/8. The strings can take a call from the horns. */
internal class MajesticMusic(private val sr: Int, seed: Long, options: MusicOptions) : Music {
    private val rng = Rng(seed)
    override val root = 46 + rng.int(6)
    override val scaleName = PitchSet.DORIAN.label
    private val legacy = options.legacyInstruments
    // The wind player owns its random stream. The horns and strings keep the original seed sequence.
    private val clarinet = if (options.majesticClarinet) MajesticClarinet(sr, seed, root, options.dynamics) else null
    override var energy = Energy.NEUTRAL
        set(value) { field = value; clarinet?.energy = value }
    private val phrases = if (options.variedEnsemble && !legacy) MajesticPhrases(seed) else null
    private val touch = Rng(seed xor 0x7A560BL)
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
            if (part % 2 == 0) phrases?.plan(bar, chord, energy)
            if (!atHome) {
                phrases?.let { play(it, part % 2 * 6, gain) }
                val top = chord[2]
                if (part % 2 == 0) {
                    originalHorn(chord[call], 0, 3, -.32f, .046f * gain)
                    originalHorn(top, 3, 7, .28f, .054f * gain)
                    if (atPeak) originalHorn(top + 12, 3, 5, -.46f, .021f)
                } else if (energy > .32f) {
                    val late = rng.chance(.35)
                    if (!late) originalHorn(chord[1], 1, 2, -.25f, .037f * gain)
                    val answer = if (part == 7) 12 else chord[rng.int(2)]
                    originalHorn(answer, if (late) 4 else 3, 3, -.25f, .042f * gain)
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

    private fun originalHorn(note: Int, start: Int, length: Int, pan: Float, gain: Float) {
        // Keep the chord and bow seeds in step with earlier performances.
        if (phrases == null) horn(note, start, length, pan, gain, rng)
        else repeat(horn.size) { rng.nextLong() }
    }

    private fun play(line: MajesticPhrases, offset: Int, gain: Float) {
        for (i in line.starts.indices) {
            val start = line.starts[i] - offset
            if (start !in 0..5) continue
            val length = line.length(i)
            val note = line.notes[i]
            if (line.bowed) {
                voices += BowedVoice(sr, hz(note), length.toDouble() * eighth / sr + .85,
                    true, .067f * gain, -.22f, next + start * eighth, Rng(touch.nextLong()))
            } else {
                val level = if (i == line.accent) .055f else if (length <= 2) .037f else .046f
                horn(note, start, length, if (i == line.accent) .28f else -.3f, level * gain, touch)
                if (atPeak && i == line.accent) horn(note + 12, start, minOf(length, 5), -.46f, .021f, touch)
            }
        }
    }

    private fun horn(note: Int, start: Int, length: Int, pan: Float, gain: Float, rng: Rng) {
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

/** A call spans two bars. Each shape pairs eighth-note entrances with chord tones.
 * A turn (3) approaches the top from below. The opening comes back every 16 bars. */
internal class MajesticPhrases(seed: Long) {
    private class Shape(val tones: String, vararg val beats: Int)
    private val soft = arrayOf(
        Shape("12", 0, 3), Shape("21", 1, 7), Shape("132", 0, 5, 6),
        Shape("2", 3), Shape("012", 0, 3, 8), Shape("21", 0, 5)
    )
    private val full = arrayOf(
        Shape("0121", 0, 3, 6, 9), Shape("121", 0, 3, 8), Shape("2321", 1, 4, 6, 9),
        Shape("01321", 0, 2, 5, 6, 9), Shape("12", 2, 6), Shape("212", 0, 5, 9),
        Shape("12321", 0, 3, 6, 7, 10), Shape("012", 1, 3, 6)
    )
    private val rng = Rng(seed xor 0x36A277L)
    private val opening = rng.int(3)
    private var last = -1
    private var bowAt = 0
    var starts = intArrayOf()
        private set
    val notes = IntArray(5)
    var accent = 0
        private set
    var bowed = false
        private set

    fun plan(bar: Int, chord: IntArray, energy: Float) {
        if (bar % 8 == 0) bowAt = 2 + rng.int(2) * 2
        val quiet = energy <= .32f
        bowed = quiet && bar % 8 == bowAt
        if (energy < Energy.HOME) {
            starts = EMPTY
            return
        }
        val shapes = if (quiet) soft else full
        var index = if (bar % 16 == 0) opening else rng.int(shapes.size)
        if (index == last && bar % 16 != 0) index = (index + 1 + rng.int(shapes.size - 1)) % shapes.size
        val shape = shapes[index]
        last = index
        starts = shape.beats
        accent = shape.tones.indexOf('2')
        for (i in starts.indices) {
            val tone = shape.tones[i].digitToInt()
            notes[i] = when {
                tone == 3 -> chord[2] - if (chord[2] == 10) 1 else 2
                else -> chord[tone]
            }
        }
        if (bar % 8 == 6) {
            val final = starts.lastIndex
            // Approach the tonic from above or below if the call is already there.
            if (final > 0 && notes[final - 1] == 12) {
                notes[final - 1] = if (final > 1 && notes[final - 2] == 10) 14 else 10
            }
            notes[final] = 12
        }
    }

    fun length(i: Int): Int = if (i < starts.lastIndex) starts[i + 1] - starts[i]
        else (12 - starts[i]).coerceIn(2, 7)

    private companion object { val EMPTY = intArrayOf() }
}
