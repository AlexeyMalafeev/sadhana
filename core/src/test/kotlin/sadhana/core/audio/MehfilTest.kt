package sadhana.core.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MehfilTest {
    @Test fun percussionLeavesTheOtherPlayersAloneAndRestsDuringPractice() {
        val sr = 16000
        val a = Bus(256)
        val b = Bus(256)
        val cycles = mutableSetOf<String>()
        for (version in listOf(MehfilVersion.ORIGINAL, MehfilVersion.DRIFT)) for (seed in listOf(50L, 114L, 7L, 45L)) {
            val options = MusicOptions(mehfilVersion = version)
            val music = createMusic(MusicPreset.MEHFIL, sr, seed, options)
            val quiet = createMusic(MusicPreset.MEHFIL, sr, seed, options.copy(mehfilPercussion = false))
            cycles.add(music.scaleName.substringAfter(" · "))
            var heard = false
            for (pos in 0 until 56 * sr step 256) {
                music.restPercussion(pos >= 48 * sr)
                a.clear(256)
                b.clear(256)
                music.render(a, 256)
                quiet.render(b, 256)
                val same = a.l.contentEquals(b.l) && a.r.contentEquals(b.r)
                if (pos < 8 * sr || pos > 52 * sr) assertTrue(same)
                if (!same) heard = true
            }
            assertTrue(heard)
        }
        assertEquals(setOf("Dadra", "Keharwa", "Rupak", "Teentaal"), cycles)
    }

    @Test fun driftKeepsTheTuneAndAddsSyncopatedTabla() {
        val sr = 16000
        for (seed in listOf(50L, 114L, 7L, 45L, 124L, 62L)) {
            val options = MusicOptions(mehfilVersion = MehfilVersion.DRIFT)
            val original = createMusic(MusicPreset.MEHFIL, sr, seed, MusicOptions(mehfilVersion = MehfilVersion.ORIGINAL))
            val drift = createMusic(MusicPreset.MEHFIL, sr, seed, options)
            assertEquals(original.root, drift.root)
            assertEquals(original.scaleName, drift.scaleName)
            val span = when (drift.scaleName.substringAfter(" · ")) {
                "Dadra" -> 6
                "Rupak" -> 7
                else -> 8
            }
            val rhythm = MehfilDrift(sr, seed, sr, span, 144.0, 216.0, false)
            val strokes = mutableListOf<Voice>()
            val bus = Bus(sr)
            var gaps = 0
            var displaced = 0
            for (count in 0 until 8 * span) {
                strokes.clear()
                rhythm.play(strokes, count, .8f, 0)
                if (strokes.isEmpty()) gaps++
                bus.clear(sr)
                for (stroke in strokes) stroke.render(bus, sr)
                val first = bus.l.indexOfFirst { it != 0f }
                if (first > sr / 4) displaced++
            }
            assertTrue(gaps >= 2)
            assertTrue(displaced >= 4)
        }
    }
}
