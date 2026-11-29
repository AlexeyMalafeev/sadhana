package sadhana.core.audio

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse

/** "Play this one again" rests on this: a preset, a seed and the options decide every sample. */
class ReplayTest {
    private val sr = 24000

    private fun render(preset: MusicPreset, seed: Long?, mixerSeed: Long, options: MusicOptions = MusicOptions()): FloatArray {
        val mixer = Mixer(sr, mixerSeed)
        mixer.startMusic(preset, fadeSec = 0.5, options = options, seed = seed)
        val out = FloatArray(sr * 2 * 20)
        mixer.render(out, sr * 20)
        return out
    }

    @Test
    fun sameSeedPlaysTheSamePiece() {
        for (preset in MusicPreset.playable) for (o in listOf(MusicOptions(), MusicOptions(pureTuning = true), MusicOptions(dynamics = true),
            MusicOptions(memory = true), MusicOptions(dynamics = true, memory = true, dayPart = DayPart.MORNING), MusicOptions(dayPart = DayPart.NIGHT))) {
            val a = render(preset, 1234567L, mixerSeed = 1, o)
            val b = render(preset, 1234567L, mixerSeed = 2, o)
            assertContentEquals(a, b, "$preset $o")
        }
    }

    @Test
    fun nightAndKalimbaReplayTheScaleChosenForANewPiece() {
        for (preset in listOf(MusicPreset.NIGHT, MusicPreset.KALIMBA)) {
            val options = MusicOptions()
            val seed = (1L..64L).first { preset.usesAlternateScale(it, options) }
            val fresh = render(preset, seed, 1, options)
            assertContentEquals(fresh, render(preset, seed, 2, options.copy(alternateScale = true)))
            assertFalse(fresh.contentEquals(render(preset, seed, 2, options.copy(alternateScale = false))))
        }
    }

    @Test
    fun mysticalVariesIntervalsEvenWithTheSameChordAndKey() {
        val chord = intArrayOf(2, 4, 7)
        val contours = (1L..64L).map { seed ->
            val degrees = glassPhrase(Rng(seed), chord, sparse = false)
            assertTrue(degrees.last() % 7 in chord.map { it % 7 })
            degrees.toList().zipWithNext { from, to -> to - from }
        }
        assertTrue(contours.distinct().size >= 32)
    }

    @Test
    fun anotherSeedPlaysAnotherPiece() {
        for (preset in MusicPreset.playable)
            assertFalse(render(preset, 1L, mixerSeed = 1).contentEquals(render(preset, 2L, mixerSeed = 1)), "$preset")
    }
}
