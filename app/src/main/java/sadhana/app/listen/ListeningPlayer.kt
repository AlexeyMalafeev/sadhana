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
import sadhana.app.data.MusicPiece
import sadhana.app.data.Store
import sadhana.core.audio.Ambience
import sadhana.core.audio.MusicOptions
import sadhana.core.audio.MusicPreset
import kotlin.random.Random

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
        val seed: Long,
        val options: MusicOptions,
        /** A piece played again from history or the Saved list, rather than a new one. */
        val replay: Boolean = false,
        val scaleLabel: String? = null,
    ) {
        val piece get() = MusicPiece(preset, seed, options)
    }

    private val _state = MutableStateFlow<State?>(null)
    /** Null when nothing is playing. */
    val state: StateFlow<State?> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var audio: AudioOutput? = null
    private var release: Job? = null
    private var timer: Job? = null
    private var pausedForBackground: Pair<State, Long>? = null

    /**
     * Starts [choice] (Shuffle picks a preset), or crossfades to it if something is already
     * playing, with the saved nature sound and volume. Choosing Shuffle again moves on to another preset.
     */
    fun play(choice: MusicPreset) {
        val s = store.settings.value
        val preset = resolveMusic(choice, avoid = _state.value?.preset, skip = s.shuffleSkip, mixes = s.shuffleMixes)
        begin(preset, choice, Random.nextLong(), store.newMusicOptions(choice, preset), replay = false)
    }

    /** Plays [piece] again from its beginning, as it was heard: same key, same notes. False if its preset no longer exists. */
    fun play(piece: MusicPiece): Boolean {
        val preset = piece.presetOrNull() ?: return false
        begin(preset, preset, piece.seed, piece.options(), replay = true)
        return true
    }

    private fun showScale(preset: MusicPreset, seed: Long, options: MusicOptions, label: String) {
        val cur = _state.value
        if (cur != null && cur.preset == preset && cur.seed == seed && cur.options == options)
            _state.value = cur.copy(scaleLabel = label)
        pausedForBackground?.let { (paused, time) ->
            if (paused.preset == preset && paused.seed == seed && paused.options == options)
                pausedForBackground = paused.copy(scaleLabel = label) to time
        }
    }

    private fun begin(preset: MusicPreset, choice: MusicPreset, seed: Long, options: MusicOptions, replay: Boolean) {
        val s = store.settings.value
        pausedForBackground = null
        release?.cancel(); release = null
        val cur = _state.value
        val out = audio ?: AudioOutput(::showScale).also { audio = it }
        out.start()
        val nature = s.nature.resolve(cur?.ambience)
        out.mixer.musicVolume = s.musicVolume
        out.mixer.natureVolume = s.natureVolume
        store.rememberArrangement(options)
        out.mixer.startMusic(preset, fadeSec = if (cur != null) 5.0 else 3.0, ambience = nature, options = options, seed = seed)
        _state.value = State(preset, choice, nature, cur?.startedAt ?: System.currentTimeMillis(), null, seed, options, replay)
        if (cur == null) {
            startService()
            scheduleTimer(s.listenTimerMin)
        } else _state.value = _state.value?.copy(endsAt = timerEnd)
    }

    /** Plays the saved music when the app opens, if that is switched on and nothing else plays. */
    fun autoStart() {
        val s = store.settings.value
        if (s.musicOnOpen && _state.value == null && pausedForBackground == null) play(s.music)
    }

    /** Releases the speaker while retaining the mixer and the remaining listening time. */
    fun pauseForBackground() {
        val playing = _state.value
        if (playing == null) {
            if (pausedForBackground == null) stopNow()
            return
        }
        pausedForBackground = playing to System.currentTimeMillis()
        timer?.cancel(); timer = null; timerEnd = null
        _state.value = null
        audio?.stop()
    }

    fun resumeFromBackground() {
        val (playing, pausedAt) = pausedForBackground ?: return
        pausedForBackground = null
        val pausedMs = (System.currentTimeMillis() - pausedAt).coerceAtLeast(0)
        val end = playing.endsAt?.plus(pausedMs)
        _state.value = playing.copy(startedAt = playing.startedAt + pausedMs, endsAt = end)
        audio?.start()
        startService()
        scheduleTimerEnd(end)
    }

    private fun startService() {
        ContextCompat.startForegroundService(context, Intent(context, ListeningService::class.java))
    }

    /** Fades out over [fadeSec] and releases the audio. */
    fun stop(fadeSec: Double = 3.0) {
        if (pausedForBackground != null) {
            stopNow()
            return
        }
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
        pausedForBackground = null
        timer?.cancel(); timer = null; timerEnd = null
        release?.cancel(); release = null
        _state.value = null
        audio?.stop(); audio = null
    }

    fun setNatureVolume(v: Float) { audio?.mixer?.natureVolume = v }

    fun setAmbience(choice: Ambience) {
        val a = choice.resolve(_state.value?.ambience)
        audio?.mixer?.setAmbience(a)
        _state.value = _state.value?.copy(ambience = a)
    }

    fun setVolume(v: Float) { audio?.mixer?.musicVolume = v }

    /** A Music lab switch changed: the same music starts again under the new options, in the raga of the hour it began. */
    fun setOptions(options: MusicOptions) {
        val cur = _state.value ?: return
        val o = options.copy(mehfilVersion = cur.options.mehfilVersion, mehfil = cur.options.mehfil, arrangement = cur.options.arrangement, ground = cur.options.ground, voice = cur.options.voice,
            scale = cur.options.scale, alternateScale = cur.options.alternateScale, dayPart = options.dayPart?.let { cur.options.dayPart ?: it })
        audio?.mixer?.setOptions(o)
        _state.value = cur.copy(options = o, scaleLabel = null)
    }

    /** Minutes until the music fades out and stops; 0 for no timer. Restarts the count. */
    fun setTimer(minutes: Int) {
        store.update { it.copy(listenTimerMin = minutes) }
        if (_state.value != null) scheduleTimer(minutes)
    }

    private var timerEnd: Long? = null

    private fun scheduleTimer(minutes: Int) {
        scheduleTimerEnd(if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else null)
    }

    private fun scheduleTimerEnd(end: Long?) {
        timer?.cancel(); timer = null; timerEnd = end
        if (end != null) {
            // The last half minute is a slow fade, so the music never stops abruptly.
            timer = scope.launch { delay(end - System.currentTimeMillis() - FADE_MS); stop(fadeSec = FADE_MS / 1000.0) }
        }
        _state.value = _state.value?.copy(endsAt = end)
    }

    companion object {
        const val FADE_MS = 30_000L
    }
}

/**
 * [choice] itself, or for Shuffle a random preset other than [avoid] and those named in [skip].
 * If that leaves none, [avoid] is allowed again; if every preset is skipped, the skips are ignored.
 */
fun resolveMusic(choice: MusicPreset, avoid: MusicPreset? = null, skip: Set<String> = emptySet(), random: Random = Random, mixes: Boolean = false): MusicPreset {
    if (choice != MusicPreset.SHUFFLE) return choice
    val pool = MusicPreset.playable + if (mixes) listOf(MusicPreset.CUSTOM) else emptyList()
    val wanted = pool.filter { it.name !in skip }.ifEmpty { MusicPreset.playable }
    return wanted.filter { it != avoid }.ifEmpty { wanted }.random(random)
}
