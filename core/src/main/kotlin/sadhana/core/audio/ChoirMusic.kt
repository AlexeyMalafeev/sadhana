package sadhana.core.audio

/**
 * A wordless choir: four parts (bass, tenor, alto, soprano) holding slow chords in the current
 * mode, each note sung by a small ensemble of detuned saws. The ensemble is split into a left
 * and a right section, each shaped by three formant filters that drift on their own between
 * "aah", "oh" and "ooh". A new chord comes every 14–22 s; the parts move to the nearest chord
 * tone, one after another, so the harmony shifts rather than jumps.
 *
 * [uplifting] makes it majestic rather than wistful: a major key (Ionian or Lydian) a little
 * higher, chords that move the way hymns do (I, IV, V, vi and ii, with V leading home), the
 * soprano opened up higher, mostly the bright "aah" vowel, and a new chord every 12–18 s.
 */
class ChoirMusic(
    private val sr: Int, seed: Long, private val uplifting: Boolean = false, pure: Boolean = false,
    arrangement: ChoirArrangement? = null, variedCello: Boolean = true,
) : Music {
    private val rng = Rng(seed)
    override var energy = Energy.NEUTRAL
    override val root: Int = rng.pick(if (uplifting) listOf(48, 49, 50, 51, 53) else listOf(45, 46, 47, 48, 50))
    private val chosen = rng.pick(if (uplifting) listOf(PitchSet.MAJOR, PitchSet.LYDIAN) else MODES)
    override val scaleName = chosen.label
    private val mode = chosen.notes

    /** Each chord is tuned against its own root, the root against the tonic. */
    private val tuning = Tuning(root, pure)
    private val instruments = arrangement?.let { ChoirParts(sr, seed, it, tuning, root, mode, variedCello) }

    /** A vowel: any of the three, or mostly "aah" when [uplifting]; the dark "ooh" at low energy, "aah" at the peak. */
    private fun pickVowel(): Int = if (energy < 0.25f) 2 else if (atPeak) 0 else if (!uplifting) rng.int(3) else rng.d().let { if (it < 0.55) 0 else if (it < 0.9) 1 else 2 }

    /** Formant centres (Hz) and gains for each vowel: aah, oh, ooh. */
    private val vowelHz = arrayOf(doubleArrayOf(730.0, 1090.0, 2440.0), doubleArrayOf(570.0, 840.0, 2410.0), doubleArrayOf(300.0, 870.0, 2240.0))
    private val vowelGain = arrayOf(floatArrayOf(1f, 0.5f, 0.22f), floatArrayOf(1f, 0.42f, 0.14f), floatArrayOf(1f, 0.3f, 0.08f))
    private val formantQ = doubleArrayOf(8.0, 11.0, 18.0)

    private inner class Section(pan: Float) {
        val bus = Bus(Mixer.BLOCK)
        val filters = Array(3) { Svf() }
        val hz = vowelHz[0].copyOf()
        val gain = vowelGain[0].copyOf()
        var vowel = pickVowel()
        var nextVowel = sec(rng.range(8.0, 18.0))
        val gl: Float
        val gr: Float
        init { panGains(pan).let { gl = it.first; gr = it.second } }

        fun render(b: Bus, n: Int) {
            if (t >= nextVowel) { vowel = pickVowel(); nextVowel = t + sec(rng.range(10.0, 22.0)) }
            for (k in 0 until 3) {
                hz[k] += (vowelHz[vowel][k] - hz[k]) * 0.004
                gain[k] += (vowelGain[vowel][k] - gain[k]) * 0.004f
                filters[k].set(hz[k], formantQ[k], sr)
            }
            val g0 = gain[0] / formantQ[0].toFloat(); val g1 = gain[1] / formantQ[1].toFloat(); val g2 = gain[2] / formantQ[2].toFloat()
            for (i in 0 until n) {
                val x = bus.l[i]
                filters[0].process(x); filters[1].process(x); filters[2].process(x)
                val y = (filters[0].band * g0 + filters[1].band * g1 + filters[2].band * g2) * 4f + x * 0.05f
                b.l[i] += y * gl; b.r[i] += y * gr
                b.sl[i] += y * 0.6f * gl; b.sr[i] += y * 0.6f * gr
            }
            bus.clear(n)
        }
    }

    private val sections = arrayOf(Section(-0.5f), Section(0.5f))
    /** Ranges, as semitones above the root, and levels of the four parts. */
    private val lows = intArrayOf(0, 7, 12, 17)
    private val highs = if (uplifting) intArrayOf(12, 19, 26, 31) else intArrayOf(12, 19, 24, 29)
    private val partLevel = floatArrayOf(0.1f, 0.07f, 0.063f, 0.056f).also { if (uplifting) for (i in it.indices) it[i] *= 0.8f }
    private val current = IntArray(4) { -1 }
    private val singing = Array(4) { mutableListOf<PadVoice>() }
    private val fading = mutableListOf<PadVoice>()
    private val pendingAt = LongArray(4) { Long.MAX_VALUE }
    private val pendingNote = IntArray(4)

    private var chordDegree = 0
    private var t = 0L
    private var nextChord = 0L

    private fun sec(s: Double) = (s * sr).toLong()
    private fun degree(d: Int): Int = mode[Math.floorMod(d, 7)] + 12 * Math.floorDiv(d, 7)

    private fun startNote(part: Int, midi: Int) {
        for (v in singing[part]) { v.release(5.0); fading += v }
        singing[part].clear()
        val hz = tuning.hz(midi, root + degree(chordDegree))
        for (s in sections.indices) {
            val d = if (s == 0) -1.0 else 1.0
            val specs = listOf(OscSpec(Wave.SAW, cents(-11.0 * d), 0.35f), OscSpec(Wave.SAW, cents(4.0 * d), 0.35f), OscSpec(Wave.SAW, cents(13.0 * d), 0.3f))
            singing[part] += PadVoice(sr, hz, specs, level = partLevel[part], pan = -1f, send = 0f, cutoff = 4500.0,
                attackSec = rng.range(3.5, 5.0), rng = rng).also { it.tag = s }
        }
        current[part] = midi
    }

    private fun nextChord() {
        chordDegree = if (atHome) 0 else if (uplifting) when (chordDegree) {
            0 -> rng.pick(listOf(3, 3, 4, 5, 1))   // I goes to IV, V, vi or ii
            3 -> rng.pick(listOf(0, 0, 4, 1))      // IV to I, V or ii
            4 -> rng.pick(listOf(0, 0, 0, 5))      // V leads home, or to vi
            5 -> rng.pick(listOf(3, 3, 1, 4))      // vi to IV, ii or V
            else -> 4                              // ii to V
        } else when (chordDegree) {
            0 -> rng.pick(listOf(3, 4, 5, 2, 3))
            else -> if (rng.chance(0.55)) 0 else rng.pick(listOf(3, 4, 5, 1))
        }
        val tones = intArrayOf(degree(chordDegree), degree(chordDegree + 2), degree(chordDegree + 4))
        for (part in 0 until 4) {
            // At the peak the sopranos may go a fourth higher.
            val candidates = (lows[part]..highs[part] + (if (part == 3 && atPeak) 5 else 0)).filter { iv -> tones.any { Math.floorMod(iv - it, 12) == 0 } }
                .map { root + it }
            // The bass sings the chord's root; the others move as little as they can.
            val target = if (part == 0) root + Math.floorMod(tones[0], 12).let { if (it > 7) it - 12 else it }
            else if (current[part] < 0) rng.pick(candidates)
            else candidates.minByOrNull { kotlin.math.abs(it - current[part]) + rng.f() }!!
            if (target != current[part]) {
                pendingNote[part] = target
                pendingAt[part] = t + sec(if (current[part] < 0) part * 1.5 else rng.range(0.0, 3.0))
            }
        }
    }

    override fun render(b: Bus, n: Int) {
        if (atHome && chordDegree != 0) nextChord = t
        if (t >= nextChord) {
            nextChord()
            val duration = (if (uplifting) rng.range(12.0, 18.0) else rng.range(14.0, 22.0)) * eScale(1.6, 0.8)
            nextChord = t + sec(duration)
            instruments?.chord(chordDegree, duration, energy)
        }
        for (part in 0 until 4) if (t >= pendingAt[part]) { startNote(part, pendingNote[part]); pendingAt[part] = Long.MAX_VALUE }
        // The upper parts thin out as the energy falls: the sopranos first, then the altos.
        for (part in 0 until 4) {
            val lv = partLevel[part] * eGain(PART_LOW[part], PART_HIGH[part])
            for (v in singing[part]) v.level = lv
        }

        for (part in 0 until 4) for (v in singing[part]) v.render(sections[v.tag].bus, n)
        for (v in fading) v.render(sections[v.tag].bus, n)
        fading.removeAll { it.done }
        for (s in sections) s.render(b, n)
        instruments?.render(b, n, energy)
        t += n
    }

    private companion object {
        /** Each part's level at energy 0 and 1, relative to neutral: bass, tenor, alto, soprano. */
        val PART_LOW = doubleArrayOf(0.8, 0.6, 0.25, 0.0)
        val PART_HIGH = doubleArrayOf(1.05, 1.1, 1.15, 1.25)
    }
}
