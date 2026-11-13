package sadhana.app.data

import sadhana.core.audio.MusicPreset
import sadhana.core.model.Focus
import sadhana.core.model.Style
import sadhana.core.plan.Preferences
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BackupTest {
    private val zone = ZoneId.of("Europe/London")
    private fun rec(t: Long, poses: List<String> = listOf("triangle")) =
        SessionRecord(t, Style.HATHA, Focus.BALANCED, 900, poses, finished = true, sunRounds = 2)

    @Test fun roundTrip() {
        val settings = Settings(music = MusicPreset.BOWLS, sunRounds = 3)
        val prefs = Preferences(excluded = setOf("headstand"), favorites = setOf("triangle"))
        val piece = MusicPiece("BANSURI", -42L, pureTuning = true)
        val history = listOf(rec(2_000_000_000_000).copy(music = piece), rec(1_900_000_000_000, listOf("y_butterfly", "no_such_pose")))
        val saved = listOf(SavedMusic(piece, 5), SavedMusic(MusicPiece("A_PRESET_FROM_THE_FUTURE", 1), 4))
        val text = Backup.encode(Backup.create(settings, prefs, history, "1.1.0", now = 2_000_000_100_000, zone = zone, savedMusic = saved))
        assertTrue("\"date\": \"2033-05-18 04:33\"" in text, text)
        assertTrue("\"Triangle" in text, text)
        val b = Backup.decode(text)
        assertEquals(settings, b.settings)
        assertEquals(listOf("triangle"), b.favorites)
        assertEquals(listOf("headstand"), b.excluded)
        assertEquals(history, b.history.map { it.toRecord() })
        assertEquals(saved, b.savedMusic)
    }

    @Test fun mergeSkipsDuplicatesAndSorts() {
        val merged = Backup.mergeHistory(listOf(rec(30), rec(10)), listOf(rec(20), rec(10, listOf("other"))))
        assertEquals(listOf(30L, 20L, 10L), merged.map { it.startedAt })
        assertEquals(listOf("triangle"), merged.last().poseIds) // the phone's copy wins
    }

    @Test fun mergeSavedMusicSkipsDuplicates() {
        val a = MusicPiece("DRONE", 1); val b = MusicPiece("DRONE", 2); val pure = a.copy(pureTuning = true)
        val merged = Backup.mergeSavedMusic(listOf(SavedMusic(a, 10)), listOf(SavedMusic(a, 99), SavedMusic(b, 20), SavedMusic(pure, 5)))
        assertEquals(listOf(b, a, pure), merged.map { it.piece })
        assertEquals(10L, merged[1].savedAt) // the phone's copy wins
    }

    @Test fun backupsFromBeforeSavedMusicStillRestore() {
        val old = Backup.encode(Backup.create(Settings(), Preferences(), listOf(rec(5)), "1.4.0", zone = zone))
            .replace(Regex(""",\s*"savedMusic": \[]"""), "").replace(Regex(""",\s*"music": null"""), "")
            .replace(Regex("""\s*"shuffleSkip": \[],"""), "")
        assertTrue("savedMusic" !in old && "\"music\": null" !in old && "shuffleSkip" !in old, old)
        val b = Backup.decode(old)
        assertEquals(emptyList(), b.savedMusic)
        assertEquals(null, b.history.single().music)
    }

    @Test fun pieceKnowsItsPreset() {
        assertEquals(MusicPreset.BANSURI, MusicPiece("BANSURI", 1).presetOrNull())
        assertEquals(null, MusicPiece("SHUFFLE", 1).presetOrNull())
        assertEquals(null, MusicPiece("GONE", 1).presetOrNull())
        val pure = sadhana.core.audio.MusicOptions(pureTuning = true)
        assertEquals(true, MusicPiece(MusicPreset.BANSURI, 1, pure).pureTuning)
        assertEquals(false, MusicPiece(MusicPreset.KALIMBA, 1, pure).pureTuning)
    }

    @Test fun rejectsOtherFiles() {
        assertFailsWith<Backup.Invalid> { Backup.decode("not json") }
        assertFailsWith<Backup.Invalid> { Backup.decode("""{"settings":{}}""") }
        assertFailsWith<Backup.Invalid> { Backup.decode("""{"format":"sadhana-backup","version":2}""") }
        assertFailsWith<Backup.Invalid> { Backup.decode("""{"format":"sadhana-backup","version":1,"settings":{"style":"PILATES"}}""") }
    }

    @Test fun ignoresUnknownFieldsFromLaterMinorVersions() {
        val text = Backup.encode(Backup.create(Settings(), Preferences(), listOf(rec(5)), "1.1.0", zone = zone))
            .replaceFirst("{", "{\n  \"somethingNew\": 1,")
        assertEquals(1, Backup.decode(text).history.size)
    }
}
