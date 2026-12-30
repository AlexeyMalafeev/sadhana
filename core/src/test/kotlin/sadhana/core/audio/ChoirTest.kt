package sadhana.core.audio

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChoirTest {
    @Test fun celloVariesItsPhrasingWhileKeepingTheChordAndRegister() {
        for (arrangement in ChoirArrangement.entries.filter { it.hasSoloCello }) {
            for (energy in listOf(.2f, .5f, .9f)) {
                val sizes = mutableSetOf<Int>()
                val shapes = mutableSetOf<List<Int>>()
                for (seed in 1L..12L) {
                    val root = 45 + (seed % 6).toInt()
                    val mode = MODES[(seed % MODES.size).toInt()].notes
                    val cello = CelloPhrases(seed, arrangement, root, mode)
                    val rng = Rng(seed)
                    var first = 0
                    var second = 0
                    repeat(36) {
                        val chord = rng.int(6)
                        val span = rng.range(14.0, 22.0) * energyScale(energy, 1.6, .8) - if (it == 0) 4.2 else 2.8
                        val partner = when (arrangement) {
                            ChoirArrangement.CELLO_HARP -> rng.range(1.5, 2.7)
                            ChoirArrangement.CONTEMPLATIVE -> span * .3 + rng.range(.0, 1.2)
                            else -> 0.0
                        }
                        cello.compose(chord, span, energy, partner)
                        val notes = cello.notes.take(cello.size)
                        assertTrue(cello.size in 1..7 && !(cello.size == first && first == second))
                        first = second
                        second = cello.size
                        sizes += cello.size
                        assertTrue(notes.all { root + mode[Math.floorMod(it, 7)] + 12 * Math.floorDiv(it, 7) in 36..62 })
                        assertTrue(listOf(notes.first(), notes.last()).all { Math.floorMod(it - chord, 7) in listOf(0, 2, 4) })
                        val steps = notes.zipWithNext { a, b -> b - a }
                        assertTrue(0 !in steps)
                        shapes += steps
                        for (i in notes.indices) {
                            assertTrue(cello.starts[i] >= 0 && cello.lengths[i] > .65)
                            assertTrue(cello.starts[i] + cello.lengths[i] <= span + .651)
                            if (i > 0) assertTrue(cello.starts[i] > cello.starts[i - 1])
                        }
                    }
                }
                assertTrue(sizes.size >= 3, "$arrangement $energy: $sizes")
                assertTrue(shapes.any { it.sum() < 0 } && shapes.any { it.sum() > 0 })
            }
        }
    }

    @Test fun onlyTheThreeSoloCelloArrangementsChange() {
        val changed = setOf(ChoirArrangement.CELLO, ChoirArrangement.CELLO_HARP, ChoirArrangement.CONTEMPLATIVE)
        for (a in ChoirArrangement.entries) {
            fun opening(varied: Boolean): FloatArray {
                val mixer = Mixer(24000, 3)
                mixer.startMusic(MusicPreset.ENSEMBLE, options = MusicOptions(arrangement = a, variedCello = varied), seed = 3)
                return FloatArray(2 * 24000 * 12).also { mixer.render(it, it.size / 2) }
            }
            val now = opening(true)
            assertEquals(a !in changed, now.contentEquals(opening(false)), a.name)
            if (a in changed) assertContentEquals(now, opening(true))
        }
    }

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
