package sadhana.core.audio

import kotlin.math.min
import kotlin.math.pow

/** Names are saved with each piece. The brighter arrangements use the hymn-like choir. */
enum class ChoirArrangement(val label: String, val uplifting: Boolean = false, val trimDb: Double = -1.0) {
    PIANO("Soft piano", trimDb = -1.5),
    CELLO_HARP("Cello and harp", trimDb = -2.5),
    ORGAN_HARP("Organ and harp", true),
    CONTEMPLATIVE("Contemplative · cello and piano", trimDb = -2.0),
    CELESTIAL("Celestial · harp and high strings", trimDb = -1.5),
    CATHEDRAL("Cathedral · organ and low bells", true),
    UPLIFTING_STRINGS("Uplifting · strings, harp and cello", true),
    STRINGS("String ensemble", trimDb = -2.0),
    BANSURI("Bansuri", trimDb = -1.5),
    CELLO("Cello", trimDb = -2.0),
    HARP("Harp"),
    ORGAN("Pipe organ", true),
    BELLS("Low bells", true, trimDb = -0.5);

    val hasSoloCello get() = this == CELLO || this == CELLO_HARP || this == CONTEMPLATIVE
}

/** Compose in scale degrees relative to the current chord. A separate stream leaves the singers
 * identical for a given seed across arrangements with the same choir. */
internal class ChoirParts(
    private val sr: Int, seed: Long, private val arrangement: ChoirArrangement,
    private val tuning: Tuning, private val root: Int, private val mode: IntArray, variedCello: Boolean,
) {
    private val rng = Rng(seed xor 0x24753D48B913L)
    // Bow noise consumes one draw per sample. Keep it and the partial counts out of the score.
    private val timbre = Rng(seed xor 0x5138AEF7L)
    private val voices = mutableListOf<Voice>()
    private val bus = Bus(Mixer.BLOCK)
    private var flute: BansuriMusic? = null
    private var degree = 0
    private var first = true
    private var rested = false
    private val solo = if (variedCello && arrangement.hasSoloCello) CelloPhrases(seed, arrangement, root, mode) else null
    private var lastCello = 48
    private var motif = rng.int(3)
    private var gain = 0f

    private fun samples(seconds: Double) = (seconds * sr).toInt()
    private fun midi(d: Int) = root + mode[Math.floorMod(d, 7)] + 12 * Math.floorDiv(d, 7)
    private fun hz(d: Int) = tuning.hz(midi(d), midi(degree))
    private fun near(d: Int, target: Int): Int {
        val low = d + 7 * Math.floorDiv(target - midi(d), 12)
        return if (target - midi(low) <= 6) low else low + 7
    }

    fun chord(d: Int, duration: Double, energy: Float) {
        degree = d
        val opening = first
        first = false
        if (energy < Energy.HOME) return
        // Leave an occasional whole chord to the singers, never two in succession.
        rested = !opening && !rested && rng.chance(0.17 * energyScale(energy, 2.0, 0.35))
        if (rested) return
        if (rng.chance(0.32)) motif = rng.int(3)
        val start = if (opening) 4.2 else rng.range(0.9, 2.8)
        val span = duration - start
        val bass = near(d, 51)
        when (arrangement) {
            ChoirArrangement.PIANO -> keys(bass, start, span, false, 0.24f)
            ChoirArrangement.CELLO, ChoirArrangement.CELLO_HARP, ChoirArrangement.CONTEMPLATIVE -> {
                if (solo == null) cello(start, span)
                else {
                    // Preserve the old bow seeds and duration draws in the accompaniment's stream.
                    repeat(if (span < 10) 3 else 5) { rng.nextLong() }
                }
                val entrance = when (arrangement) {
                    ChoirArrangement.CELLO_HARP -> keys(bass, start + 1.5, span - 1.5, true, 0.13f)
                    ChoirArrangement.CONTEMPLATIVE -> keys(bass, start + span * 0.3, span * 0.65, false, 0.19f, sparse = true)
                    else -> start
                }
                if (solo != null) {
                    solo.compose(d, span, energy, entrance - start)
                    val level = if (arrangement == ChoirArrangement.CELLO) .070f else .061f
                    for (i in 0 until solo.size) {
                        voices += BowedVoice(sr, hz(solo.notes[i]), solo.lengths[i], true, level * solo.strength[i],
                            -.18f, samples(start + solo.starts[i]), Rng(solo.bows[i]))
                    }
                }
            }
            ChoirArrangement.ORGAN_HARP -> {
                organ(bass, start, span)
                keys(bass, start + 1, span - 1, true, 0.09f)
            }
            ChoirArrangement.CELESTIAL -> {
                strings(start, span, high = true)
                keys(bass, start, span, true, 0.16f)
            }
            ChoirArrangement.CATHEDRAL -> {
                organ(bass, start, span)
                bell(bass, start + span * rng.range(0.12, 0.55), 0.064f)
            }
            ChoirArrangement.UPLIFTING_STRINGS -> {
                strings(start, span, high = false)
                keys(bass, start + 0.5, span - 0.5, true, 0.10f)
                if (opening || rng.chance(0.68)) cello(start + 1, span - 1, rising = true)
            }
            ChoirArrangement.STRINGS -> strings(start, span, high = false)
            ChoirArrangement.BANSURI -> flute(start, span, opening)
            ChoirArrangement.HARP -> keys(bass, start, span, true, 0.15f)
            ChoirArrangement.ORGAN -> organ(bass, start, span)
            ChoirArrangement.BELLS -> {
                bell(bass, start, 0.094f)
                if (rng.chance(0.48)) bell(bass + 4, start + span * 0.61, 0.050f)
            }
        }
    }

    // Broken chords alternate with a short answer, sometimes returning with a different ending.
    private fun keys(bass: Int, start: Double, span: Double, harp: Boolean, level: Float, sparse: Boolean = false): Double {
        val pattern = when {
            sparse -> if (rng.chance(0.5)) intArrayOf(4, 9, 7) else intArrayOf(11, 9, 8, 7)
            harp && rng.chance(0.62) -> intArrayOf(0, 4, 9, 11, 14, 11)
            motif == 0 -> intArrayOf(4, 9, 14, 13, 11)
            motif == 1 -> intArrayOf(0, 4, 9, 11, 8, 7)
            else -> intArrayOf(11, 9, 7, 8, 4)
        }
        val entrance = start + rng.range(0.0, 1.2)
        var at = entrance
        val count = pattern.size - rng.int(2)
        for (i in 0 until count) {
            val d = bass + pattern[i]
            val volume = level * rng.range(0.46, 0.73).toFloat() * (300 / hz(d)).pow(0.14).toFloat()
            voices += choirPluck(sr, hz(d), harp, volume, ((midi(d) - 65) * 0.014f + if (harp) 0.15f else -0.06f),
                samples(at), timbre)
            at += when {
                !sparse && pattern[0] <= 4 && i < (if (harp) 3 else 1) -> rng.range(0.18, 0.6)
                else -> span * rng.range(0.12, 0.23)
            }
            if (at > start + span * 0.91) break
        }
        return entrance
    }

    private fun cello(start: Double, span: Double, rising: Boolean = false) {
        val base = near(degree, if (rising) 41 else lastCello.coerceIn(44, 51))
        val line = when {
            rising -> intArrayOf(0, 4, 7, 9)
            motif == 0 -> intArrayOf(0, 4, 2)
            motif == 1 -> intArrayOf(2, 1, 0)
            else -> intArrayOf(4, 2, 0)
        }
        val level = when {
            rising -> .034f
            arrangement == ChoirArrangement.CELLO -> .070f
            else -> .061f
        }
        val count = if (span < 10) 2 else line.size
        var at = start
        for (i in 0 until count) {
            val note = base + line[i]
            val d = when {
                midi(note) < 36 -> note + 7
                midi(note) > 62 -> note - 7
                else -> note
            }
            val len = (start + span - at) / (count - i) * (if (i == count - 1) 1.0 else rng.range(0.78, 1.16))
            lastCello = midi(d)
            voices += BowedVoice(sr, hz(d), len + 0.65, true, level,
                -0.18f, samples(at), Rng(rng.nextLong()))
            at += len
        }
    }

    private fun strings(start: Double, span: Double, high: Boolean) {
        val level = if (high) 0.026f else if (arrangement.uplifting) 0.028f else 0.048f
        fun section(d: Int, at: Double, length: Double, pan: Float, strength: Float) {
            for (i in -2..2) {
                voices += BowedVoice(sr, hz(d) * cents(i * 2.7 + rng.range(-1.8, 1.8)), length + 1.4,
                    false, level * strength / 2.236f, pan + i * 0.12f, samples(at + rng.range(0.0, 0.25)), timbre)
            }
        }
        val top = near(degree + if (rng.chance(0.5)) 2 else 4, if (high) 75 else 65)
        val split = span * rng.range(0.4, 0.65)
        section(top, start, split, -0.23f, 1f)
        section(near(degree, midi(top)), start + split, span - split, -0.23f, 0.95f)
        section(near(degree + 4, if (high) 69 else 56), start + 0.4, span, 0.27f, 0.65f)
        if (!high) section(near(degree, 43), start, span, 0f, 0.55f)
    }

    private fun organ(bass: Int, start: Double, span: Double) {
        fun pipe(d: Int, level: Float, pan: Float, stopped: Boolean) {
            val harmonics = if (stopped) floatArrayOf(1f, .074f, .21f, .027f, .043f, .012f, .018f)
                else floatArrayOf(1f, .47f, .31f, .12f, .081f, .036f, .024f, .012f)
            val specs = harmonics.mapIndexed { i, amp -> OscSpec(Wave.SINE, i + 1.0, amp) }
            voices += PadVoice(sr, hz(d) * cents(rng.range(-2.5, 2.5)), specs, level * .84f, pan, 0.76f, 4400.0,
                0.85, holdSamples = samples(span), autoReleaseSec = 2.2, delaySamples = samples(start + rng.range(0.0, 0.4)), rng = rng)
        }
        pipe(bass - 7, .038f, 0f, true)
        pipe(bass, .042f, -.13f, false)
        pipe(bass + 7, .013f, .19f, false)
        pipe(bass + 4, .023f, .23f, true)
        pipe(bass + 9, .018f, -.2f, false)
    }

    private fun bell(bass: Int, at: Double, level: Float) {
        val ratios = doubleArrayOf(.5, 1.0, 1.19, 1.505, 2.001, 2.52, 3.01, 4.13, 5.45)
        voices += BellVoice(sr, hz(bass), ratios, floatArrayOf(.85f, 1.25f, .26f, .36f, .71f, .14f, .17f, .09f, .05f),
            doubleArrayOf(35.2, 25.5, 11.4, 14.5, 18.0, 9.0, 7.2, 3.8, 2.1),
            DoubleArray(ratios.size) { .34 + .17 * ratios[it] }, level, rng.bipolar() * .18f, .7f,
            delaySamples = samples(at), rng = rng, attackSec = .035)
    }

    private fun flute(start: Double, span: Double, opening: Boolean) {
        val player = flute ?: BansuriMusic(sr, rng.nextLong(), accompaniment = false).also { flute = it }
        val base = near(degree, 63)
        val line = if (!opening && rng.chance(.35)) intArrayOf(0, 2, 0) else when (motif) {
            0 -> intArrayOf(2, 3, 4, 3, 2)
            1 -> intArrayOf(0, 2, 3, 2, 1, 0)
            else -> intArrayOf(4, 3, 2, 1, 0)
        }
        val lengths = DoubleArray(line.size) { rng.range(.45, 1.65) }
        lengths[lengths.lastIndex] = rng.range(2.7, 4.1)
        val scale = min(1.0, span * .88 / lengths.sum())
        player.accompany(DoubleArray(line.size) { hz(base + line[it]) }, DoubleArray(line.size) { lengths[it] * scale }, samples(start))
    }

    fun render(b: Bus, n: Int, energy: Float) {
        bus.clear(n)
        flute?.render(bus, n)
        voices.renderAll(bus, n)
        val target = energyScale(energy, 0.0, 1.12).toFloat() * if (flute == null) 1f else .78f
        val step = (target - gain) * min(1f, n / (0.35f * sr)) / n
        for (i in 0 until n) {
            gain += step
            b.l[i] += bus.l[i] * gain
            b.r[i] += bus.r[i] * gain
            b.sl[i] += bus.sl[i] * gain
            b.sr[i] += bus.sr[i] * gain
        }
    }
}
