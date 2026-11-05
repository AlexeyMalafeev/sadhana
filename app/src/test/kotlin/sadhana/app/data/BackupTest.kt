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
        val settings = Settings(musicPreset = MusicPreset.BOWLS, sunRounds = 3)
        val prefs = Preferences(excluded = setOf("headstand"), favorites = setOf("triangle"))
        val history = listOf(rec(2_000_000_000_000), rec(1_900_000_000_000, listOf("y_butterfly", "no_such_pose")))
        val text = Backup.encode(Backup.create(settings, prefs, history, "1.1.0", now = 2_000_000_100_000, zone = zone))
        assertTrue("\"date\": \"2033-05-18 04:33\"" in text, text)
        assertTrue("\"Triangle" in text, text)
        val b = Backup.decode(text)
        assertEquals(settings, b.settings)
        assertEquals(listOf("triangle"), b.favorites)
        assertEquals(listOf("headstand"), b.excluded)
        assertEquals(history, b.history.map { it.toRecord() })
    }

    @Test fun mergeSkipsDuplicatesAndSorts() {
        val merged = Backup.mergeHistory(listOf(rec(30), rec(10)), listOf(rec(20), rec(10, listOf("other"))))
        assertEquals(listOf(30L, 20L, 10L), merged.map { it.startedAt })
        assertEquals(listOf("triangle"), merged.last().poseIds) // the phone's copy wins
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
