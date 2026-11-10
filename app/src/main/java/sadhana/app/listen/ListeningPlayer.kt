package sadhana.app.listen

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import sadhana.app.audio.AudioOutput
import sadhana.app.data.Store
import sadhana.core.audio.Ambience
import sadhana.core.audio.MusicOptions
import sadhana.core.audio.MusicPreset

/**
 * The Listening Room: plays a music preset live, endlessly, outside a practice, with an
 * optional nature sound and a timer that fades out and stops. Owned by the application, so it
 * outlives the screen; [ListeningService] keeps it running with the screen off.
 */
class ListeningPlayer(private val context: Context, private val store: Store) {
    data class State(
        /** What is actually playing. */
        val preset: MusicPreset,
        /** What was chosen: [preset], or Shuffle. */
        val choice: MusicPreset,
        val ambience: Ambience,
        val startedAt: Long,
        /** When the timer stops the music, or null without a timer. */
        val endsAt: Long?,
    )

    private val _state = MutableStateFlow<State?>(null)
    /** Null when nothing is playing. */
    val state: StateFlow<State?> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var audio: AudioOutput? = null
    private var release: Job? = null
    private var timer: Job? = null

    /**
     * Starts [choice] (Shuffle picks a preset), or crossfades to it if something is already
     * playing, with the saved nature sound and volume. Choosing Shuffle again moves on to another preset.
     */
    fun play(choice: MusicPreset) {
        val s = store.settings.value
        release?.cancel(); release = null
        val cur = _state.value
        val preset = resolveMusic(choice, avoid = cur?.preset)
        val out = audio ?: AudioOutput().also { audio = it; it.start() }
        out.mixer.musicVolume = s.musicVolume
        out.mixer.startMusic(preset, fadeSec = if (cur != null) 5.0 else 3.0, ambience = s.nature, options = s.musicOptions())
        _state.value = State(preset, choice, s.nature, cur?.startedAt ?: System.currentTimeMillis(), null)
        if (cur == null) {
            ContextCompat.startForegroundService(context, Intent(context, ListeningService::class.java))
            scheduleTimer(s.listenTimerMin)
        } else _state.value = _state.value?.copy(endsAt = timerEnd)
    }

    /** Plays the saved music when the app opens, if that is switched on and nothing else plays. */
    fun autoStart() {
        val s = store.settings.value
        if (s.musicOnOpen && _state.value == null) play(s.music)
    }

    /** Fades out over [fadeSec] and releases the audio. */
    fun stop(fadeSec: Double = 3.0) {
        if (_state.value == null) return
        timer?.cancel(); timer = null; timerEnd = null
        _state.value = null
        val out = audio ?: return
        out.mixer.stopMusic(fadeSec)
        release?.cancel()
        release = scope.launch {
            delay((fadeSec * 1000).toLong() + 300)
            out.stop()
            if (audio === out) audio = null
        }
    }

    /** Stops at once, for when a practice or a preview needs the speaker. */
    fun stopNow() {
        timer?.cancel(); timer = null; timerEnd = null
        release?.cancel(); release = null
        _state.value = null
        audio?.stop(); audio = null
    }

    fun setAmbience(a: Ambience) {
        audio?.mixer?.setAmbience(a)
        _state.value = _state.value?.copy(ambience = a)
    }

    fun setVolume(v: Float) { audio?.mixer?.musicVolume = v }

    /** A Music lab switch changed: the same music starts again under the new options. */
    fun setOptions(o: MusicOptions) { if (_state.value != null) audio?.mixer?.setOptions(o) }

    /** Minutes until the music fades out and stops; 0 for no timer. Restarts the count. */
    fun setTimer(minutes: Int) {
        store.update { it.copy(listenTimerMin = minutes) }
        if (_state.value != null) scheduleTimer(minutes)
    }

    private var timerEnd: Long? = null

    private fun scheduleTimer(minutes: Int) {
        timer?.cancel(); timer = null; timerEnd = null
        if (minutes > 0) {
            val end = System.currentTimeMillis() + minutes * 60_000L
            timerEnd = end
            // The last half minute is a slow fade, so the music never stops abruptly.
            timer = scope.launch { delay(end - System.currentTimeMillis() - FADE_MS); stop(fadeSec = FADE_MS / 1000.0) }
        }
        _state.value = _state.value?.copy(endsAt = timerEnd)
    }

    companion object {
        const val FADE_MS = 30_000L
    }
}

/** [choice] itself, or for Shuffle a random preset other than [avoid]. */
fun resolveMusic(choice: MusicPreset, avoid: MusicPreset? = null): MusicPreset =
    if (choice != MusicPreset.SHUFFLE) choice else MusicPreset.playable.filter { it != avoid }.random()
