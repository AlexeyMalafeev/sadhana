package sadhana.app.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import sadhana.app.SadhanaApp
import sadhana.app.audio.AudioOutput
import sadhana.app.data.Backup
import sadhana.app.data.MusicPiece
import sadhana.app.data.Settings
import sadhana.core.audio.Ambience
import sadhana.core.audio.MusicOptions
import sadhana.core.audio.MusicPreset
import sadhana.core.library.Library
import sadhana.core.library.PosePlacement
import sadhana.core.model.Focus
import sadhana.core.model.Style
import sadhana.core.plan.Generator
import sadhana.core.plan.PlanItem
import sadhana.core.plan.SessionParams
import sadhana.core.plan.SessionPlan
import sadhana.core.run.Chime
import sadhana.core.run.Phase

class MainViewModel(app: Application, private val savedState: SavedStateHandle) : AndroidViewModel(app) {
    private val sa = app as SadhanaApp
    val store = sa.store
    val controller = sa.controller
    val listening = sa.listening

    /** Starts at Full body, or at the focus of a draft restored by Android. */
    private var chosenFocus by mutableStateOf(Focus.BALANCED)
    var focus: Focus
        get() = chosenFocus.takeIf { store.settings.value.style in it.styles } ?: Focus.BALANCED
        set(value) { chosenFocus = value }

    private val _draft = MutableStateFlow(savedState.get<String>("draft")?.let {
        runCatching { Json.decodeFromString(SessionPlan.serializer(), it) }.getOrNull()
    })
    private fun saveDraft(plan: SessionPlan) {
        savedState["draft"] = Json.encodeToString(SessionPlan.serializer(), plan)
        _draft.value = plan
    }
    val draft: StateFlow<SessionPlan?> = _draft.asStateFlow()
    init { _draft.value?.let { focus = it.params.focus } }

    private fun generator(planStyle: Style): Generator {
        val settings = store.settings.value
        return Generator(store.prefs.value, store.recentPoseSets(planStyle),
            Random(System.nanoTime()), settings.poseLibrary(), settings.learnedPoses)
    }

    fun refreshBlocked(): String? {
        var plan = _draft.value ?: return null
        val excluded = store.prefs.value.excluded + (Library.optInPoses - store.settings.value.learnedPoses)
        val gen = generator(plan.params.style)
        val changes = mutableListOf<String>()
        while (true) {
            val index = plan.items.indices.firstOrNull { i ->
                val pose = (plan.items[i] as? PlanItem.Pose)?.asana ?: return@firstOrNull false
                val required = Library.preparations(pose.id)
                val prior = (plan.items.getOrNull(i - 1) as? PlanItem.Pose)?.asana
                Library.sourceId(pose.id) in excluded || (required.isNotEmpty() && prior?.let { Library.sourceId(it.id) } !in required)
            } ?: break
            val old = (plan.items[index] as PlanItem.Pose).asana
            val replacement = gen.replace(plan, index)
            if (replacement != null) {
                val next = (replacement.items[index] as PlanItem.Pose).asana
                changes += "${old.english} replaced by ${next.english}"
                plan = replacement
            } else {
                val group = plan.removalGroup(index)
                val names = group.map { (plan.items[it] as PlanItem.Pose).asana.english }
                changes += "Removed ${names.joinToString()}"
                plan = plan.copy(items = plan.items.filterIndexed { i, _ -> i !in group })
            }
        }
        if (changes.isEmpty()) return null
        saveDraft(plan)
        return changes.joinToString(". ")
    }

    fun updateSettings(f: (Settings) -> Settings) = store.update(f)

    fun setStyle(style: Style) {
        store.update { it.copy(style = style) }
        if (style !in chosenFocus.styles) focus = Focus.BALANCED
    }

    fun params(s: Settings = store.settings.value, f: Focus = chosenFocus.takeIf { s.style in it.styles } ?: Focus.BALANCED): SessionParams {
        val st = s.forStyle(s.style)
        return SessionParams(
            style = s.style, focus = f, poseCount = st.poseCount, holdScale = st.holdScale, restSec = st.restSec,
            savasanaSec = if (f == Focus.NO_MAT) s.meditationSec else st.savasanaSec,
            sunRounds = if (s.style == Style.HATHA && f != Focus.NO_MAT) s.sunRounds else 0,
            sunStepSec = s.sunStepSec, switchSec = s.switchSec, prepSec = s.prepSec, maxLevel = s.maxLevel, manualYinSides = s.manualYinSides,
        )
    }

    fun standingLimit() = generator(Style.HATHA).standingCount(params()).coerceAtMost(Style.HATHA.maxPoses)

    fun beginFree() {
        val s = store.settings.value
        val p = SessionParams(s.style, Focus.BALANCED, 0, 1.0, 0, 0, prepSec = 0,
            freeSec = s.freeMinutes.coerceIn(1, 120) * 60)
        start(SessionPlan(p, p.focus, emptyList()))
    }

    fun createPlan() {
        val p = params()
        saveDraft(generator(p.style).generate(p))
    }

    fun replacementChoices(plan: SessionPlan, index: Int) = generator(plan.params.style).replacements(plan, index).sortedBy { it.english }

    /** Returns false when the requested pose or a random replacement is unavailable. */
    fun swap(index: Int, poseId: String? = null): Boolean {
        val plan = _draft.value ?: return false
        val generator = generator(plan.params.style)
        val swapped = if (poseId == null) generator.replace(plan, index) else generator.replace(plan, index, poseId)
        saveDraft(swapped ?: return false)
        return true
    }

    fun placePose(id: String, placement: PosePlacement?) = store.update { s ->
        val source = Library.sourceId(id)
        if (placement == null) s.copy(posePlacements = s.posePlacements - source, transferHoldSec = s.transferHoldSec - source)
        else s.copy(posePlacements = s.posePlacements + (source to placement))
    }

    fun setTransferHold(sourceId: String, seconds: Int?) = store.update { s ->
        val source = Library[sourceId] ?: return@update s
        if (sourceId !in s.posePlacements || (seconds != null && !Library.isValidTransferHold(source.style.other, seconds))) return@update s
        s.copy(transferHoldSec = if (seconds == null) s.transferHoldSec - sourceId else s.transferHoldSec + (sourceId to seconds))
    }

    fun addPose(): Boolean {
        val plan = _draft.value ?: return false
        saveDraft(generator(plan.params.style).addPose(plan) ?: return false)
        return true
    }

    fun remove(index: Int) {
        val plan = _draft.value ?: return
        val group = plan.removalGroup(index)
        if (group.count() == plan.items.size && plan.params.savasanaSec == 0) return
        saveDraft(plan.copy(items = plan.items.filterIndexed { i, _ -> i !in group }))
    }

    fun begin(): Boolean {
        refreshBlocked()
        val plan = _draft.value ?: return false
        if (plan.items.isEmpty() && plan.params.savasanaSec == 0) return false
        start(plan)
        return true
    }

    private fun start(plan: SessionPlan) {
        // The music playing now carries on into the practice: the room fades out as the practice fades in.
        // A saved piece that was playing starts again as it is; anything else as a new piece of the same preset.
        val playing = listening.state.value
        listening.stop(fadeSec = 4.0)
        controller.start(plan, generator(plan.params.style), playing?.preset, playing?.takeIf { it.replay }?.piece, playing?.options)
    }

    // ───── music: the Listening Room changes the practice's music while one runs ─────
    private val inPractice get() = controller.state.value?.phase?.let { it != Phase.DONE } == true

    fun chooseMusic(p: MusicPreset) {
        store.update { it.copy(music = p) }
        if (inPractice) controller.setMusic(p) else listening.play(p)
    }

    /** Plays a piece from history or the Saved list again, without changing the saved choice. */
    fun playAgain(piece: MusicPiece) {
        if (inPractice) controller.setMusic(piece) else listening.play(piece)
    }

    fun setMix(ground: sadhana.core.audio.Ground, voice: sadhana.core.audio.MixVoice) {
        store.update { it.copy(mixGround = ground, mixVoice = voice) }
        chooseMusic(MusicPreset.CUSTOM)
    }

    fun setShuffleSkip(p: MusicPreset, skip: Boolean) =
        store.update { it.copy(shuffleSkip = if (skip) it.shuffleSkip + p.name else it.shuffleSkip - p.name) }

    fun setNature(a: Ambience) {
        store.update { it.copy(nature = a) }
        if (inPractice) controller.setNature(a) else listening.setAmbience(a)
    }

    fun setNatureVolume(v: Float) {
        store.update { it.copy(natureVolume = v) }
        if (inPractice) controller.setNatureVolume(v) else listening.setNatureVolume(v)
    }

    fun setMusicVolume(v: Float) {
        store.update { it.copy(musicVolume = v) }
        if (inPractice) controller.setMusicVolume(v) else listening.setVolume(v)
    }

    /** Music lab: saves the switch and restarts whatever plays, in the same key, so only the tuning differs. */
    fun setPureTuning(on: Boolean) = setLab { it.copy(pureTuning = on) }

    /** Music lab: whether the music ebbs and flows, or plays as it did before. */
    fun setDynamics(on: Boolean) = setLab { it.copy(dynamics = on) }

    /** Music lab: whether the Bansuri's phrases follow the raga's rules and return, or wander as before. */
    fun setMelodies(on: Boolean) = setLab { it.copy(melodies = on) }

    /** Music lab: whether the raga-based presets play a raga of the hour, or any. */
    fun setRagaByTime(on: Boolean) = setLab { it.copy(ragaByTime = on) }

    fun setMehfilPercussion(on: Boolean) {
        store.update { it.copy(mehfilPercussion = on) }
        if (inPractice) {
            val current = controller.music.value ?: return
            if (current.preset == MusicPreset.MEHFIL) controller.setMusicOptions(current.options.copy(mehfilPercussion = on))
        } else {
            val current = listening.state.value ?: return
            if (current.preset == MusicPreset.MEHFIL) listening.setOptions(current.options.copy(mehfilPercussion = on))
        }
    }

    fun setTabla(on: Boolean) {
        store.update { it.copy(tabla = on) }
        // Solo Bansuri and other presets without tabla continue uninterrupted.
        fun change(o: MusicOptions) = o.copy(tabla = on, meteredFlute = true)
        if (inPractice) {
            val current = controller.music.value ?: return
            if (current.preset in MusicPreset.withTabla) controller.setMusicOptions(change(current.options))
        } else {
            val current = listening.state.value ?: return
            if (current.preset in MusicPreset.withTabla) listening.setOptions(change(current.options))
        }
    }

    private fun setLab(change: (Settings) -> Settings) {
        store.update(change)
        val o = store.settings.value.musicOptions()
        fun keepArrangement(current: MusicOptions) = o.copy(tabla = current.tabla, meteredFlute = current.meteredFlute,
            courtyardSpeed = current.courtyardSpeed, melodyEcho = current.melodyEcho, legacyInstruments = current.legacyInstruments, mehfilPercussion = current.mehfilPercussion)
        if (inPractice) controller.music.value?.let { controller.setMusicOptions(keepArrangement(it.options)) }
        else listening.state.value?.let { listening.setOptions(keepArrangement(it.options)) }
    }

    // ───── backup and restore ─────
    private val appVersion: String = runCatching {
        app.packageManager.getPackageInfo(app.packageName, 0).versionName
    }.getOrNull() ?: "?"

    /** Returns a message for the person. */
    suspend fun exportBackup(uri: Uri): String = withContext(Dispatchers.IO) {
        runCatching {
            val b = store.backup(appVersion)
            val out = getApplication<Application>().contentResolver.openOutputStream(uri, "wt") ?: error("no stream")
            out.use { it.write(Backup.encode(b).toByteArray()) }
            "Backed up ${practices(b.history.size)}"
        }.getOrElse { "Couldn't save the backup: ${it.message ?: it.javaClass.simpleName}" }
    }

    /** Reads a backup without applying it; the failure's message is fit to show. */
    suspend fun readBackup(uri: Uri): Result<Backup> = withContext(Dispatchers.IO) {
        runCatching {
            val text = getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
                ?: throw Backup.Invalid("Couldn't open the file.")
            Backup.decode(text)
        }.recoverCatching { throw if (it is Backup.Invalid) it else Backup.Invalid("Couldn't read the file.") }
    }

    /** Returns a message for the person. */
    suspend fun restoreBackup(b: Backup): String = withContext(Dispatchers.IO) {
        try {
            val added = store.restore(b)
            "Restored settings and stars; added ${practices(added)}"
        } catch (e: java.io.IOException) {
            "Couldn't restore the backup. Your previous data is intact. ${e.localizedMessage}"
        }
    }

    // ───── chime previews on the settings screen ─────
    private var previewAudio: AudioOutput? = null
    private var previewStop: Job? = null

    /** Plays over any Listening Room music; never during a practice. Releases the audio after 12 s (the gong: 20 s). */
    fun previewChime(c: Chime = Chime.START) {
        if (controller.state.value != null) return
        val out = previewAudio ?: AudioOutput().also { previewAudio = it; it.mixer.musicEnabled = false; it.start() }
        out.mixer.chimeVolume = store.settings.value.chimeVolume
        out.mixer.chime(c)
        previewStop?.cancel()
        previewStop = viewModelScope.launch { delay(if (c == Chime.GONG) 20_000 else 12_000); stopPreview() }
    }

    fun stopPreview() {
        previewStop?.cancel()
        previewAudio?.stop()
        previewAudio = null
    }

    private fun practices(n: Int) = if (n == 1) "1 practice" else "$n practices"

    override fun onCleared() { stopPreview() }
}
