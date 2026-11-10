package sadhana.core.audio

import kotlin.math.abs
import kotlin.math.ln
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TuningTest {
    private fun cents(a: Double, b: Double) = 1200 * ln(a / b) / ln(2.0)

    @Test
    fun equalTemperamentIsUnchanged() {
        val t = Tuning(50, pure = false)
        for (m in 30..90) {
            assertEquals(midiToHz(m.toDouble()), t.hz(m), 1e-9)
            assertEquals(midiToHz(m.toDouble()), t.hz(m, 57), 1e-9)
        }
    }

    @Test
    fun pureIntervalsAreSimpleRatios() {
        val root = 50
        val t = Tuning(root, pure = true)
        val sa = midiToHz(root.toDouble())
        assertEquals(sa, t.hz(root), 1e-9)
        assertEquals(sa * 2, t.hz(root + 12), 1e-9)
        assertEquals(sa / 2, t.hz(root - 12), 1e-9)
        assertEquals(sa * 3 / 2, t.hz(root + 7), 1e-9)
        assertEquals(sa * 3 / 4, t.hz(root - 5), 1e-9)
        assertEquals(sa * 5 / 4, t.hz(root + 4), 1e-9)
        assertEquals(sa * 4 / 3, t.hz(root + 5), 1e-9)
        assertEquals(sa * 10 / 3, t.hz(root + 21), 1e-9)
    }

    @Test
    fun pureNotesStayCloseToEqualTemperamentAndInOrder() {
        for (sixth in listOf(5.0 / 3, 27.0 / 16)) {
            val t = Tuning(48, pure = true, sixth = sixth)
            for (m in 24..96) {
                assertTrue(abs(cents(t.hz(m), midiToHz(m.toDouble()))) < 18.0, "note $m is ${cents(t.hz(m), midiToHz(m.toDouble()))} cents off")
                assertTrue(t.hz(m + 1) > t.hz(m))
            }
        }
    }

    @Test
    fun chordsArePureOverTheirOwnBass() {
        val t = Tuning(45, pure = true)
        // A triad on the second degree: its fifth is a pure 3:2 above its root, not the scale's 5/3.
        val bass = 47
        assertEquals(t.hz(bass) * 3 / 2, t.hz(bass + 7, bass), 1e-9)
        assertEquals(t.hz(bass) * 6 / 5, t.hz(bass + 3, bass), 1e-9)
        assertEquals(t.hz(bass), t.hz(bass, bass), 1e-9)
    }

    @Test
    fun bowlsFormAChainOfPureFifths() {
        val t = Tuning(48, pure = true, sixth = 27.0 / 16)
        assertEquals(1.5, t.hz(48 + 14) / t.hz(48 + 7), 1e-9)   // fifth to second
        assertEquals(1.5, t.hz(48 + 9) / t.hz(48 + 2), 1e-9)    // second to sixth
    }

    /** The switch changes pitch only: for one seed the same key, and sound without NaNs or silence. */
    @Test
    fun everyPresetRendersWithPureTuning() {
        val sr = 22050
        for (preset in MusicPreset.playable) for (seed in 1L..3L) {
            val et = createMusic(preset, sr, seed)
            val pure = createMusic(preset, sr, seed, MusicOptions(pureTuning = true))
            assertEquals(et.root, pure.root, "$preset seed $seed")
            val bus = Bus(Mixer.BLOCK)
            var energy = 0.0
            repeat(30 * sr / Mixer.BLOCK) {
                bus.clear(Mixer.BLOCK)
                pure.render(bus, Mixer.BLOCK)
                for (i in 0 until Mixer.BLOCK) {
                    assertTrue(bus.l[i].isFinite() && bus.r[i].isFinite(), "$preset seed $seed")
                    energy += bus.l[i] * bus.l[i]
                }
            }
            assertTrue(energy > 0.0, "$preset seed $seed is silent")
        }
    }

    @Test
    fun presetsWithoutADroneIgnoreTheSwitch() {
        val sr = 22050
        for (preset in MusicPreset.playable - MusicPreset.pureTunable.toSet()) {
            val a = createMusic(preset, sr, 5)
            val b = createMusic(preset, sr, 5, MusicOptions(pureTuning = true))
            val busA = Bus(Mixer.BLOCK); val busB = Bus(Mixer.BLOCK)
            repeat(5 * sr / Mixer.BLOCK) {
                busA.clear(Mixer.BLOCK); busB.clear(Mixer.BLOCK)
                a.render(busA, Mixer.BLOCK); b.render(busB, Mixer.BLOCK)
                for (i in 0 until Mixer.BLOCK) assertEquals(busA.l[i], busB.l[i], "$preset")
            }
        }
    }
}
