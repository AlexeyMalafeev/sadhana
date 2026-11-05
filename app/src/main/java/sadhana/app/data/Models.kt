package sadhana.app.data

import kotlinx.serialization.Serializable
import sadhana.core.audio.Ambience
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
    val musicOn: Boolean = true,
    val musicPreset: MusicPreset = MusicPreset.DRONE,
    val musicVolume: Float = 0.6f,
    val ambience: Ambience = Ambience.NONE,
    // The Listening Room's last choices.
    val listenPreset: MusicPreset = MusicPreset.BOWLS_PAD,
    val listenAmbience: Ambience = Ambience.NONE,
    val listenVolume: Float = 0.7f,
    val listenTimerMin: Int = 0,
    val keepScreenOn: Boolean = true,
) {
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
)
