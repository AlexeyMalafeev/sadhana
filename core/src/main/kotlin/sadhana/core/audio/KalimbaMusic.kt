package sadhana.core.audio

/**
 * A kalimba played freely in the chosen scale over a faint drone that moves to another note
 * of the scale every minute or so and back, with no beat and no
 * pattern: gestures of the thumbs (a single note, a quick pair, a little run of neighbouring
 * tines, two notes together, a low note) at irregular times, separated by uneven pauses. The
 * melody wanders by small steps and drifts back to the middle of the range. Tines are laid
 * out as on the instrument, low in the middle and alternating outwards, which sets each note's
 * place in the stereo field.
 */
class KalimbaMusic(private val sr: Int, seed: Long, harmony: MixHarmony? = null, private val accompaniment: Boolean = true, pure: Boolean = false,
    tonality: PitchSet? = null, echo: Boolean = false,
) : Music {
    private val repeats = if (echo) EchoLayer(sr, .8414f) else null
    private val rng = Rng(seed)
    override var energy = Energy.NEUTRAL
    override val root: Int = rng.pick(listOf(55, 56, 57, 58, 60)).let { harmony?.root?.plus(12) ?: it }
    // Keep the tuning draw in the original random stream even when replay specifies a scale.
    private val chosen = rng.pick(originalKalimba).let { tonality ?: it }
    private val scale = harmony?.scale ?: chosen.notes
    override val scaleName = harmony?.raga?.name ?: chosen.label
    private val tuning = Tuning(root, pure)
    private val keys = (root..root + 24).filter { Math.floorMod(it - root, 12) in scale }.toIntArray()

    private var pos = 3
    private var nextGesture = (1.0 * sr).toLong()
    private var t = 0L

    private val tines = mutableListOf<Voice>()
    // The drone: a low note and a quieter one above it, which move now and then.
    private var drone = droneOn(0, attack = 12.0)
    private val droneFading = mutableListOf<PadVoice>()
    private var droneDegree = 0
    private var nextDroneMove = (rng.range(40.0, 70.0) * sr).toLong()
    private val droneSwell = Lfo(rng.range(20.0, 32.0), rng.d())

    /** A drone on the scale note [iv] semitones above the root: that note an octave down, and its fifth (or octave) above. */
    private fun droneOn(iv: Int, attack: Double): List<PadVoice> {
        val low = root - 12 + iv
        val upper = if (Math.floorMod(iv + 7, 12) in scale) low + 7 else low + 12
        return listOf(
            PadVoice(sr, midiToHz(low.toDouble()), listOf(OscSpec(Wave.TRIANGLE, 1.0, 0.7f), OscSpec(Wave.SINE, 1.0, 0.5f)),
                level = 0.065f, pan = 0f, send = 0.5f, cutoff = 700.0, attackSec = attack, rng = rng),
            PadVoice(sr, midiToHz(upper.toDouble()), listOf(OscSpec(Wave.TRIANGLE, 1.0, 0.6f)),
                level = 0.035f, pan = 0.15f, send = 0.6f, cutoff = 700.0, attackSec = attack * 1.5, rng = rng),
        )
    }

    private fun moveDrone() {
        // Away to another note of the scale, then home again.
        droneDegree = if (droneDegree != 0) 0 else scale[1 + rng.int(scale.size - 1)]
        for (v in drone) { v.release(9.0); droneFading += v }
        drone = droneOn(droneDegree, attack = 9.0)
        nextDroneMove = t + ((if (droneDegree == 0) rng.range(50.0, 100.0) else rng.range(30.0, 60.0)) * sr).toLong()
    }

    /** A small step through the tines, drifting back to the middle when it strays. */
    private fun walk(): Int {
        // The middle it drifts back to: lower tines at low energy, higher at high.
        val mid = keys.size / 2 + (if (energy < 0.3f) -3 else if (energy > 0.75f) 2 else 0)
        val pull = if (pos - mid > 3) -1 else if (mid - pos > 3) 1 else 0
        pos = (pos + rng.pick(listOf(-2, -1, -1, 1, 1, 2)) + pull).coerceIn(0, keys.size - 1)
        return pos
    }

    /**
     * One gesture of the thumbs, starting [at]: a single note, a quick pair, a little run, two
     * notes together, or a low note. Returns how long it lasts, in samples.
     */
    private fun gesture(at: Int): Int {
        val vel = { rng.range(0.55, 0.9).toFloat() * eGain(0.75, 1.1) }
        // At home, only the tonic tines.
        if (atHome) { pos = rng.int(2) * scale.size; pluck(pos, vel(), at); return 0 }
        val r0 = rng.d()
        // Low energy: single notes and the odd low one. High energy: more runs.
        val r = if (energy < 0.25f) (if (r0 < 0.88) 0.0 else r0) else if (energy > 0.75f && r0 < 0.2) 0.7 else r0
        return when {
            r < 0.42 -> { pluck(walk(), vel(), at); 0 }
            r < 0.62 -> {
                val gap = (rng.range(0.12, 0.28) * sr).toInt()
                pluck(walk(), vel(), at); pluck(walk(), vel() * 0.85f, at + gap); gap
            }
            r < 0.76 -> {
                // A run of three to five neighbouring tines, up or down.
                val dir = if (rng.chance(0.5)) 1 else -1
                val count = 3 + rng.int(3) + (if (atPeak) 2 else 0)
                var at2 = at
                for (k in 0 until count) {
                    pos = (pos + dir).coerceIn(0, keys.size - 1)
                    pluck(pos, vel() * (1f - 0.1f * k), at2)
                    if (k < count - 1) at2 += (rng.range(0.1, 0.2) * sr).toInt()
                }
                at2 - at
            }
            r < 0.88 -> {
                val p = walk()
                val other = (p + if (p + 2 < keys.size) 2 else -2).coerceIn(0, keys.size - 1)
                pluck(p, vel(), at); pluck(other, vel() * 0.8f, at + (rng.range(0.0, 0.02) * sr).toInt()); 0
            }
            else -> { pluck(rng.int(3), rng.range(0.7, 0.95).toFloat(), at); 0 }
        }
    }

    /** Uneven pauses: mostly 0.7–2.5 s, sometimes longer, now and then a rest. */
    private fun pause(): Double {
        val r = rng.d()
        return when {
            r < 0.6 -> rng.range(0.7, 2.5)
            r < 0.9 -> rng.range(2.5, 4.5)
            else -> rng.range(5.0, 9.0)
        } * eScale(2.2, 0.65)
    }

    private fun pluck(keyIndex: Int, vel: Float, delay: Int) {
        val midi = keys[keyIndex]
        val hz = tuning.hz(midi)
        val bright = (1.0 - (midi - root) / 48.0)
        val side = if (keyIndex % 2 == 0) -1f else 1f
        tines += BellVoice(sr, hz,
            ratios = doubleArrayOf(1.0, 2.0, 5.93),
            amps = floatArrayOf(1f, 0.05f, 0.18f),
            t60 = doubleArrayOf(3.2 * bright, 1.2, 0.3),
            level = 0.32f * vel, pan = side * (0.1f + 0.5f * keyIndex / keys.size), send = 0.4f,
            strike = 0.02f * vel, delaySamples = delay, rng = rng)
    }

    override fun render(b: Bus, n: Int) {
        val end = t + n
        while (nextGesture < end) {
            val at = (nextGesture - t).toInt().coerceAtLeast(0)
            val len = gesture(at)
            nextGesture += len + (pause() * sr).toLong()
        }
        if (accompaniment) {
            // At low energy the drone stays on the tonic, and comes home early if it is away.
            if (atHome && droneDegree != 0) nextDroneMove = t
            if (t >= nextDroneMove && droneDegree == 0 && energy < 0.25f) nextDroneMove = t + (15.0 * sr).toLong()
            if (t >= nextDroneMove) moveDrone()
            // A slow swell keeps it breathing between moves.
            val cut = 650.0 + 200.0 * droneSwell.step(n.toDouble() / sr)
            for (d in drone) { d.cutoff = cut; d.render(b, n) }
            for (d in droneFading) d.cutoff = cut
            droneFading.renderAll(b, n)
        }
        if (repeats == null) tines.renderAll(b, n) else repeats.render(b, n) { tines.renderAll(it, n) }
        t = end
    }
}
