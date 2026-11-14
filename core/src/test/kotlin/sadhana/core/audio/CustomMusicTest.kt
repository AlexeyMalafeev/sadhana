package sadhana.core.audio

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CustomMusicTest {
    @Test fun allPairsAreFiniteAndReplayIncludingSilence() {
        for (g in Ground.entries) for (v in MixVoice.entries) {
            val o = MusicOptions(ground = g, voice = v, memory = true, pureTuning = true, dayPart = DayPart.NIGHT)
            fun render(): FloatArray {
                val mixer = Mixer(8000, 99)
                mixer.startMusic(MusicPreset.CUSTOM, seed = 71L, fadeSec = 0.0, options = o)
                return FloatArray(8000 * 2 * 25).also { mixer.render(it, it.size / 2) }
            }
            val a = render()
            assertTrue(a.all { it.isFinite() && kotlin.math.abs(it) <= 1f }, "$g $v")
            assertEquals(g == Ground.NONE && v == MixVoice.NONE, a.all { it == 0f }, "$g $v")
            assertContentEquals(a, render(), "$g $v")
        }
    }

    @Test fun layersUseTheSharedTonicAndDroneIntervalBelongsToScale() {
        for (part in DayPart.entries) for (seed in 0L..20L) {
            val h = MixHarmony(seed, part)
            assertTrue(h.second in h.scale)
            assertEquals(h.root - 12, DroneMusic(8000, seed, harmony = h).root)
            assertEquals(h.root, ShrutiMusic(8000, seed, harmony = h).root)
            assertEquals(h.root, BansuriMusic(8000, seed, harmony = h, accompaniment = false).root)
            assertEquals(h.root + 12, KalimbaMusic(8000, seed, h, accompaniment = false).root)
            assertEquals(h.root, BowlsMusic(8000, seed, harmony = h).root)
        }
    }
}
