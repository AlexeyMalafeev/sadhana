package sadhana.core.audio

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CourtyardTest {
    private val sr = 16000
    private val options = MusicOptions(mehfilVersion = MehfilVersion.COURTYARD, mehfil = MehfilArrangement.DARBAR)

    @Test fun quietAnswersLeaveSpaceAndTheThemeReturnsWithDifferentEndings() {
        val line = CourtyardPhrases(114)
        val opening = intArrayOf(2, 5, 6, 10, 12, 15, 18, 22)
        val theme = intArrayOf(0, 2, 3, 2, 5, 3, 2, 0)
        val lengths = mutableSetOf<Int>()
        val answers = mutableSetOf<List<Int>>()
        for (bar in 0 until 384 step 8) {
            val slots = listOf(bar + 2, bar + 4, bar + 6)
            assertTrue(slots.none { line.quietAnswer(it, .11f) })
            val reply = slots.single { line.quietAnswer(it, .22f) }
            val notes = theme.copyOf()
            if (bar % 24 != 16) {
                val beats = line.shape(bar, .22f, opening, notes)
                assertEquals(opening.take(4), beats.take(4))
                assertEquals(theme.take(4), notes.take(4))
                if (bar % 24 == 0) assertContentEquals(opening, beats)
                else assertTrue(beats.size in 5..7)
            }
            val beats = line.shape(reply, .22f, opening, notes)
            assertTrue(beats.last() < line.end && line.end <= 29)
            if (reply % 8 == 6) assertEquals(0, notes[beats.lastIndex])
            lengths += beats.size
            answers += beats.toList()
        }
        assertEquals(setOf(2, 3, 4), lengths)
        assertTrue(answers.size >= 5)
        for (bar in 0 until 128 step 8) {
            val notes = theme.copyOf()
            val beats = line.shape(bar + 6, .8f, opening, notes)
            assertTrue(beats.size in 4..8 && beats.last() < line.end)
            assertEquals(0, notes[beats.lastIndex])
        }
    }

    @Test fun freshStartsVaryTheNotesEvenInTheSameArrangement() {
        val themes = (1L..256L).map { CourtyardMusic(sr, it, options).themeDegrees() }
        assertTrue(themes.distinct().size > 90)
        println("Distinct Courtyard themes in 256 starts: ${themes.distinct().size}")
    }

    @Test fun percussionStartsAfterTwoBarsAtEverySpeed() {
        for (speed in listOf(.75, .90, 1.0)) for (arrangement in MehfilArrangement.entries) {
            val music = CourtyardMusic(sr, 50L, options.copy(mehfil = arrangement, courtyardSpeed = speed), Part.TABLA)
            val bus = Bus(Mixer.BLOCK)
            var pos = 0
            while (pos < sr * 11) {
                bus.clear(Mixer.BLOCK)
                music.render(bus, Mixer.BLOCK)
                if (bus.l.any { it != 0f }) break
                pos += Mixer.BLOCK
            }
            // Twilight and Moonlight skip the random choice of major or minor.
            val bpm = when (arrangement) {
                MehfilArrangement.TWILIGHT -> 83.0
                MehfilArrangement.MOONLIGHT -> 73.0
                else -> 80.0
            }
            val start = sr / 3 + (8 * 60 * sr / (bpm * speed)).toInt()
            assertTrue(pos in start - Mixer.BLOCK..start + Mixer.BLOCK, "$arrangement at $pos")
        }
    }

    @Test fun replayAndPracticeRests() {
        val a = createMusic(MusicPreset.MEHFIL, sr, 50L, options)
        val b = createMusic(MusicPreset.MEHFIL, sr, 50L, options)
        val quiet = createMusic(MusicPreset.MEHFIL, sr, 50L, options.copy(mehfilPercussion = false))
        val buses = Array(3) { Bus(256) }
        val music = arrayOf(a, b, quiet)
        var heardTabla = false
        for (pos in 0 until 120 * sr step 256) {
            for (i in music.indices) {
                music[i].restPercussion(pos >= 108 * sr)
                buses[i].clear(256)
                music[i].render(buses[i], 256)
            }
            assertContentEquals(buses[0].l, buses[1].l)
            assertContentEquals(buses[0].r, buses[1].r)
            val same = buses[0].l.contentEquals(buses[2].l)
            if (pos > 112 * sr) assertTrue(same)
            if (!same) heardTabla = true
        }
        assertTrue(heardTabla)
        assertEquals(a.scaleName, quiet.scaleName)
    }
}
