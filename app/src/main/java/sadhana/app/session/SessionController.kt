package sadhana.app.session

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import sadhana.app.audio.AudioOutput
import sadhana.app.data.SessionRecord
import sadhana.app.data.Store
import sadhana.app.listen.resolveMusic
import sadhana.app.voice.Speaker
import sadhana.core.audio.Ambience
import sadhana.core.audio.MusicOptions
import sadhana.core.audio.MusicPreset
import sadhana.core.plan.Generator
import sadhana.core.plan.PlanItem
import sadhana.core.plan.SessionPlan
import sadhana.core.run.Chime
import sadhana.core.run.Cue
import sadhana.core.run.RunnerState
import sadhana.core.run.SessionRunner

/**
 * Runs the practice: the clock, the audio and the voice. Lives as long as the app process; the
 * [SessionService] keeps the process in the foreground while a session runs.
 */
class SessionController(private val context: Context, private val store: Store, val speaker: Speaker) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private var runner: SessionRunner? = null
    private var generator: Generator? = null
    private var audio: AudioOutput? = null
    private var ticker: Job? = null
    private var startedAt = 0L
    private var recorded = false

    private val _state = MutableStateFlow<RunnerState?>(null)
    /** Null when no session is running. */
    val state: StateFlow<RunnerState?> = _state.asStateFlow()

    private val _musicOn = MutableStateFlow(true)
    val musicOn: StateFlow<Boolean> = _musicOn.asStateFlow()

    data class Music(val preset: MusicPreset, val choice: MusicPreset, val ambience: Ambience)
    private val _music = MutableStateFlow<Music?>(null)
    /** What the practice plays; null when no practice runs. */
    val music: StateFlow<Music?> = _music.asStateFlow()

    /** The record of the session that just ended, for the summary screen. */
    private val _lastRecord = MutableStateFlow<SessionRecord?>(null)
    val lastRecord: StateFlow<SessionRecord?> = _lastRecord.asStateFlow()

    init {
        speaker.onSpeaking = { audio?.mixer?.ducked = it }
    }

    /** [preset]: the Listening Room's music, carried on into the practice; otherwise the saved choice. */
    fun start(plan: SessionPlan, gen: Generator, preset: MusicPreset? = null) {
        stopNow(save = false)
        val s = store.settings.value
        speaker.setRate(s.speechRate)
        val music = preset ?: resolveMusic(s.music)
        val out = AudioOutput().also { audio = it }
        out.mixer.apply {
            musicVolume = s.musicVolume
            chimeVolume = s.chimeVolume
            musicEnabled = s.musicOn
            startMusic(music, ambience = s.nature, options = s.musicOptions())
        }
        out.start()
        _musicOn.value = s.musicOn
        _music.value = Music(music, s.music, s.nature)
        generator = gen
        startedAt = System.currentTimeMillis()
        recorded = false
        _lastRecord.value = null
        val r = SessionRunner(plan, s.spokenNames, s.voiceOn) { cue -> onCue(cue) }
        synchronized(lock) { runner = r; r.start() }
        publish()
        ContextCompat.startForegroundService(context, Intent(context, SessionService::class.java).setAction(SessionService.ACTION_START))
        ticker = scope.launch {
            var last = SystemClock.elapsedRealtime()
            while (isActive) {
                delay(100)
                val now = SystemClock.elapsedRealtime()
                val done = synchronized(lock) { runner?.let { it.advance(now - last); it.isDone } ?: true }
                last = now
                publish()
                if (done) { finish(); break }
            }
        }
    }

    private fun onCue(cue: Cue) {
        val s = store.settings.value
        when (cue) {
            is Cue.Sound -> if (s.chimesOn || cue.chime == Chime.FINISH) audio?.mixer?.chime(cue.chime)
            is Cue.Say -> speaker.say(cue.text)
        }
    }

    private fun publish() {
        _state.value = synchronized(lock) { runner?.state }
    }

    fun togglePause() { synchronized(lock) { runner?.togglePause() }; publish() }

    fun skip() { synchronized(lock) { runner?.skip() }; publish() }

    /** Swaps the current (or upcoming) pose for a similar random one. Returns false if none fits. */
    fun replace(): Boolean {
        val ok = synchronized(lock) {
            val r = runner ?: return false
            val i = r.replaceableIndex() ?: return false
            val newPlan = generator?.replace(r.plan, i) ?: return false
            r.applyReplacement(newPlan)
            true
        }
        publish()
        return ok
    }

    fun setMusicOn(on: Boolean) {
        _musicOn.value = on
        audio?.mixer?.musicEnabled = on
    }

    /** Crossfades to [choice] (Shuffle picks another preset) and turns the music on. */
    fun setMusic(choice: MusicPreset) {
        val cur = _music.value ?: return
        val p = resolveMusic(choice, avoid = cur.preset)
        audio?.mixer?.startMusic(p, fadeSec = 5.0, ambience = cur.ambience, options = store.settings.value.musicOptions())
        _music.value = cur.copy(preset = p, choice = choice)
        setMusicOn(true)
    }

    fun setNature(a: Ambience) {
        audio?.mixer?.setAmbience(a)
        _music.value = _music.value?.copy(ambience = a)
    }

    fun setMusicVolume(v: Float) { audio?.mixer?.musicVolume = v }

    /** A Music lab switch changed: the practice's music starts again under the new options. */
    fun setMusicOptions(o: MusicOptions) { audio?.mixer?.setOptions(o) }

    /** Ends the session early from the UI. */
    fun stop() = stopNow(save = true)

    private fun finish() {
        record(finished = true)
        // Let the final bowls ring out, then fade the music and release the audio.
        scope.launch {
            delay(4000)
            audio?.mixer?.stopMusic(fadeSec = 8.0)
            delay(9000)
            if (runner?.isDone == true) teardown()
        }
    }

    private fun stopNow(save: Boolean) {
        if (runner == null) return
        if (save) record(finished = false)
        speaker.stop()
        teardown()
    }

    private fun teardown() {
        ticker?.cancel()
        ticker = null
        audio?.stop()
        audio = null
        synchronized(lock) { runner = null }
        _music.value = null
        _state.value = null
        context.stopService(Intent(context, SessionService::class.java))
    }

    private fun record(finished: Boolean) {
        if (recorded) return
        val r = synchronized(lock) { runner } ?: return
        recorded = true
        val plan = r.plan
        val ids = r.completed.mapNotNull { (plan.items.getOrNull(it) as? PlanItem.Pose)?.asana?.id }
        val elapsed = (r.state.elapsedMs / 1000).toInt()
        val rec = SessionRecord(startedAt, plan.params.style, plan.focus, elapsed, ids, finished, sunRounds = r.sunRoundsDone)
        _lastRecord.value = rec
        if (ids.isNotEmpty() || elapsed >= 60) store.addSession(rec)
    }
}
