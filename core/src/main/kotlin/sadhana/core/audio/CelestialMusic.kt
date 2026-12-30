package sadhana.core.audio

/** A crystal melody and its reflection over slow Lydian chords. */
internal class CelestialMusic(private val sr: Int, seed: Long, options: MusicOptions) : Music {
    private val legacy = options.legacyInstruments
    private val varied = options.variedCelestial && !legacy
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
    private val melody = CelestialPhrases(timing)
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
            if (varied) {
                if (!atHome) playPhrase(degree, gain)
            } else replayFigure(degree, gain)
            next += pulse * 8
            bar++
        }
        next -= n
        voices.renderAll(b, n)
    }

    private fun playPhrase(degree: Int, gain: Float) {
        melody.next(energy)
        val pan = if (timing.chance(.5)) -.56f else .56f
        for (i in 0 until melody.size) {
            val note = degree + melody.notes[i]
            val at = next + (pulse * melody.beats[i]).toInt()
            crystal(note, at, pan, .054f * gain)
            if (atPeak) crystal(note + 7, at + pulse / 3, -pan, .012f)
        }
        if (energy > .38f && timing.chance(.85)) {
            // Answer part of the line in reverse, on the other side of the room.
            val count = minOf(melody.size, 2 + timing.int(3))
            var at = next + delay(1.6, 3.1)
            for (i in 0 until count) {
                crystal(degree + melody.notes[count - 1 - i], at, -pan, .022f * gain)
                at += delay(.65, 1.42)
            }
        }
    }

    /** The preview and v2.10–2.11 share the same five-note figure and random draws. */
    private fun replayFigure(degree: Int, gain: Float) {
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

/** Degrees relative to the current chord. Reuse the arrays and sometimes the opening interval. */
internal class CelestialPhrases(private val rng: Rng) {
    private val chord = intArrayOf(0, 2, 4, 7, 9)
    val notes = IntArray(7)
    val beats = DoubleArray(7)
    var size = 0
        private set
    private var previousSize = 0

    fun next(energy: Float) {
        val quiet = energy < .35f
        val oldSize = size
        val choices = if (quiet) 4 else 6
        size = 2 + rng.int(choices)
        if (size == oldSize && size == previousSize) size = if (size == choices + 1) 2 else size + 1
        previousSize = oldSize

        // A returning opening needs a different length. Equal lengths get a new starting tone.
        val recall = oldSize > 0 && size != oldSize && size > 2 && rng.chance(.28)
        if (!recall) {
            val start = rng.int(chord.size)
            notes[0] = if (size == oldSize && notes[0] == chord[start]) chord[(start + 1) % chord.size] else chord[start]
        }
        var direction = if (recall) notes[1].compareTo(notes[0]) else if (rng.chance(.5)) 1 else -1
        for (i in (if (recall) 2 else 1) until size) {
            if (rng.chance(.32)) direction = -direction
            val stride = if (rng.chance(.55)) 1 else 2 + rng.int(2)
            val from = notes[i - 1]
            if (from + direction * stride !in 0..9) direction = -direction
            val target = from + direction * stride
            notes[i] = if (i < size - 1) target else chord.minBy {
                if (it == from) Int.MAX_VALUE else kotlin.math.abs(it - target)
            }
        }

        // Leave room for a breath inside longer phrases and for the last bell to ring.
        val pause = if (size >= 4) 1 + rng.int(size - 1) else -1
        beats[0] = rng.range(.25, 1.9)
        val pace = if (quiet) 1.4 else 1.0
        for (i in 1 until size) {
            val gap = if (i == pause) rng.range(1.4, 2.1) else rng.range(.55, 1.28)
            beats[i] = beats[i - 1] + gap * pace
        }
        val span = beats[size - 1] - beats[0]
        val scale = minOf(1.0, (7.4 - beats[0]) / span)
        for (i in 1 until size) beats[i] = beats[0] + (beats[i] - beats[0]) * scale
    }
}
