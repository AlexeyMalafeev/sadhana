package sadhana.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import sadhana.core.audio.Ambience
import sadhana.core.audio.ChoirArrangement
import sadhana.core.audio.MehfilArrangement
import sadhana.core.audio.MehfilVersion
import sadhana.core.audio.DayPart
import sadhana.core.audio.Ground
import sadhana.core.audio.MixVoice
import sadhana.core.audio.MusicOptions
import sadhana.core.audio.MusicPreset
import sadhana.core.audio.PitchSet
import sadhana.core.audio.choirFor
import sadhana.core.audio.mehfilFor
import sadhana.core.audio.chosenScale
import sadhana.core.audio.scales
import sadhana.core.library.Library
import sadhana.core.library.PosePlacement
import sadhana.core.model.Focus
import sadhana.core.model.Style
import sadhana.core.run.SpokenInstructions
import sadhana.core.run.SpokenNames

@Serializable
data class StyleSettings(
    val poseCount: Int,
    val holdScale: Double,
    val restSec: Int,
    val savasanaSec: Int,
)

@Serializable
data class Settings(
    val style: Style = Style.HATHA,
    val hatha: StyleSettings = StyleSettings(poseCount = 12, holdScale = 1.0, restSec = 15, savasanaSec = 300),
    val yin: StyleSettings = StyleSettings(poseCount = 5, holdScale = 0.8, restSec = 30, savasanaSec = 300),
    val sunRounds: Int = 0,
    val sunStepSec: Int = 4,
    val switchSec: Int = 5,
    val prepSec: Int = 10,
    val maxLevel: Int = 2,
    val voiceOn: Boolean = true,
    val spokenInstructions: SpokenInstructions = SpokenInstructions.OFF,
    val spokenNames: SpokenNames = SpokenNames.ENGLISH,
    val speechRate: Float = 0.9f,
    val chimesOn: Boolean = true,
    val chimeVolume: Float = 0.8f,
    // One deep gong ends Savasana instead of the three bowls. Off, as before v1.9.0.
    val savasanaGong: Boolean = true,
    // One music choice, set in the Listening Room, for the app's start, the room and practices.
    // New names in v1.2.0 (the old musicPreset, ambience and listen* fields are ignored), so
    // everyone starts from Shuffle without nature sounds.
    val music: MusicPreset = MusicPreset.SHUFFLE,
    // Null shuffles the arrangements each time a new choir piece begins.
    val choirArrangement: ChoirArrangement? = null,
    val mehfilArrangement: MehfilArrangement? = null,
    val mehfilPercussion: Boolean = true,
    val mixGround: Ground = Ground.TANPURA,
    val mixVoice: MixVoice = MixVoice.BANSURI,
    val shuffleMixes: Boolean = false,
    val nature: Ambience = Ambience.NONE,
    val voiceVolume: Float = 1f,
    val musicVolume: Float = 0.6f,
    val natureVolume: Float = musicVolume,
    val musicOnOpen: Boolean = true,
    val musicOn: Boolean = true,
    val listenTimerMin: Int = 0,
    // The Music lab.
    val pureTuning: Boolean = false,
    // Ebb and flow: the music follows the practice, and rises and falls on its own in the Listening Room.
    // Off, every preset plays as it did before v1.7.0.
    val dynamics: Boolean = true,
    // Melodies with memory gives Bansuri its returning phrases and adds a clarinet to Majestic.
    val melodies: Boolean = true,
    // Raga by time of day, for the raga-based presets. Off, any raga at any hour, as before v1.8.0.
    val ragaByTime: Boolean = true,
    // Names of the presets Shuffle leaves out.
    val shuffleSkip: Set<String> = emptySet(),
    val keepScreenOn: Boolean = true,
    @SerialName("learnedInversions") // Preserve existing choices in settings and backups.
    val learnedPoses: Set<String> = emptySet(),
    val freeMinutes: Int = 20,
    val meditationSec: Int = 0,
    val manualYinSides: Boolean = false,
    val posePlacements: Map<String, PosePlacement> = emptyMap(),
    val transferHoldSec: Map<String, Int> = emptyMap(),
    val tabla: Boolean = false,
) {
    /** The Music lab switches for a piece that starts at [hour] (0–23). */
    fun musicOptions(hour: Int = java.time.LocalTime.now().hour) = MusicOptions(
        ground = mixGround, voice = mixVoice, tabla = tabla, pureTuning = pureTuning, dynamics = dynamics, memory = melodies, dayPart = if (ragaByTime) DayPart.of(hour) else null)

    /** Apply the switch to Majestic's actual replay so toggling the clarinet keeps the practice dynamics and vice versa. */
    fun labOptions(preset: MusicPreset, current: MusicOptions, change: (Settings) -> Settings): MusicOptions {
        if (preset == MusicPreset.MAJESTIC) {
            val next = change(copy(melodies = current.memory, dynamics = current.dynamics))
            return current.copy(memory = next.melodies && !current.legacyInstruments, dynamics = next.dynamics)
        }
        return change(this).musicOptions().copy(tabla = current.tabla, meteredFlute = current.meteredFlute,
            courtyardSpeed = current.courtyardSpeed, melodyEcho = current.melodyEcho, legacyInstruments = current.legacyInstruments,
            mehfilPercussion = current.mehfilPercussion, variedCelestial = current.variedCelestial,
            variedCello = current.variedCello, variedHandpan = current.variedHandpan,
            variedEnsemble = current.variedEnsemble)
    }

    /** Only settings migrate. A saved CHOIR or CHOIR_UPLIFTING still plays the original voices. */
    fun currentMusicChoices(): Settings {
        val old = setOf(MusicPreset.CHOIR.name, MusicPreset.CHOIR_UPLIFTING.name)
        val skips = if (shuffleSkip.containsAll(old)) shuffleSkip + MusicPreset.ENSEMBLE.name else shuffleSkip
        val choice = when {
            music.name in old -> MusicPreset.ENSEMBLE
            music == MusicPreset.SHRUTI -> MusicPreset.SHRUTI_BELLS
            music == MusicPreset.BANSURI_SOLO -> MusicPreset.BANSURI
            else -> music
        }
        return copy(music = choice, shuffleSkip = skips - old - "SHRUTI" - "BANSURI_SOLO")
    }

    fun newMusicOptions(choice: MusicPreset, preset: MusicPreset, previous: ChoirArrangement?, lastMehfil: String? = null): MusicOptions {
        val o = musicOptions().copy(melodyEcho = preset in MusicPreset.withEcho)
        if (preset == MusicPreset.MEHFIL) return o.copy(mehfilPercussion = mehfilPercussion,
            mehfil = mehfilArrangement ?: MehfilArrangement.entries.filter { it.name != lastMehfil }.random())
        if (preset == MusicPreset.ENSEMBLE) return o.copy(arrangement = choirArrangement
            ?: ChoirArrangement.entries.filter { it != previous }.random())
        return if (choice == MusicPreset.SHUFFLE && shuffleMixes) o.copy(
            ground = Ground.entries.filter { it != Ground.NONE }.random(),
            voice = MixVoice.entries.filter { it != MixVoice.NONE }.random()) else o
    }
    fun forStyle(s: Style) = if (s == Style.HATHA) hatha else yin
    fun withStyle(s: Style, v: StyleSettings) = if (s == Style.HATHA) copy(hatha = v) else copy(yin = v)
    fun poseLibrary() = Library.withPlacements(posePlacements, transferHoldSec)
}

@Serializable
data class SessionRecord(
    val startedAt: Long,
    val style: Style,
    val focus: Focus,
    val durationSec: Int,
    val poseIds: List<String>,
    val finished: Boolean,
    val sunRounds: Int = 0,
    /** What played when the practice ended; null if the music was off, and in records from before v1.5.0. */
    val music: MusicPiece? = null,
    /** The calendar date chosen for a practice logged outside the app, kept across time zones. */
    val manualDate: String? = null,
    val savasanaOnly: Boolean = false,
    val freePractice: Boolean = false,
    /** Finished holds per pose ID. Older records have no information about the second side. */
    val poseHolds: List<Int> = emptyList(),
) {
    val poseCount get() = if (poseHolds.isEmpty()) poseIds.size else poseHolds.sum()
}

/**
 * One piece of music, enough to play it again: the preset, the seed that decides its key and
 * every note, and the Music lab switches it was heard with (they change what a seed sounds like).
 * Pieces from before v1.7.0 have no [dynamics], and those from before v1.8.0 no [memory] or
 * [dayPart] (the time of day whose raga it plays, a [DayPart] name), so they play as they did then.
 * [preset] is the enum value's name, kept as text so that a preset removed or renamed later
 * can't make the history unreadable; such a piece just can't be played.
 */
@Serializable
data class MusicPiece(
    val preset: String, val seed: Long, val pureTuning: Boolean = false, val dynamics: Boolean = false,
    val memory: Boolean = false, val dayPart: String? = null,
    val ground: String? = null, val voice: String? = null,
    val alternateScale: Boolean = false,
    val scale: String? = null,
    val arrangement: String? = null,
    val tabla: Boolean = false,
    val mehfilVersion: String? = null,
    val melodyEcho: Boolean = false,
    val meteredFlute: Boolean = false,
    val revisedInstrument: Boolean = false,
    val courtyardSpeed: Double? = null,
    val variedCelestial: Boolean = false,
    val variedCello: Boolean = false,
    val variedHandpan: Boolean = false,
    val variedEnsemble: Boolean = false,
) {
    /** Record switches only for the presets they change, so replay labels describe what played. */
    constructor(preset: MusicPreset, seed: Long, options: MusicOptions) :
        // Both Mystical variants retain the saved identifiers used before the split.
        this(if (preset == MusicPreset.MYSTICAL_II) MusicPreset.MYSTICAL.name else preset.name, seed,
            options.pureTuning && preset in MusicPreset.pureTunable, options.dynamics,
            options.memory && preset in MusicPreset.withMemory && (preset != MusicPreset.CUSTOM || options.voice == MixVoice.BANSURI) &&
                (preset != MusicPreset.MAJESTIC || !options.legacyInstruments),
            options.dayPart?.name?.takeIf { preset in MusicPreset.ragaBased },
            options.ground.name.takeIf { preset == MusicPreset.CUSTOM }, options.voice.name.takeIf { preset == MusicPreset.CUSTOM },
            options.alternateScale == true,
            if (options.alternateScale == null) preset.chosenScale(seed, options)?.name else null,
            when (preset) {
                MusicPreset.ENSEMBLE -> options.choirFor(seed).name
                MusicPreset.MEHFIL -> options.mehfilFor(seed).name
                else -> null
            },
            if (preset == MusicPreset.MEHFIL) options.mehfilPercussion else options.tabla && preset in MusicPreset.withTabla,
            options.mehfilVersion.name.takeIf { preset == MusicPreset.MEHFIL && options.mehfilVersion != MehfilVersion.ORIGINAL },
            options.melodyEcho && preset in MusicPreset.withEcho,
            options.meteredFlute && preset == MusicPreset.BANSURI && options.tabla,
            preset == MusicPreset.MYSTICAL_II || (!options.legacyInstruments && preset in MusicPreset.revisedInstruments),
            options.courtyardSpeed.takeIf { it != .75 && preset == MusicPreset.MEHFIL && options.mehfilVersion == MehfilVersion.COURTYARD },
            preset == MusicPreset.CELESTIAL && !options.legacyInstruments && options.variedCelestial,
            preset == MusicPreset.ENSEMBLE && options.choirFor(seed).hasSoloCello && options.variedCello,
            preset.isHandpan && !options.legacyInstruments && options.variedHandpan,
            options.variedEnsemble && when (preset) {
                MusicPreset.MAJESTIC -> !options.legacyInstruments
                MusicPreset.MEHFIL -> options.mehfilVersion == MehfilVersion.COURTYARD
                else -> false
            })
    /** Older Shruti bell entries can carry a tabla flag that playback always drops. */
    val playbackKey: MusicPiece
        get() = if (tabla && preset == MusicPreset.SHRUTI_BELLS.name) copy(tabla = false) else this

    fun versionOrNull() = if (mehfilVersion == null) MehfilVersion.ORIGINAL else MehfilVersion.entries.find { it.name == mehfilVersion }
    fun mehfilOrNull() = MehfilArrangement.entries.find { it.name == arrangement }
    fun arrangementOrNull() = ChoirArrangement.entries.find { it.name == arrangement }
    fun presetOrNull(): MusicPreset? {
        if (preset == MusicPreset.MYSTICAL.name && revisedInstrument) return MusicPreset.MYSTICAL_II
        return MusicPreset.entries.find { it.name == preset && it != MusicPreset.SHUFFLE }?.takeIf {
            if (it == MusicPreset.MEHFIL) return@takeIf mehfilOrNull() != null && versionOrNull() != null
            if (it == MusicPreset.ENSEMBLE) return@takeIf arrangementOrNull() != null
            it != MusicPreset.CUSTOM || (Ground.entries.any { g -> g.name == ground } && MixVoice.entries.any { v -> v.name == voice })
        }
    }
    fun dayPartOrNull(): DayPart? = DayPart.entries.find { it.name == dayPart }
    fun options() = MusicOptions(mehfil = mehfilOrNull(),
        courtyardSpeed = if (preset == MusicPreset.MEHFIL.name && versionOrNull() == MehfilVersion.COURTYARD)
            courtyardSpeed?.takeIf { it in 0.75..1.0 } ?: 0.75 else 0.9,
        legacyInstruments = !revisedInstrument && presetOrNull() in MusicPreset.revisedInstruments,
        variedCelestial = preset != MusicPreset.CELESTIAL.name || variedCelestial,
        variedCello = preset != MusicPreset.ENSEMBLE.name || arrangementOrNull()?.hasSoloCello != true || variedCello,
        variedHandpan = presetOrNull()?.isHandpan != true || variedHandpan,
        variedEnsemble = variedEnsemble || (preset != MusicPreset.MAJESTIC.name && preset != MusicPreset.MEHFIL.name),
        melodyEcho = melodyEcho, meteredFlute = !tabla || meteredFlute,
        mehfilVersion = if (preset == MusicPreset.MEHFIL.name) versionOrNull() ?: MehfilVersion.ORIGINAL else MehfilVersion.COURTYARD,
        mehfilPercussion = preset != MusicPreset.MEHFIL.name || tabla,
        tabla = presetOrNull() in MusicPreset.withTabla && tabla, arrangement = arrangementOrNull(), ground = Ground.entries.find { it.name == ground } ?: Ground.TANPURA,
        voice = MixVoice.entries.find { it.name == voice } ?: MixVoice.BANSURI, pureTuning = pureTuning, dynamics = dynamics, memory = memory, dayPart = dayPartOrNull(),
        alternateScale = alternateScale.takeIf { scale == null && !presetOrNull()?.scales.isNullOrEmpty() },
        scale = PitchSet.entries.find { it.name == scale })
}

/** A piece the person kept, in the Listening Room's Saved list. */
@Serializable
data class SavedMusic(val piece: MusicPiece, val savedAt: Long)
