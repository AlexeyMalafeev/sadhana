package sadhana.core.audio

/**
 * A shruti box: free reeds on Sa, Pa and upper Sa (with a quiet low Sa), each a pair of reeds
 * a few cents apart for the harmonium's beating, breathing with the bellows. The bellows push
 * every 5–7 s, so the drone swells and eases but never stops; a little air hiss rides on each
 * push. Every minute or so the upper reed is closed or opened, and now and then Pa gives way
 * to Ma for a while.
 *
 * With [bells], a soft mallet bell plays sparse melodies an octave and more above. Lines
 * climb, descend or turn back to Sa or Pa, with long rests. While the Ma reed sounds, Ga
 * becomes Ma so the bells never rub against it. The bells have their own randomness, so the
 * drone plays exactly as it would without them.
 */
class ShrutiMusic(
    private val sr: Int, seed: Long, private val bells: Boolean = false, pure: Boolean = false,
    dayPart: DayPart? = null, private val harmony: MixHarmony? = null, private val bellsOnly: Boolean = false,
    legacy: Boolean = false,
) : Music {
    private val rng = Rng(seed)
    override var energy = Energy.NEUTRAL
    override val root: Int = rng.pick(listOf(48, 49, 50, 51, 52)).let { harmony?.root ?: it }
    private val tuning = Tuning(root, pure)

    private fun reed(midi: Int, level: Float, pan: Float, attack: Double) = PadVoice(sr, tuning.hz(midi),
        listOf(OscSpec(Wave.SAW, 1.0, 0.5f), OscSpec(Wave.SAW, cents(rng.range(3.0, 6.0)), 0.5f), OscSpec(Wave.TRIANGLE, 2.0, 0.15f)),
        level = level, pan = pan, send = 0.35f, cutoff = 1600.0, q = 0.9, attackSec = attack, rng = rng)

    private val sa = reed(root, 0.15f, -0.15f, 4.0)
    private val lowSa = reed(root - 12, 0.088f, 0f, 6.0)
    private var pa = reed(root + (harmony?.second ?: 7), 0.105f, 0.2f, 5.0)
    private var upper: PadVoice? = reed(root + 12, 0.07f, 0.1f, 8.0)
    /** A high Pa reed that opens only at the peak of the energy. */
    private var crown: PadVoice? = null
    private val fading = mutableListOf<PadVoice>()

    private val air = Svf()
    private val noise = Rng(rng.nextLong())

    private var pushPhase = 0.0
    private var pushLen = rng.range(5.0, 7.0)
    private var bellows = 0.7f
    private var t = 0L
    private var nextUpper = sec(rng.range(50.0, 90.0))
    private var nextMa = sec(rng.range(120.0, 200.0))
    private var onMa = false

    private fun sec(s: Double) = (s * sr).toLong()

    // The bell melody (only with [bells]).
    private val bellRng = Rng(seed xor 0x6A09E667F3BCC909L)
    private val bellRaga = bellRng.pick(when (dayPart) {
        null -> listOf(PitchSet.BHUPALI, PitchSet.DURGA, PitchSet.MADHMAD_SARANG)
        DayPart.MORNING -> listOf(PitchSet.DESHKAR)
        DayPart.AFTERNOON -> listOf(PitchSet.MADHMAD_SARANG)
        DayPart.EVENING -> listOf(PitchSet.BHUPALI, PitchSet.HAMSADHWANI)
        DayPart.NIGHT -> listOf(PitchSet.DURGA)
    })
    override val scaleName = harmony?.raga?.name ?: if (bells) bellRaga.label else "Sa–Pa drone with occasional Ma"
    private val bellScale = harmony?.scale ?: bellRaga.notes
    /** From Pa below the bells' Sa (two octaves above the drone's) to Pa above. */
    private val bellPitches = (root + 19..root + 31).filter { Math.floorMod(it - root, 12) in bellScale }.toIntArray()
    private val bellHome = bellPitches.indexOf(root + 24)
    private var bellPos = bellHome
    // Custom mix uses its own raga, which need not have a Pa.
    private val melody = if (bells && !legacy && harmony == null) ShrutiPhrases(seed, bellPitches, bellHome) else null
    private val noteAt = LongArray(6)
    private val noteMidi = IntArray(6)
    private var noteCount = 0
    private var noteIdx = 0
    private var nextPhrase = sec(bellRng.range(8.0, 14.0))
    private val bellVoices = mutableListOf<Voice>()

    private fun composePhrase(start: Long) {
        if (melody == null) return originalPhrase(start)
        melody.next(energy)
        noteCount = melody.size
        noteIdx = 0
        for (i in 0 until noteCount) {
            noteMidi[i] = bellPitches[melody.notes[i]]
            noteAt[i] = start + sec(melody.times[i])
        }
        nextPhrase = noteAt[noteCount - 1] + sec(melody.rest)
    }

    private fun originalPhrase(start: Long) {
        noteCount = 2 + bellRng.int(4)
        var at = start
        for (k in 0 until noteCount) {
            if (k > 0) {
                bellPos = (bellPos + bellRng.pick(listOf(-2, -1, -1, 1, 1, 2))).coerceIn(0, bellPitches.size - 1)
                at += sec(bellRng.range(1.0, 2.6))
            }
            noteAt[k] = at
            noteMidi[k] = bellPitches[bellPos]
        }
        // Come to rest on Sa or Pa, whichever is nearer.
        var best = bellHome
        for (i in bellPitches.indices) {
            val pc = Math.floorMod(bellPitches[i] - root, 12)
            if ((pc == 0 || pc == 7) && kotlin.math.abs(i - bellPos) < kotlin.math.abs(best - bellPos)) best = i
        }
        bellPos = best
        noteMidi[noteCount - 1] = bellPitches[best]
        noteIdx = 0
        nextPhrase = at + sec(bellRng.range(7.0, 15.0) * eScale(2.2, 0.6))
    }

    private fun renderBells(b: Bus, n: Int) {
        val end = t + n
        // The bell rests while the energy is very low.
        if (noteIdx >= noteCount && nextPhrase < end) { if (energy < 0.15f) nextPhrase = end + sec(5.0) else composePhrase(maxOf(nextPhrase, t)) }
        while (noteIdx < noteCount && noteAt[noteIdx] < end) {
            var m = noteMidi[noteIdx]
            if (onMa && Math.floorMod(m - root, 12) == 4) m += 1
            val vel = melody?.strength?.get(noteIdx) ?: if (noteIdx == noteCount - 1) 0.9f else bellRng.range(0.6, 0.85).toFloat()
            bellVoices += BellVoice(sr, tuning.hz(m),
                ratios = doubleArrayOf(1.0, 2.0, 3.98), amps = floatArrayOf(1f, 0.12f, 0.22f),
                t60 = doubleArrayOf(4.5, 2.5, 1.2), beats = doubleArrayOf(0.5, 0.8, 1.3),
                level = 0.14f * vel * eGain(0.75, 1.1), pan = bellRng.range(-0.4, 0.4).toFloat(), send = 0.6f, strike = 0.015f * vel,
                delaySamples = (noteAt[noteIdx] - t).toInt().coerceAtLeast(0), rng = bellRng)
            noteIdx++
        }
        bellVoices.renderAll(b, n)
    }

    override fun render(b: Bus, n: Int) {
        if (bellsOnly) { renderBells(b, n); t += n; return }
        val s = n.toDouble() / sr
        // At low energy the upper reed stays closed and Ma gives way to Pa; at the peak a high Pa opens.
        if (energy < 0.3f) upper?.let { it.release(8.0); fading += it; upper = null }
        if (onMa && energy < 0.2f) nextMa = t
        if (t >= nextMa && !onMa && energy < 0.2f) nextMa = t + sec(20.0)
        if (atPeak && crown == null) crown = reed(root + 12 + (harmony?.second ?: 7), 0.04f, -0.1f, 10.0)
        else if (energy < 0.75f) crown?.let { it.release(10.0); fading += it; crown = null }
        if (t >= nextUpper) {
            val u = upper
            if (u != null) { u.release(8.0); fading += u; upper = null } else if (energy >= 0.3f) upper = reed(root + 12, 0.07f, 0.1f, 8.0)
            nextUpper = t + sec(rng.range(50.0, 100.0))
        }
        if (harmony == null && t >= nextMa) {
            onMa = !onMa
            pa.release(6.0); fading += pa
            pa = reed(root + if (onMa) 5 else 7, 0.105f, 0.2f, 6.0)
            nextMa = t + sec(if (onMa) rng.range(40.0, 70.0) else rng.range(150.0, 240.0))
        }

        // The bellows: a quick push to full, then a slow sag, repeated with a little irregularity.
        pushPhase += s / pushLen
        if (pushPhase >= 1.0) { pushPhase -= 1.0; pushLen = rng.range(5.0, 7.0) }
        val target = if (pushPhase < 0.15) 1f else (1f - 0.3f * ((pushPhase - 0.15) / 0.85).toFloat())
        bellows += (target - bellows) * 0.08f
        val swell = (0.8f + 0.2f * bellows) * eGain(0.7, 1.1)
        val cut = (1300.0 + 600.0 * bellows) * eScale(0.75, 1.2)
        sa.level = 0.15f * swell; lowSa.level = 0.088f * swell; pa.level = 0.105f * swell
        upper?.level = 0.07f * swell; crown?.level = 0.04f * swell
        sa.cutoff = cut; lowSa.cutoff = cut; pa.cutoff = cut; upper?.cutoff = cut; crown?.cutoff = cut

        sa.render(b, n); lowSa.render(b, n); pa.render(b, n); upper?.render(b, n); crown?.render(b, n)
        fading.renderAll(b, n)
        if (bells) renderBells(b, n)

        air.set(2400.0, 0.8, sr)
        val airGain = 0.006f * bellows * bellows
        for (i in 0 until n) {
            air.process(noise.bipolar())
            val y = air.band * airGain
            b.l[i] += y; b.r[i] += y
        }
        t += n
    }
}
