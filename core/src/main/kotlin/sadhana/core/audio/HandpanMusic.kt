package sadhana.core.audio

/**
 * A low ding marks each bar. The tone fields answer in two-bar lines with occasional pickups.
 * [grooves] keeps the first bar for eight passes. Earlier pieces replay the original mutations.
 */
class HandpanMusic(
    private val sr: Int, seed: Long, private val grooves: Boolean = false, tonality: PitchSet? = null,
    private val legacy: Boolean = false, varied: Boolean = true,
) : Music {
    private val rng = Rng(seed)
    override var energy = Energy.NEUTRAL
    /** Chooses what energy adds, so the main sequence of random numbers is undisturbed. */
    private val dyn = Rng(seed xor 0x510E527FADE682D1L)
    override val root: Int = rng.pick(listOf(48, 49, 50, 51, 52))
    private val chosen = rng.pick(originalHandpan).let { tonality ?: it }
    override val scaleName = if (chosen == PitchSet.AEOLIAN) "Natural minor (Kurd)" else chosen.label
    private val fields = (7..26).filter { it % 12 in chosen.notes }.take(8).map { root + it }.toIntArray()

    /** Steps are sixteenth notes; a bar is 16 of them. */
    private val stepLen = (60.0 / rng.range(66.0, 76.0) / 4 * sr).toLong()
    private val pattern = IntArray(32) { NONE }
    private var repeatsLeft = 0
    private var step = 0
    private var dingOnly = false
    private var nextStep = (0.8 * sr).toLong()
    private var t = 0L
    private val notes = mutableListOf<Voice>()

    // Previously every strike consumed draws from the pattern generator. Preserve that on replay.
    private val phrases = if (varied && !legacy) HandpanPhrases(seed, grooves, fields.size) else null
    private val sound = if (phrases == null) rng else Rng(seed xor 0x1D8B926CL)
    private val play = IntArray(32) { NONE }
    private var ghostField = 0

    private fun newGroove() {
        pattern.fill(NONE)
        pattern[0] = DING; pattern[16] = DING
        var k = 1 + rng.int(3)
        for (s in 2 until 32 step 2) {
            if (s == 16 || !rng.chance(0.78)) continue
            k = (k + rng.pick(listOf(-2, -1, 1, 1, 2, -1, 3))).let { if (it < 0) 1 else if (it >= fields.size) fields.size - 3 else it }
            pattern[s] = k
        }
        // Two or three sixteenth pickups, leading into the next note.
        repeat(2 + rng.int(2)) {
            val s = 1 + 2 * rng.int(16)
            if (pattern[(s + 1) % 32] >= 0) pattern[s] = (pattern[(s + 1) % 32] + 1).coerceAtMost(fields.size - 1)
        }
        ghostField = rng.int(4)
        for (s in listOf(7, 15, 23, 31)) if (pattern[s] == NONE && rng.chance(0.5)) pattern[s] = GHOST
        repeatsLeft = 7
    }

    private fun varyGroove() {
        pattern.copyInto(play)
        if (!rng.chance(0.6)) return
        val s = 2 * (1 + rng.int(15))
        when (rng.int(3)) {
            0 -> if (play[s] >= 0) play[s] = (play[s] + if (rng.chance(0.5)) 1 else -1).coerceIn(0, fields.size - 1)
            1 -> if (play[s] >= 0) play[s] = NONE
            else -> { val g = s - 1; if (play[g] == NONE) play[g] = GHOST }
        }
    }

    private fun newPattern() {
        pattern.fill(NONE)
        pattern[0] = DING; pattern[16] = DING
        var k = rng.int(3)
        // Mostly eighth notes, with a few sixteenths and gaps.
        for (s in 2 until 32 step 2) {
            if (s == 16 || !rng.chance(0.6)) continue
            k = (k + rng.pick(listOf(-2, -1, 1, 1, 2, 2, 3))).let { if (it < 0) 1 else if (it >= fields.size) fields.size - 3 else it }
            pattern[s] = k
        }
        for (s in listOf(7, 15, 23, 31)) if (rng.chance(0.3)) pattern[s] = GHOST
        repeatsLeft = 4 + rng.int(5)
    }

    private fun mutate() {
        val s = 2 * (1 + rng.int(15))
        if (s != 16) pattern[s] = if (pattern[s] >= 0 && rng.chance(0.4)) NONE else rng.int(fields.size)
    }

    /** The energy below which a step's note is left out: pickups and ghosts go first, the main beats last. */
    private fun threshold(step: Int) = if (step % 8 == 0) 0.1f else if (step % 4 == 0) 0.2f else if (step % 2 == 0) 0.35f else 0.45f

    private fun hit(midi: Int, velocity: Float, pan: Float, ring: Double, delay: Int) {
        val vel = velocity * eGain(0.75, 1.1)
        val hz = midiToHz(midi.toDouble())
        notes += BellVoice(sr, hz,
            ratios = doubleArrayOf(1.0, 2.0, 3.0),
            amps = floatArrayOf(1f, 0.4f, 0.2f),
            t60 = doubleArrayOf(5.0 * ring, 3.0 * ring, 1.4 * ring),
            beats = doubleArrayOf(0.35, 0.7, 1.1),
            level = (if (legacy) 0.22f else 0.18f) * vel, pan = pan, send = 0.5f, strike = 0.035f * vel,
            delaySamples = delay, rng = sound, attackSpread = if (legacy) null else 0.125f)
    }

    override fun render(b: Bus, n: Int) {
        val end = t + n
        while (nextStep < end) {
            val offset = (nextStep - t).toInt().coerceAtLeast(0)
            if (step == 0) {
                if (phrases != null) {
                    val fresh = repeatsLeft == 0
                    if (fresh) {
                        if (grooves) newGroove() else newPattern()
                    } else repeatsLeft--
                    dingOnly = phrases.next(pattern, play, fresh, repeatsLeft, energy)
                } else if (grooves) {
                    if (repeatsLeft == 0) newGroove() else repeatsLeft--
                    varyGroove()
                } else {
                    if (repeatsLeft == 0) newPattern() else { repeatsLeft--; if (rng.chance(0.35)) mutate() }
                    dingOnly = rng.chance(0.08 * eScale(4.0, 0.0))
                }
            }
            val p = if (grooves || phrases != null) play[step] else pattern[step]
            val delay = (offset + (sound.range(-0.01, 0.01) * sr).toInt()).coerceAtLeast(0)
            when {
                // At home, one ding a bar pair and nothing else.
                p == DING -> if (step == 0 || !atHome) hit(root, 0.85f + sound.range(0.0, 0.15).toFloat(), 0f, 1.5, offset)
                dingOnly -> {}
                energy < threshold(step) -> {}
                // High energy fills some of the gaps with ghost notes.
                p == NONE -> if (step % 2 == 1 && energy > 0.75f && dyn.chance((energy - 0.75) * 0.8))
                    hit(fields[dyn.int(4)], 0.25f, dyn.bipolar() * 0.4f, 0.6, delay)
                p == GHOST -> hit(fields[if (grooves) ghostField else sound.int(4)], 0.25f, sound.bipolar() * 0.4f, 0.6, delay)
                p >= 0 -> {
                    // Tone fields sit in a zigzag around the ding, so neighbours land on opposite sides.
                    val side = if (p % 2 == 0) -1f else 1f
                    hit(fields[p], 0.55f + sound.range(0.0, 0.3).toFloat(), side * (0.2f + 0.06f * p), 1.0 - 0.04 * p, delay)
                }
            }
            // At the peak the ding's octave marks the middle of each bar.
            if (atPeak && step % 16 == 8 && (phrases == null || p < 0 || fields[p] != root + 12))
                hit(root + 12, 0.4f, 0f, 1.0, offset)
            step = (step + 1) % 32
            nextStep += stepLen
        }
        notes.renderAll(b, n)
        t = end
    }

    internal companion object {
        const val NONE = -1
        const val DING = -2
        const val GHOST = -3
    }
}
