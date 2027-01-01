package sadhana.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import sadhana.core.audio.ChoirArrangement
import sadhana.core.audio.MusicOptions
import sadhana.core.audio.MusicPreset
import sadhana.core.model.Focus
import sadhana.core.model.Style
import sadhana.core.plan.Preferences
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.ZoneId

/** Settings, pose preferences, saved music and practice history, persisted on the device. */
class Store(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val sp = context.getSharedPreferences("sadhana", Context.MODE_PRIVATE)
    private val directory = context.filesDir
    private val historyFile get() = File(directory, sp.getString("historyFile", null) ?: "history.json")

    private val _settings = MutableStateFlow(load().currentMusicChoices())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _prefs = MutableStateFlow(Preferences(
        excluded = sp.getStringSet("excluded", emptySet())!!.toSet(),
        favorites = sp.getStringSet("favorites", emptySet())!!.toSet(),
    ))
    val prefs: StateFlow<Preferences> = _prefs.asStateFlow()

    private val _history = MutableStateFlow(loadHistory())
    val history: StateFlow<List<SessionRecord>> = _history.asStateFlow()

    private val _savedMusic = MutableStateFlow(sp.getString("savedMusic", null)?.let {
        runCatching { json.decodeFromString(ListSerializer(SavedMusic.serializer()), it) }.getOrNull()
            ?.distinctBy { saved -> saved.piece.playbackKey }
    } ?: emptyList())
    /** Pieces of music the person kept, newest first. */
    val savedMusic: StateFlow<List<SavedMusic>> = _savedMusic.asStateFlow()

    /** Keeps [piece], or lets it go if it is already kept. */
    @Synchronized
    fun toggleSavedMusic(piece: MusicPiece) = setSavedMusic(_savedMusic.value.let { list ->
        val key = piece.playbackKey
        if (list.any { it.piece.playbackKey == key }) list.filter { it.piece.playbackKey != key }
        else listOf(SavedMusic(piece, System.currentTimeMillis())) + list
    })

    private fun setSavedMusic(list: List<SavedMusic>) {
        _savedMusic.value = list
        sp.edit().putString("savedMusic", json.encodeToString(ListSerializer(SavedMusic.serializer()), list)).apply()
    }

    private fun load(): Settings = sp.getString("settings", null)?.let {
        runCatching { json.decodeFromString(Settings.serializer(), it) }.getOrNull()
    } ?: Settings()

    /** Remember the last arrangement across stops, other presets, practices and app restarts. */
    fun newMusicOptions(choice: MusicPreset, preset: MusicPreset): MusicOptions {
        val last = sp.getString("lastChoir", null)
        return settings.value.newMusicOptions(choice, preset, ChoirArrangement.entries.find { it.name == last }, sp.getString("lastMehfil", null))
    }

    fun rememberArrangement(options: MusicOptions) {
        options.mehfil?.let { sp.edit().putString("lastMehfil", it.name).apply() }
        options.arrangement?.let { sp.edit().putString("lastChoir", it.name).apply() }
    }

    @Synchronized
    fun update(f: (Settings) -> Settings) {
        val s = f(_settings.value)
        _settings.value = s
        sp.edit().putString("settings", json.encodeToString(Settings.serializer(), s)).apply()
    }

    @Synchronized
    fun toggleExcluded(id: String) = savePrefs(_prefs.value.let { p ->
        p.copy(excluded = p.excluded.toggle(id), favorites = p.favorites - id)
    })

    @Synchronized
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
        writeHistory(historyFile, list)
        _history.value = list
    }

    private fun writeHistory(destination: File, list: List<SessionRecord>) {
        val tmp = File(directory, "history.json.tmp")
        try {
            val bytes = json.encodeToString(ListSerializer(SessionRecord.serializer()), list).toByteArray()
            tmp.outputStream().use { it.write(bytes); it.fd.sync() }
            java.nio.file.Files.move(tmp.toPath(), destination.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } finally {
            tmp.delete()
        }
    }

    fun addSession(r: SessionRecord) = saveHistory { (it + r).sortedByDescending { record -> record.startedAt } }

    fun addManualSession(date: LocalDate, style: Style, minutes: Int) {
        require(date <= practiceDay() && minutes in 1..1440)
        saveHistory { history ->
            // Keep the chosen day in startedAt as well, for backups read by older versions.
            val now = ZonedDateTime.now()
            val start = date.atTime(now.toLocalTime()).atZone(now.zone).toInstant().toEpochMilli()
            val used = history.mapTo(HashSet()) { it.startedAt }
            val timestamp = generateSequence(start) { it + 1 }.first { it !in used }
            val record = SessionRecord(timestamp, style, Focus.BALANCED, minutes * 60, emptyList(), finished = true,
                manualDate = date.toString())
            (history + record).sortedByDescending { it.startedAt }
        }
    }

    @Synchronized
    fun backup(appVersion: String): Backup = Backup.create(_settings.value, _prefs.value, _history.value, appVersion, savedMusic = _savedMusic.value)

    /** Settings, stars and blocks are replaced by the backup's; its practices and saved music are added. */
    @Synchronized
    fun restore(b: Backup): Int {
        val previous = historyFile
        val destination = File(directory, if (previous.name == "history.json") "history-restored.json" else "history.json")
        val history = Backup.mergeHistory(_history.value, b.history.map { it.toRecord() })
        val excluded = b.excluded.toSet()
        val prefs = Preferences(excluded = excluded, favorites = b.favorites.toSet() - excluded)
        val saved = Backup.mergeSavedMusic(_savedMusic.value, b.savedMusic)
        fun edit(settings: Settings, poses: Preferences, music: List<SavedMusic>, file: File) = sp.edit()
            .putString("settings", json.encodeToString(Settings.serializer(), settings))
            .putStringSet("favorites", poses.favorites).putStringSet("excluded", poses.excluded)
            .putString("savedMusic", json.encodeToString(ListSerializer(SavedMusic.serializer()), music))
            .putString("historyFile", file.name)

        // Publish the new history pointer and all four preference values in one disk commit.
        val settings = b.settings.currentMusicChoices()
        val change = edit(settings, prefs, saved, destination)
        writeHistory(destination, history)
        if (!change.commit()) {
            // SharedPreferences changes its in-memory map even when the disk commit fails.
            edit(_settings.value, _prefs.value, _savedMusic.value, previous).commit()
            throw java.io.IOException("Could not write preferences.")
        }
        val added = history.size - _history.value.size
        _settings.value = settings
        _prefs.value = prefs
        _savedMusic.value = saved
        _history.value = history
        previous.delete()
        return added
    }

    /** Pose ids of the latest sessions of [style], newest first, for the generator's variety penalty. */
    fun recentPoseSets(style: Style, n: Int = 3): List<Set<String>> =
        _history.value.filter { it.style == style && it.manualDate == null && !it.freePractice }.take(n).map { it.poseIds.toSet() }

    companion object {
        fun practiceDay(time: ZonedDateTime = ZonedDateTime.now()): LocalDate =
            if (time.hour < 3) time.toLocalDate().minusDays(1) else time.toLocalDate()

        fun dayOf(record: SessionRecord): LocalDate =
            record.manualDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: practiceDay(Instant.ofEpochMilli(record.startedAt).atZone(ZoneId.systemDefault()))

        /** Consecutive days with practice, ending today (or yesterday, if today is still open). */
        fun streak(history: List<SessionRecord>, today: LocalDate = practiceDay()): Int {
            val days = history.map { dayOf(it) }.toSet()
            var d = today
            if (d !in days) d = d.minusDays(1)
            var n = 0
            while (d in days) { n++; d = d.minusDays(1) }
            return n
        }
    }
}
