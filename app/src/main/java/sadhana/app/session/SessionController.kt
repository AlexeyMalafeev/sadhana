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
import sadhana.app.data.MusicPiece
import sadhana.app.data.SessionRecord
import sadhana.app.data.Store
import sadhana.app.listen.resolveMusic
import sadhana.app.voice.Speaker
import sadhana.core.audio.Ambience
import sadhana.core.audio.MusicOptions
import sadhana.core.audio.MusicPreset
import sadhana.core.plan.Generator
import sadhana.core.plan.SessionPlan
import sadhana.core.run.Chime
import sadhana.core.run.Cue
import sadhana.core.run.Phase
import sadhana.core.run.RunnerState
import sadhana.core.run.SpokenInstructions
import sadhana.core.run.SessionRunner
import sadhana.core.run.practiceEnergy
import kotlin.random.Random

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

    data class Music(
        val preset: MusicPreset, val choice: MusicPreset, val ambience: Ambience,
        val seed: Long, val options: MusicOptions, val replay: Boolean = false,
        val scaleLabel: String? = null,
    ) {
        val piece get() = MusicPiece(preset, seed, options)
    }
    private val _music = MutableStateFlow<Music?>(null)
    /** What the practice plays; null when no practice runs. */
    val music: StateFlow<Music?> = _music.asStateFlow()

    /** The record of the session that just ended, for the summary screen. */
    private val _lastRecord = MutableStateFlow<SessionRecord?>(null)
    val lastRecord: StateFlow<SessionRecord?> = _lastRecord.asStateFlow()

    private fun showScale(preset: MusicPreset, seed: Long, options: MusicOptions, label: String) {
        val cur = _music.value
        if (cur != null && cur.preset == preset && cur.seed == seed && cur.options == options)
            _music.value = cur.copy(scaleLabel = label)
    }

    init {
        speaker.onSpeaking = { audio?.mixer?.ducked = it }
    }

    /**
     * [preset]: the Listening Room's music, carried on into the practice as a new piece; otherwise
     * the saved choice. [replay]: a saved piece that was playing there, which starts again as it is.
     */
    @Synchronized
    fun start(plan: SessionPlan, gen: Generator, preset: MusicPreset? = null, replay: MusicPiece? = null, carriedOptions: MusicOptions? = null) {
        stopNow(save = false)
        val s = store.settings.value
        speaker.setRate(s.speechRate)
        val again = replay?.takeIf { it.presetOrNull() != null }
        val music = again?.presetOrNull() ?: preset ?: resolveMusic(s.music, skip = s.shuffleSkip, mixes = s.shuffleMixes)
        val seed = again?.seed ?: Random.nextLong()
        // A fresh shuffled ensemble changes arrangement, including when a practice starts.
        val options = again?.options() ?: carriedOptions?.takeUnless { music == MusicPreset.ENSEMBLE || music == MusicPreset.MEHFIL }
            ?: store.newMusicOptions(s.music, music)
        store.rememberArrangement(options)
        val nature = s.nature.resolve(null)
        val out = AudioOutput(::showScale).also { audio = it }
        out.mixer.apply {
            musicVolume = s.musicVolume
            natureVolume = s.natureVolume
            chimeVolume = s.chimeVolume
            musicEnabled = s.musicOn && !musicPausedForBackground
            energy = 0.2f
            startMusic(music, ambience = nature, options = options, seed = seed)
        }
        out.start()
        _musicOn.value = s.musicOn
        _music.value = Music(music, if (again != null) music else s.music, nature, seed, options, replay = again != null)
        generator = gen
        startedAt = System.currentTimeMillis()
        recorded = false
        endedWithGong = false
        _lastRecord.value = null
        val r = SessionRunner(plan, s.spokenNames, s.voiceOn, gong = s.savasanaGong,
            instructions = s.spokenInstructions, speechRate = s.speechRate, voiceIdle = speaker::isIdle, onCue = ::onCue)
        synchronized(lock) { runner = r; r.start() }
        publish()
        ContextCompat.startForegroundService(context, Intent(context, SessionService::class.java).setAction(SessionService.ACTION_START))
        ticker = scope.launch {
            var last = SystemClock.elapsedRealtime()
            while (isActive) {
                delay(100)
                val now = SystemClock.elapsedRealtime()
                val done = synchronized(this@SessionController) {
                    if (runner !== r) return@launch
                    synchronized(lock) { r.advance(now - last) }
                    last = now
                    publish()
                    r.isDone.also { if (it) finish(out) }
                }
                if (done) break
            }
        }
    }

    private fun onCue(cue: Cue) {
        val s = store.settings.value
        when (cue) {
            is Cue.Sound -> if (s.chimesOn || cue.chime == Chime.FINISH || cue.chime == Chime.GONG) audio?.mixer?.chime(cue.chime)
            Cue.StopSpeech -> speaker.stop()
            is Cue.Say -> speaker.say(cue.text)
        }
        if (cue == Cue.Sound(Chime.GONG)) endedWithGong = true
    }

    private fun publish() {
        val st = synchronized(lock) { runner?.state }
        _state.value = st
        if (st != null) audio?.mixer?.apply {
            energy = practiceEnergy(st)
            restTabla = st.phase == Phase.PREPARE || st.phase == Phase.SAVASANA || energy == 0f
        }
    }

    fun setVoice(on: Boolean, instructions: SpokenInstructions) {
        synchronized(lock) { runner?.setVoice(on, instructions) }
        store.update { it.copy(voiceOn = on, spokenInstructions = instructions) }
    }

    fun togglePause() { synchronized(lock) { runner?.togglePause() }; publish() }

    fun pause() {
        synchronized(lock) {
            runner?.let { if (!it.state.paused) it.togglePause() }
        }
        publish()
    }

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

    private var musicPausedForBackground = false

    fun setMusicPausedForBackground(paused: Boolean) {
        musicPausedForBackground = paused
        audio?.mixer?.musicEnabled = _musicOn.value && !paused
    }

    fun setMusicOn(on: Boolean) {
        _musicOn.value = on
        audio?.mixer?.musicEnabled = on && !musicPausedForBackground
    }

    /** Crossfades to [choice] (Shuffle picks another preset) and turns the music on. */
    fun setMusic(choice: MusicPreset) {
        val cur = _music.value ?: return
        val s = store.settings.value
        val preset = resolveMusic(choice, avoid = cur.preset, skip = s.shuffleSkip, mixes = s.shuffleMixes)
        change(cur.copy(preset = preset, choice = choice, seed = Random.nextLong(),
            options = store.newMusicOptions(choice, preset), replay = false))
    }

    /** Crossfades to [piece], played again as it was heard. False if its preset no longer exists or no practice runs. */
    fun setMusic(piece: MusicPiece): Boolean {
        val cur = _music.value ?: return false
        val p = piece.presetOrNull() ?: return false
        change(cur.copy(preset = p, choice = p, seed = piece.seed, options = piece.options(), replay = true))
        return true
    }

    private fun change(next: Music) {
        val m = next.copy(scaleLabel = null, ambience = store.settings.value.nature.resolve(next.ambience))
        store.rememberArrangement(m.options)
        audio?.mixer?.startMusic(m.preset, fadeSec = 5.0, ambience = m.ambience, options = m.options, seed = m.seed)
        _music.value = m
        setMusicOn(true)
    }

    fun setNatureVolume(v: Float) { audio?.mixer?.natureVolume = v }

    fun setNature(choice: Ambience) {
        val a = choice.resolve(_music.value?.ambience)
        audio?.mixer?.setAmbience(a)
        _music.value = _music.value?.copy(ambience = a)
    }

    fun setMusicVolume(v: Float) { audio?.mixer?.musicVolume = v }

    /** A Music lab switch changed: the practice's music starts again under the new options. */
    fun setMusicOptions(options: MusicOptions) {
        val cur = _music.value ?: return
        // The piece keeps the raga of the hour it began.
        val o = options.copy(mehfilVersion = cur.options.mehfilVersion, mehfil = cur.options.mehfil, arrangement = cur.options.arrangement, ground = cur.options.ground, voice = cur.options.voice,
            scale = cur.options.scale, alternateScale = cur.options.alternateScale, dayPart = options.dayPart?.let { cur.options.dayPart ?: it })
        audio?.mixer?.setOptions(o)
        _music.value = cur.copy(options = o, scaleLabel = null)
    }

    /** Ends the session early from the UI. */
    fun stop() = stopNow(save = true)

    /** The gong rings for about 18 s, the three bowls for less: how long the audio stays after the end. */
    private var endedWithGong = false

    private fun finish(out: AudioOutput) {
        record(finished = true)
        // Let the final bowls or the gong ring out, then fade the music and release the audio.
        val ringOutMs = if (endedWithGong) 15000L else 9000L
        scope.launch {
            delay(4000)
            out.mixer.stopMusic(fadeSec = 8.0)
            delay(ringOutMs)
            synchronized(this@SessionController) { if (audio === out) teardown() }
        }
    }

    @Synchronized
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
        val rec = synchronized(lock) {
            val r = runner ?: return
            val plan = r.plan
            val (ids, holds) = r.completedPoses.unzip()
            val elapsed = (r.state.elapsedMs / 1000).toInt()
            SessionRecord(startedAt, plan.params.style, plan.focus, elapsed, ids, finished, sunRounds = r.sunRoundsDone,
                music = _music.value?.takeIf { _musicOn.value }?.piece, savasanaOnly = !plan.free && plan.items.isEmpty(),
                freePractice = plan.free, poseHolds = holds)
        }
        recorded = true
        _lastRecord.value = rec
        if ((rec.freePractice && rec.durationSec > 0) || rec.poseCount > 0 || rec.sunRounds > 0 || rec.durationSec >= 60) store.addSession(rec)
    }
}
