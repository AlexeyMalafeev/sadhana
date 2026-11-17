package sadhana.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import sadhana.app.SadhanaApp
import sadhana.app.audio.AudioOutput
import sadhana.app.data.Backup
import sadhana.app.data.MusicPiece
import sadhana.app.data.Settings
import sadhana.core.audio.Ambience
import sadhana.core.audio.MusicPreset
import sadhana.core.library.Library
import sadhana.core.library.PosePlacement
import sadhana.core.run.Chime
import sadhana.core.model.Focus
import sadhana.core.model.Style
import sadhana.core.plan.Generator
import sadhana.core.plan.SessionParams
import sadhana.core.plan.SessionPlan
import kotlin.random.Random

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val sa = app as SadhanaApp
    val store = sa.store
    val controller = sa.controller
    val listening = sa.listening

    /** Chosen fresh every time the app opens: the person picks the focus for each practice. */
    var focus by mutableStateOf<Focus?>(null)

    private val _draft = MutableStateFlow<SessionPlan?>(null)
    val draft: StateFlow<SessionPlan?> = _draft.asStateFlow()
    private var generator = Generator()

    fun updateSettings(f: (Settings) -> Settings) = store.update(f)

    fun setStyle(style: Style) {
        store.update { it.copy(style = style) }
        if (focus != null && style !in focus!!.styles) focus = null
    }

    fun params(s: Settings = store.settings.value, f: Focus = focus ?: Focus.BALANCED): SessionParams {
        val st = s.forStyle(s.style)
        return SessionParams(
            style = s.style, focus = f, poseCount = st.poseCount, holdScale = st.holdScale, restSec = st.restSec,
            savasanaSec = st.savasanaSec, sunRounds = if (s.style == Style.HATHA) s.sunRounds else 0,
            sunStepSec = s.sunStepSec, switchSec = s.switchSec, prepSec = s.prepSec, maxLevel = s.maxLevel,
        )
    }

    fun createPlan() {
        val p = params()
        generator = Generator(store.prefs.value, store.recentPoseSets(p.style), Random(System.nanoTime()),
            Library.withPlacements(store.settings.value.posePlacements))
        _draft.value = generator.generate(p)
    }

    fun replacementChoices(plan: SessionPlan, index: Int) = generator.replacements(plan, index).sortedBy { it.english }

    /** Returns false when the requested pose or a random replacement is unavailable. */
    fun swap(index: Int, poseId: String? = null): Boolean {
        val plan = _draft.value ?: return false
        val swapped = if (poseId == null) generator.replace(plan, index) else generator.replace(plan, index, poseId)
        _draft.value = swapped ?: return false
        return true
    }

    fun placePose(id: String, placement: PosePlacement?) = store.update { s ->
        val source = Library.sourceId(id)
        s.copy(posePlacements = if (placement == null) s.posePlacements - source else s.posePlacements + (source to placement))
    }

    fun remove(index: Int) {
        val plan = _draft.value ?: return
        if (plan.items.size <= 1) return
        _draft.value = plan.copy(items = plan.items.filterIndexed { i, _ -> i != index })
    }

    fun begin() {
        val plan = _draft.value ?: return
        // The music playing now carries on into the practice: the room fades out as the practice fades in.
        // A saved piece that was playing starts again as it is; anything else as a new piece of the same preset.
        val playing = listening.state.value
        listening.stop(fadeSec = 4.0)
        controller.start(plan, generator, playing?.preset, playing?.takeIf { it.replay }?.piece, playing?.options)
    }

    // ───── music: the Listening Room changes the practice's music while one runs ─────
    private val inPractice get() = controller.state.value != null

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
        listening.setAmbience(a)
        controller.setNature(a)
    }

    fun setNatureVolume(v: Float) {
        store.update { it.copy(natureVolume = v) }
        listening.setNatureVolume(v)
        controller.setNatureVolume(v)
    }

    fun setMusicVolume(v: Float) {
        store.update { it.copy(musicVolume = v) }
        listening.setVolume(v)
        controller.setMusicVolume(v)
    }

    /** Music lab: saves the switch and restarts whatever plays, in the same key, so only the tuning differs. */
    fun setPureTuning(on: Boolean) = setLab { it.copy(pureTuning = on) }

    /** Music lab: whether the music ebbs and flows, or plays as it did before. */
    fun setDynamics(on: Boolean) = setLab { it.copy(dynamics = on) }

    /** Music lab: whether the Bansuri's phrases follow the raga's rules and return, or wander as before. */
    fun setMelodies(on: Boolean) = setLab { it.copy(melodies = on) }

    /** Music lab: whether the raga-based presets play a raga of the hour, or any. */
    fun setRagaByTime(on: Boolean) = setLab { it.copy(ragaByTime = on) }

    private fun setLab(change: (Settings) -> Settings) {
        store.update(change)
        val o = store.settings.value.musicOptions()
        listening.setOptions(o)
        controller.setMusicOptions(o)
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
        val before = store.history.value.size
        store.restore(b)
        val added = store.history.value.size - before
        "Restored settings and stars; added ${practices(added)}"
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
