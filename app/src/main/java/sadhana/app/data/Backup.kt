package sadhana.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import sadhana.core.library.Library
import sadhana.core.model.Focus
import sadhana.core.model.Style
import sadhana.core.plan.Preferences
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * A portable copy of everything the person would miss: history, settings, stars, blocks and saved music.
 * `date` and `poseNames` are for reading the file; restoring uses `startedAt` and `poseIds`.
 */
@Serializable
data class Backup(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val exportedAt: String,
    val appVersion: String,
    val settings: Settings,
    val favorites: List<String>,
    val excluded: List<String>,
    val history: List<BackupSession>,
    val savedMusic: List<SavedMusic> = emptyList(),
) {
    @Serializable
    data class BackupSession(
        val date: String,
        val startedAt: Long,
        val style: Style,
        val focus: Focus,
        val durationSec: Int,
        val finished: Boolean,
        val sunRounds: Int = 0,
        val savasanaOnly: Boolean = false,
        val poseIds: List<String>,
        val poseNames: List<String> = emptyList(),
        val music: MusicPiece? = null,
        val manualDate: String? = null,
        val freePractice: Boolean = false,
        val poseHolds: List<Int> = emptyList(),
    ) {
        fun toRecord() = SessionRecord(startedAt, style, focus, durationSec, poseIds, finished, sunRounds, music,
            manualDate, savasanaOnly, freePractice, poseHolds)
    }

    class Invalid(message: String) : Exception(message)

    companion object {
        const val FORMAT = "sadhana-backup"
        const val VERSION = 1
        private val json = Json { prettyPrint = true; encodeDefaults = true; ignoreUnknownKeys = true }
        private val readable = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

        fun create(settings: Settings, prefs: Preferences, history: List<SessionRecord>, appVersion: String,
                   now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault(),
                   savedMusic: List<SavedMusic> = emptyList()) = Backup(
            exportedAt = Instant.ofEpochMilli(now).atZone(zone).toOffsetDateTime().toString(),
            appVersion = appVersion,
            settings = settings,
            favorites = prefs.favorites.sorted(),
            excluded = prefs.excluded.sorted(),
            history = history.map { r ->
                BackupSession(
                    date = r.manualDate ?: Instant.ofEpochMilli(r.startedAt).atZone(zone).format(readable),
                    startedAt = r.startedAt, style = r.style, focus = r.focus, durationSec = r.durationSec,
                    finished = r.finished, sunRounds = r.sunRounds, savasanaOnly = r.savasanaOnly, freePractice = r.freePractice, poseIds = r.poseIds,
                    poseNames = r.poseIds.map { Library[it]?.english ?: it },
                    music = r.music, manualDate = r.manualDate, poseHolds = r.poseHolds,
                )
            },
            savedMusic = savedMusic,
        )

        fun encode(b: Backup): String = json.encodeToString(serializer(), b)

        /** Throws [Invalid] with a message fit to show the person. */
        fun decode(text: String): Backup {
            val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
                ?: throw Invalid("This file isn't a Sadhana backup.")
            if (runCatching { obj["format"]!!.jsonPrimitive.content }.getOrNull() != FORMAT)
                throw Invalid("This file isn't a Sadhana backup.")
            val v = runCatching { obj["version"]!!.jsonPrimitive.int }.getOrNull()
                ?: throw Invalid("This backup has no version number.")
            if (v > VERSION) throw Invalid("This backup comes from a newer version of Sadhana. Update the app first.")
            return runCatching { json.decodeFromJsonElement(serializer(), obj) }.getOrElse {
                throw Invalid("This backup is damaged or comes from a newer version of Sadhana.")
            }
        }

        /** Backup practices added to [current], skipping any with a start time already present; newest first. */
        fun mergeHistory(current: List<SessionRecord>, backup: List<SessionRecord>): List<SessionRecord> {
            val seen = current.mapTo(HashSet()) { it.startedAt }
            return (current + backup.filter { seen.add(it.startedAt) }).sortedByDescending { it.startedAt }
        }

        /** Saved pieces from a backup added to [current], skipping those already there; newest first. */
        fun mergeSavedMusic(current: List<SavedMusic>, backup: List<SavedMusic>): List<SavedMusic> {
            val seen = current.mapTo(HashSet()) { it.piece.playbackKey }
            return (current + backup.filter { seen.add(it.piece.playbackKey) }).sortedByDescending { it.savedAt }
        }
    }
}
