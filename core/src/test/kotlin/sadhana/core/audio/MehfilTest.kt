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
        for (seed in listOf(50L, 114L, 7L, 45L)) {
            val music = createMusic(MusicPreset.MEHFIL, sr, seed)
            val quiet = createMusic(MusicPreset.MEHFIL, sr, seed, MusicOptions(mehfilPercussion = false))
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
}
