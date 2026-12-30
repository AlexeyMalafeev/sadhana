package sadhana.core.audio

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShrutiTest {
    @Test fun phrasesMoveBetweenPitchesAndLeaveTheReedsRoom() {
        val scales = listOf(PitchSet.BHUPALI, PitchSet.DURGA, PitchSet.MADHMAD_SARANG, PitchSet.DESHKAR, PitchSet.HAMSADHWANI)
        for (scale in scales) {
            val pitches = (19..31).filter { it % 12 in scale.notes }.toIntArray()
            for (seed in 1L..32L) {
                val line = ShrutiPhrases(seed, pitches, pitches.indexOf(24))
                val lengths = mutableSetOf<Int>()
                val shapes = mutableSetOf<List<Int>>()
                val openings = mutableMapOf<Triple<Int, Int, Double>, Int>()
                var returns = 0
                var last = -1
                var olderSize = 0
                repeat(128) {
                    val energy = when (it / 32) {
                        0 -> .22f
                        1 -> .5f
                        2 -> .9f
                        else -> if (it % 2 == 0) .15f else 1f
                    }
                    val preceding = line.size
                    line.next(energy)
                    val size = line.size
                    assertTrue(size in 2..(if (energy < .35f) 4 else 6))
                    assertFalse(size == preceding && size == olderSize)
                    olderSize = preceding
                    lengths += size
                    val notes = line.notes.take(size)
                    assertTrue(notes.all { it in pitches.indices })
                    assertTrue(notes.first() != last)
                    last = notes.last()
                    assertTrue(pitches[last] in listOf(19, 24, 31))
                    val steps = notes.zipWithNext { a, b -> b - a }
                    assertFalse(0 in steps)
                    shapes += steps
                    assertEquals(0.0, line.times[0])
                    for (i in 1 until size) assertTrue(line.times[i] - line.times[i - 1] in .7..4.5)
                    val rest = line.rest / energyScale(energy, 2.2, .6)
                    assertTrue(rest in 7.0..15.0)
                    val key = Triple(notes[0], notes[1], line.times[1])
                    openings.put(key, last)?.let { prior ->
                        assertTrue(last != prior)
                        returns++
                    }
                }
                assertTrue(returns > 0)
                assertTrue(lengths.containsAll(listOf(2, 3, 4, 5)))
                assertTrue(shapes.any { it.size > 1 && it.all { step -> step < 0 } })
                assertTrue(shapes.any { it.size > 1 && it.all { step -> step > 0 } })
                assertTrue(shapes.any { it.min() < 0 && it.max() > 0 })
            }
        }
    }

    @Test fun onlyTheFixedBellsChangeAndVeryLowEnergyLeavesJustTheDrone() {
        fun render(preset: MusicPreset, options: MusicOptions, energy: Float = .5f): FloatArray {
            val music = createMusic(preset, 8000, 708L, options)
            music.energy = energy
            val out = FloatArray(8000 * 35)
            val bus = Bus(Mixer.BLOCK)
            for (pos in out.indices step Mixer.BLOCK) {
                val n = minOf(Mixer.BLOCK, out.size - pos)
                bus.clear(n)
                music.render(bus, n)
                bus.l.copyInto(out, pos, 0, n)
            }
            return out
        }
        val bells = MusicPreset.SHRUTI_BELLS
        val current = MusicOptions(ground = Ground.SHRUTI, voice = MixVoice.BELLS)
        val old = current.copy(legacyInstruments = true)
        val after = render(bells, current)
        val before = render(bells, old)
        assertContentEquals(before.take(8000 * 8), after.take(8000 * 8))
        assertFalse(before.contentEquals(after))
        assertContentEquals(render(bells, old, .14f), render(bells, current, .14f))
        for (preset in listOf(MusicPreset.CUSTOM, MusicPreset.SHRUTI)) {
            assertContentEquals(render(preset, old), render(preset, current))
        }
    }
}
