package sadhana.core.audio

import kotlin.math.pow

/**
 * Choices beside a preset's original sound. [pureTuning] changes how it sounds without changing
 * what it plays: for one seed, the same notes at the same times. With [dynamics] the music ebbs
 * and flows (see [Energy]): the key, scale and instrument stay, but notes come and go with the
 * energy; without it every preset plays exactly as it always has. With [memory] the Bansuri and
 * Majestic's optional clarinet use [Alap]. With a [dayPart] the raga-based presets
 * play a raga of that time of day; null leaves the choice to the seed alone, as before.
 */
data class MusicOptions(
    val ground: Ground = Ground.TANPURA, val voice: MixVoice = MixVoice.BANSURI,
    val pureTuning: Boolean = false, val dynamics: Boolean = false, val memory: Boolean = false, val dayPart: DayPart? = null,
    /** Older saved pieces use the original tuning draw or their recorded alternative. */
    val alternateScale: Boolean? = null,
    val scale: PitchSet? = null,
    val arrangement: ChoirArrangement? = null,
    val tabla: Boolean = false,
    /** Replay metadata. New performances always use the current instrument sounds. */
    val melodyEcho: Boolean = true,
    val legacyInstruments: Boolean = false,
    val meteredFlute: Boolean = true,
    val mehfil: MehfilArrangement? = null,
    val mehfilPercussion: Boolean = true,
    val courtyardSpeed: Double = 0.9,
    val mehfilVersion: MehfilVersion = MehfilVersion.COURTYARD,
    val variedCelestial: Boolean = true,
    val variedCello: Boolean = true,
    val variedHandpan: Boolean = true,
    val variedEnsemble: Boolean = true,
)

/** Direct core callers can also request a seeded choice. Saved pieces always name the result. */
fun MusicOptions.choirFor(seed: Long) = arrangement ?: Rng(seed).pick(ChoirArrangement.entries)

/** Five-limit just intonation: the ratio of each semitone above the tonic. */
private val PURE = doubleArrayOf(1.0, 16.0 / 15, 9.0 / 8, 6.0 / 5, 5.0 / 4, 4.0 / 3, 45.0 / 32, 3.0 / 2, 8.0 / 5, 5.0 / 3, 9.0 / 5, 15.0 / 8)

/**
 * Turns notes into frequencies: equal temperament, or with [pure] the simple ratios of just
 * intonation against the tonic [root], which stop the slow beating of thirds and sixths
 * against a drone. The tonic and its octaves are the same either way.
 *
 * [sixth] replaces 5/3 where the major sixth should be a pure fifth above the second (27/16)
 * rather than a pure third above the fourth.
 */
class Tuning(private val root: Int, private val pure: Boolean, private val sixth: Double = 5.0 / 3) {
    fun hz(midi: Int): Double = if (pure) ratio(midi - root) * midiToHz(root.toDouble()) else midiToHz(midi.toDouble())

    /**
     * [midi] tuned against [bass] (itself tuned against the tonic), for chords built on another
     * degree: every chord is pure over its own bass note.
     */
    fun hz(midi: Int, bass: Int): Double = if (pure) ratio(midi - bass) * hz(bass) else midiToHz(midi.toDouble())

    private fun ratio(semitones: Int): Double {
        val pc = Math.floorMod(semitones, 12)
        return (if (pc == 9) sixth else PURE[pc]) * 2.0.pow(Math.floorDiv(semitones, 12))
    }
}
