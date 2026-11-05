package sadhana.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import sadhana.core.model.Style
import sadhana.core.plan.Preferences
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Settings, pose preferences and practice history, persisted on the device. */
class Store(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val sp = context.getSharedPreferences("sadhana", Context.MODE_PRIVATE)
    private val historyFile = File(context.filesDir, "history.json")

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _prefs = MutableStateFlow(Preferences(
        excluded = sp.getStringSet("excluded", emptySet())!!.toSet(),
        favorites = sp.getStringSet("favorites", emptySet())!!.toSet(),
    ))
    val prefs: StateFlow<Preferences> = _prefs.asStateFlow()

    private val _history = MutableStateFlow(loadHistory())
    val history: StateFlow<List<SessionRecord>> = _history.asStateFlow()

    private fun load(): Settings = sp.getString("settings", null)?.let {
        runCatching { json.decodeFromString(Settings.serializer(), it) }.getOrNull()
    } ?: Settings()

    fun update(f: (Settings) -> Settings) {
        val s = f(_settings.value)
        _settings.value = s
        sp.edit().putString("settings", json.encodeToString(Settings.serializer(), s)).apply()
    }

    fun toggleExcluded(id: String) = savePrefs(_prefs.value.let { p ->
        p.copy(excluded = p.excluded.toggle(id), favorites = p.favorites - id)
    })

    fun toggleFavorite(id: String) = savePrefs(_prefs.value.let { p ->
        p.copy(favorites = p.favorites.toggle(id), excluded = p.excluded - id)
    })

    private fun Set<String>.toggle(id: String) = if (id in this) this - id else this + id

    private fun savePrefs(p: Preferences) {
        _prefs.value = p
        sp.edit().putStringSet("excluded", p.excluded).putStringSet("favorites", p.favorites).apply()
    }

    /** A file that fails to decode is moved aside, not overwritten by the next practice. */
    private fun loadHistory(): List<SessionRecord> {
        if (!historyFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(SessionRecord.serializer()), historyFile.readText())
        }.getOrElse {
            historyFile.renameTo(File(historyFile.parentFile, "history-unreadable-${System.currentTimeMillis()}.json"))
            emptyList()
        }
    }

    @Synchronized
    private fun saveHistory(f: (List<SessionRecord>) -> List<SessionRecord>) {
        val list = f(_history.value)
        _history.value = list
        // Written to a temporary file first, so a crash mid-write can't leave a truncated history.
        val tmp = File(historyFile.parentFile, "history.json.tmp")
        tmp.writeText(json.encodeToString(ListSerializer(SessionRecord.serializer()), list))
        if (!tmp.renameTo(historyFile)) { historyFile.delete(); tmp.renameTo(historyFile) }
    }

    fun addSession(r: SessionRecord) = saveHistory { listOf(r) + it }

    fun backup(appVersion: String): Backup = Backup.create(_settings.value, _prefs.value, _history.value, appVersion)

    /** Settings, stars and blocks are replaced by the backup's; its practices are added to the history. */
    fun restore(b: Backup) {
        update { b.settings }
        savePrefs(Preferences(excluded = b.excluded.toSet(), favorites = b.favorites.toSet() - b.excluded.toSet()))
        saveHistory { Backup.mergeHistory(it, b.history.map { r -> r.toRecord() }) }
    }

    /** Pose ids of the latest sessions of [style], newest first, for the generator's variety penalty. */
    fun recentPoseSets(style: Style, n: Int = 3): List<Set<String>> =
        _history.value.filter { it.style == style }.take(n).map { it.poseIds.toSet() }

    companion object {
        fun dayOf(epochMs: Long): LocalDate = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate()

        /** Consecutive days with practice, ending today (or yesterday, if today is still open). */
        fun streak(history: List<SessionRecord>): Int {
            val days = history.map { dayOf(it.startedAt) }.toSet()
            var d = LocalDate.now()
            if (d !in days) d = d.minusDays(1)
            var n = 0
            while (d in days) { n++; d = d.minusDays(1) }
            return n
        }
    }
}
