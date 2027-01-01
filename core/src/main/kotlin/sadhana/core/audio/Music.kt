package sadhana.core.audio

import kotlin.math.pow

/** Endless generative music. Renders into a [Bus]; never repeats exactly. */
interface Music {
    /** MIDI note of the tonic, used to tune the chimes to the music. */
    val root: Int
    /** The scale, raga or fixed tones this instance actually uses. */
    val scaleName: String
    /** How full the music is, 0–1 ([Energy]). Set by the audio thread between renders; untouched, it stays neutral. */
    var energy: Float
    fun restPercussion(rest: Boolean) {}
    fun render(b: Bus, n: Int)
}

/**
 * [trimDb] is a fixed level correction that brings every preset to the same loudness (BS.1770,
 * measured over several seeds by `./gradlew :core:measureLoudness`), so Shuffle doesn't change the
 * volume from day to day. [room] is the reverb's room size while the preset plays: smaller for the
 * plucked and struck presets, whose notes blur in a long tail.
 */
enum class MusicPreset(val label: String, val description: String, val trimDb: Double = 0.0, val room: Float = Reverb.DEFAULT_ROOM) {
    DRONE("Deep drone", "Slowly breathing low drones, drifting harmonies, distant bells and air", trimDb = -1.5),
    NIGHT("Night", "Soft pads, a slow four-chord cycle and scattered pentatonic bells"),
    TANPURA("Tanpura", "Buzzing tanpura strings wandering slowly around a raga scale, with now and then a harp sweep", trimDb = -1.5),
    BOWLS("Singing bowls", "Bowls struck softly and left to ring, now and then one sung around its rim", trimDb = 0.5),
    BOWLS_PAD("Singing bowls and pad", "The same bowls over a soft, slowly shifting pad"),
    SHRUTI("Shruti box", "A reed drone on Sa and Pa that breathes with the bellows"),
    SHRUTI_BELLS("Shruti box and bells", "A reed drone with soft bell melodies", trimDb = -0.5),
    BANSURI("Bansuri", "A bamboo flute playing slow phrases in a raga over a soft celestial pad", trimDb = -1.0),
    BANSURI_SOLO("Solo Bansuri", "Bamboo flute on its own, with shorter pauses between phrases", trimDb = -1.0),
    MEHFIL("Mehfil", "Flute and plucked lute over fingerpicked guitar, bass and gentle hand percussion.", trimDb = 0.5, room = 0.81f),
    ENSEMBLE("Choir", "Wordless voices with instruments. Choose an arrangement or shuffle them. Tap Choir again for a new piece."),
    // Replay only. Both original identifiers are stored in history and backups.
    CHOIR("Choir (voices only)", "Wordless voices on aah and ooh holding slow, shifting chords"),
    CHOIR_UPLIFTING("Choir, uplifting (voices only)", "The same voices in a major key, moving through bright, hymn-like chords", trimDb = 0.5),
    KALIMBA("Kalimba", "A thumb piano played freely, notes and little runs at irregular times, over a faint drone", trimDb = 2.0, room = 0.78f),
    HANDPAN("Handpan", "Slow grooves on a steel handpan around its deep central note", trimDb = 1.5, room = 0.8f),
    HANDPAN_GROOVES("Handpan grooves", "A steady opening bar with changing answers across eight passes", trimDb = 0.5, room = 0.75f),
    SANTOOR("Santoor", "A hammered dulcimer over a quiet drone: single strikes, bouncing hammers and short runs in a raga", trimDb = 1.5, room = 0.8f),
    LOOPS("Loops", "A few held notes and short piano phrases on loops of unequal length, falling together differently each time", trimDb = -0.5),
    MYSTICAL("Mystical I", "A quiet drone and bowed glass over slowly shifting minor harmonies", trimDb = -1.5),
    MYSTICAL_II("Mystical II", "Bowed glass, low strings and distant bronze echoes over shifting minor harmonies", trimDb = -3.5),
    CELESTIAL("Celestial", "Crystalline notes and distant reflections drifting over floating chords"),
    MAJESTIC("Majestic", "Horn calls over rising bowed strings. Melodies with memory adds a live clarinet.", trimDb = -2.5, room = 0.82f),
    CUSTOM("Custom mix", "A ground and a voice sharing one key and scale", room = 0.8f),
    SHUFFLE("Shuffle", "A different one each session");

    fun title(arrangement: ChoirArrangement?, mehfil: MehfilArrangement? = null, version: MehfilVersion = MehfilVersion.COURTYARD): String = when {
        this == MEHFIL -> listOfNotNull(label, version.takeUnless { it == MehfilVersion.COURTYARD }?.label, mehfil?.label).joinToString(" · ")
        this == ENSEMBLE && arrangement != null -> "$label · ${arrangement.label}"
        else -> label
    }

    val isHandpan get() = this == HANDPAN || this == HANDPAN_GROOVES

    companion object {
        val playable = listOf(DRONE, NIGHT, TANPURA, BOWLS, BOWLS_PAD, SHRUTI_BELLS, BANSURI, MEHFIL, ENSEMBLE, KALIMBA, HANDPAN, HANDPAN_GROOVES, SANTOOR, LOOPS, MYSTICAL, MYSTICAL_II, CELESTIAL, MAJESTIC)
        /** The presets that [MusicOptions.pureTuning] changes: those built on a drone or on held chords. */
        val pureTunable = listOf(CUSTOM, DRONE, TANPURA, BOWLS, BOWLS_PAD, SHRUTI, SHRUTI_BELLS, BANSURI, BANSURI_SOLO, MEHFIL, ENSEMBLE, CHOIR, CHOIR_UPLIFTING, SANTOOR, LOOPS)
        /** The presets that [MusicOptions.memory] changes. */
        val withMemory = listOf(CUSTOM, BANSURI, BANSURI_SOLO, MAJESTIC)
        val revisedInstruments = listOf(SANTOOR, LOOPS, HANDPAN, HANDPAN_GROOVES, CELESTIAL, MAJESTIC, SHRUTI_BELLS)
        val withEcho = listOf(BANSURI, BANSURI_SOLO, KALIMBA, SANTOOR)
        val withTabla = listOf(BANSURI, SHRUTI, NIGHT)
        /** The presets that [MusicOptions.dayPart] changes: those that play in a raga. */
        val ragaBased = listOf(CUSTOM, TANPURA, SHRUTI_BELLS, BANSURI, BANSURI_SOLO, MEHFIL, SANTOOR)
    }
}

/** The preset Shuffle picks for [seed]; any other preset is itself. */
internal fun MusicPreset.resolved(seed: Long) =
    if (this == MusicPreset.SHUFFLE) MusicPreset.playable[Rng(seed).int(MusicPreset.playable.size)] else this

/** The same pitch description replay will report. Only initialise the preset, without rendering samples. */
fun MusicPreset.replayScaleName(seed: Long, options: MusicOptions): String =
    createMusic(this, 24000, seed, options).scaleName

/** Only the clarinet mix needs extra headroom. Keep both earlier Majestic mixes at their saved level. */
internal fun MusicPreset.trimFor(o: MusicOptions) = if (this == MusicPreset.MAJESTIC && o.majesticClarinet) -3.0 else trimDb

internal fun createMusic(preset: MusicPreset, sr: Int, seed: Long, o: MusicOptions = MusicOptions()): Music {
    if (preset == MusicPreset.SHUFFLE) return createMusic(preset.resolved(seed), sr, seed + 1, o)
    val m = createUntrimmed(preset, sr, seed, o)
    val trim = preset.trimFor(o)
    val lead = if (trim == 0.0) m else Trimmed(m, 10.0.pow(trim / 20).toFloat())
    return if (o.tabla && preset in MusicPreset.withTabla) WithTabla(lead, preset, sr, seed, m as? BansuriMusic) else lead
}

/** Scales a preset's whole output, dry and reverb send alike, by its loudness trim. */
private class Trimmed(private val m: Music, private val gain: Float) : Music {
    override fun restPercussion(rest: Boolean) = m.restPercussion(rest)
    override val scaleName get() = m.scaleName
    override val root get() = m.root
    override var energy: Float
        get() = m.energy
        set(v) { m.energy = v }
    override fun render(b: Bus, n: Int) {
        m.render(b, n)
        for (i in 0 until n) { b.l[i] *= gain; b.r[i] *= gain; b.sl[i] *= gain; b.sr[i] *= gain }
    }
}

private fun createUntrimmed(preset: MusicPreset, sr: Int, seed: Long, o: MusicOptions): Music = when (preset) {
    MusicPreset.CUSTOM -> CustomMusic(sr, seed, o)
    MusicPreset.DRONE -> DroneMusic(sr, seed, o.pureTuning)
    MusicPreset.NIGHT -> NightMusic(sr, seed, tonality = preset.chosenScale(seed, o) ?: PitchSet.AEOLIAN)
    MusicPreset.TANPURA -> TanpuraMusic(sr, seed, pure = o.pureTuning, dayPart = o.dayPart)
    MusicPreset.BOWLS -> BowlsMusic(sr, seed, pure = o.pureTuning)
    MusicPreset.BOWLS_PAD -> BowlsMusic(sr, seed, pad = true, pure = o.pureTuning)
    MusicPreset.SHRUTI -> ShrutiMusic(sr, seed, pure = o.pureTuning)
    MusicPreset.SHRUTI_BELLS -> ShrutiMusic(sr, seed, bells = true, pure = o.pureTuning, dayPart = o.dayPart, legacy = o.legacyInstruments)
    MusicPreset.BANSURI -> BansuriMusic(sr, seed, o)
    MusicPreset.BANSURI_SOLO -> BansuriMusic(sr, seed, o, accompaniment = false, closerPhrases = true)
    MusicPreset.MEHFIL -> if (o.mehfilVersion == MehfilVersion.COURTYARD) CourtyardMusic(sr, seed, o) else MehfilMusic(sr, seed, o)
    MusicPreset.ENSEMBLE -> {
        val arrangement = o.choirFor(seed)
        val choir = ChoirMusic(sr, seed, arrangement.uplifting, o.pureTuning, arrangement, o.variedCello)
        Trimmed(choir, 10.0.pow(arrangement.trimDb / 20).toFloat())
    }
    MusicPreset.CHOIR -> ChoirMusic(sr, seed, pure = o.pureTuning)
    MusicPreset.CHOIR_UPLIFTING -> ChoirMusic(sr, seed, uplifting = true, pure = o.pureTuning)
    MusicPreset.KALIMBA -> KalimbaMusic(sr, seed, echo = o.melodyEcho, tonality = preset.chosenScale(seed, o))
    MusicPreset.HANDPAN, MusicPreset.HANDPAN_GROOVES -> HandpanMusic(sr, seed, grooves = preset == MusicPreset.HANDPAN_GROOVES,
        tonality = preset.chosenScale(seed, o), legacy = o.legacyInstruments, varied = o.variedHandpan)
    MusicPreset.SANTOOR -> SantoorMusic(sr, seed, legacy = o.legacyInstruments, echo = o.melodyEcho, pure = o.pureTuning, dayPart = o.dayPart)
    MusicPreset.LOOPS -> LoopsMusic(sr, seed, legacy = o.legacyInstruments, pure = o.pureTuning)
    MusicPreset.MYSTICAL -> MysticalMusic(sr, seed, legacy = true)
    MusicPreset.MYSTICAL_II -> MysticalMusic(sr, seed)
    MusicPreset.CELESTIAL -> CelestialMusic(sr, seed, o)
    MusicPreset.MAJESTIC -> MajesticMusic(sr, seed, o)
    MusicPreset.SHUFFLE -> error("resolved in createMusic")
}

/** A singing-bowl strike, used by the chimes and occasionally by the music. */
internal fun bowl(sr: Int, hz: Double, strength: Float, rng: Rng, delay: Int = 0, pan: Float = 0f) = BellVoice(
    sr, hz,
    ratios = doubleArrayOf(1.0, 2.74, 5.18, 8.16),
    amps = floatArrayOf(1f, 0.6f, 0.35f, 0.15f),
    t60 = doubleArrayOf(9.0, 5.5, 3.2, 1.8),
    beats = doubleArrayOf(0.9, 1.7, 2.6, 3.4),
    level = 0.28f * strength, pan = pan, send = 0.35f, strike = 0.12f * strength, delaySamples = delay, rng = rng,
)

/** A small soft bell. */
internal fun bell(sr: Int, hz: Double, level: Float, pan: Float, send: Float, rng: Rng, delay: Int = 0, decay: Double = 1.0) = BellVoice(
    sr, hz,
    ratios = doubleArrayOf(1.0, 2.76, 5.4),
    amps = floatArrayOf(1f, 0.25f, 0.08f),
    t60 = doubleArrayOf(2.8 * decay, 1.6 * decay, 0.9 * decay),
    level = level, pan = pan, send = send, delaySamples = delay, rng = rng,
)
