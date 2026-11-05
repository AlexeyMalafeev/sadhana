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
import sadhana.app.data.Settings
import sadhana.core.audio.Ambience
import sadhana.core.audio.MusicPreset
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
        generator = Generator(store.prefs.value, store.recentPoseSets(p.style), Random(System.nanoTime()))
        _draft.value = generator.generate(p)
    }

    /** Returns false when no similar pose is available. */
    fun swap(index: Int): Boolean {
        val plan = _draft.value ?: return false
        val swapped = generator.replace(plan, index) ?: return false
        _draft.value = swapped
        return true
    }

    fun remove(index: Int) {
        val plan = _draft.value ?: return
        if (plan.items.size <= 1) return
        _draft.value = plan.copy(items = plan.items.filterIndexed { i, _ -> i != index })
    }

    fun begin() {
        val plan = _draft.value ?: return
        listening.stopNow()
        controller.start(plan, generator)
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

    // ───── previews on the settings screen ─────
    private var previewAudio: AudioOutput? = null
    private var previewStop: Job? = null
    var previewing by mutableStateOf<MusicPreset?>(null)
        private set

    private fun previewOutput(): AudioOutput? {
        if (controller.state.value != null) return null // never during a practice
        listening.stopNow()
        return previewAudio ?: AudioOutput().also { previewAudio = it; it.mixer.musicEnabled = false; it.start() }
    }

    fun previewMusic(preset: MusicPreset?) {
        val out = previewOutput() ?: return
        previewing = preset
        previewStop?.cancel()
        if (preset == null) { stopPreview(); return }
        out.mixer.musicVolume = store.settings.value.musicVolume
        out.mixer.musicEnabled = true
        out.mixer.startMusic(preset, fadeSec = 2.0, ambience = store.settings.value.ambience)
    }

    /** Plays the new ambience under the preset being previewed, if any. */
    fun setAmbience(a: Ambience) {
        store.update { it.copy(ambience = a) }
        if (previewing != null) previewAudio?.mixer?.setAmbience(a)
    }

    fun previewChime(c: Chime = Chime.START) {
        val out = previewOutput() ?: return
        out.mixer.chimeVolume = store.settings.value.chimeVolume
        out.mixer.chime(c)
        if (previewing == null) {
            previewStop?.cancel()
            previewStop = viewModelScope.launch { delay(12_000); if (previewing == null) stopPreview() }
        }
    }

    fun setPreviewVolume(music: Float? = null) { music?.let { previewAudio?.mixer?.musicVolume = it } }

    fun stopPreview() {
        previewing = null
        previewAudio?.stop()
        previewAudio = null
    }

    private fun practices(n: Int) = if (n == 1) "1 practice" else "$n practices"

    override fun onCleared() { stopPreview() }
}
