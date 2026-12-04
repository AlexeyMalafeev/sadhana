package sadhana.core.audio

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChoirTest {
    @Test fun everyArrangementAddsAudibleMusicAndReplaysExactly() {
        val sr = 24000
        val signatures = mutableSetOf<Int>()
        for (a in ChoirArrangement.entries) {
            val seed = if (a.uplifting) 2L else 3L
            val options = MusicOptions(arrangement = a, pureTuning = true)
            fun render(): FloatArray {
                val mixer = Mixer(sr)
                mixer.startMusic(MusicPreset.ENSEMBLE, options = options, seed = seed)
                return FloatArray(2 * sr * 25).also { mixer.render(it, it.size / 2) }
            }
            val first = render()
            assertContentEquals(first, render(), a.name)
            assertTrue(first.all { it.isFinite() }, a.name)
            assertTrue(signatures.add(first.contentHashCode()), a.name)

            // Compare the untrimmed voices directly so a level correction cannot pass as accompaniment.
            val plain = ChoirMusic(sr, seed, a.uplifting)
            val arranged = ChoirMusic(sr, seed, a.uplifting, arrangement = a)
            val x = Bus(Mixer.BLOCK)
            val y = Bus(Mixer.BLOCK)
            var difference = 0.0
            repeat(18 * sr / Mixer.BLOCK) {
                x.clear(Mixer.BLOCK)
                y.clear(Mixer.BLOCK)
                plain.render(x, Mixer.BLOCK)
                arranged.render(y, Mixer.BLOCK)
                for (i in x.l.indices) {
                    val delta = x.l[i] - y.l[i]
                    difference += delta * delta
                }
            }
            assertTrue(difference > 1.0, a.name)
        }
        assertEquals(13, signatures.size)
    }
}
