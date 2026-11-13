package sadhana.app.data

import kotlinx.serialization.Serializable
import sadhana.core.audio.Ambience
import sadhana.core.audio.MusicOptions
import sadhana.core.audio.MusicPreset
import sadhana.core.model.Focus
import sadhana.core.model.Style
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
    val spokenNames: SpokenNames = SpokenNames.ENGLISH,
    val speechRate: Float = 0.9f,
    val chimesOn: Boolean = true,
    val chimeVolume: Float = 0.8f,
    // One music choice, set in the Listening Room, for the app's start, the room and practices.
    // New names in v1.2.0 (the old musicPreset, ambience and listen* fields are ignored), so
    // everyone starts from Shuffle without nature sounds.
    val music: MusicPreset = MusicPreset.SHUFFLE,
    val nature: Ambience = Ambience.NONE,
    val musicVolume: Float = 0.6f,
    val musicOnOpen: Boolean = true,
    val musicOn: Boolean = true,
    val listenTimerMin: Int = 0,
    // The Music lab: experiments beside the original sound, each off until switched on.
    val pureTuning: Boolean = false,
    // Ebb and flow: the music follows the practice, and rises and falls on its own in the Listening Room.
    // Off, every preset plays as it did before v1.7.0.
    val dynamics: Boolean = true,
    // Names of the presets Shuffle leaves out.
    val shuffleSkip: Set<String> = emptySet(),
    val keepScreenOn: Boolean = true,
) {
    fun musicOptions() = MusicOptions(pureTuning = pureTuning, dynamics = dynamics)
    fun forStyle(s: Style) = if (s == Style.HATHA) hatha else yin
    fun withStyle(s: Style, v: StyleSettings) = if (s == Style.HATHA) copy(hatha = v) else copy(yin = v)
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
)

/**
 * One piece of music, enough to play it again: the preset, the seed that decides its key and
 * every note, and the Music lab switches it was heard with (they change what a seed sounds like).
 * Pieces from before v1.7.0 have no [dynamics], so they play as they did then.
 * [preset] is the enum value's name, kept as text so that a preset removed or renamed later
 * can't make the history unreadable; such a piece just can't be played.
 */
@Serializable
data class MusicPiece(val preset: String, val seed: Long, val pureTuning: Boolean = false, val dynamics: Boolean = false) {
    /** Pure tuning is recorded only for the presets it changes, so the label never claims it for the others. */
    constructor(preset: MusicPreset, seed: Long, options: MusicOptions) :
        this(preset.name, seed, options.pureTuning && preset in MusicPreset.pureTunable, options.dynamics)
    fun presetOrNull(): MusicPreset? = MusicPreset.playable.find { it.name == preset }
    fun options() = MusicOptions(pureTuning = pureTuning, dynamics = dynamics)
}

/** A piece the person kept, in the Listening Room's Saved list. */
@Serializable
data class SavedMusic(val piece: MusicPiece, val savedAt: Long)
