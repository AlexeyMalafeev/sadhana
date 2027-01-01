package sadhana.core.audio

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MajesticTest {
    private val sr = 16000
    private val block = Mixer.BLOCK

    @Test fun callsChangeShapeAndReturnOverTheSamePulse() {
        val chord = intArrayOf(0, 7, 12)
        for (energy in listOf(.22f, .5f, .9f)) {
            val line = MajesticPhrases(42)
            val lengths = mutableSetOf<Int>()
            val rhythms = mutableSetOf<List<Int>>()
            var bows = 0
            for (bar in 0 until 128 step 2) {
                line.plan(bar, chord, energy)
                val starts = line.starts.toList()
                assertTrue(starts.all { it in 0..11 } && starts.zipWithNext().all { (a, b) -> a < b })
                assertTrue(starts.indices.all { line.length(it) in 1..7 && line.notes[it].mod(12) in PitchSet.DORIAN.notes })
                if (bar % 16 == 0 && bar > 0) assertEquals(rhythms.first(), starts)
                if (bar % 8 == 6) {
                    assertEquals(12, line.notes[starts.lastIndex])
                    if (starts.size > 1) assertTrue(line.notes[starts.lastIndex - 1] != 12)
                }
                if (line.bowed) bows++
                rhythms += starts
                lengths += starts.size
            }
            assertTrue(rhythms.size >= 5 && lengths.size >= 3)
            assertEquals(if (energy < .32f) 16 else 0, bows)
            line.plan(128, chord, 0f)
            assertTrue(line.starts.isEmpty())
        }
    }

    @Test fun clarinetSharesTheFlutesAlapTimingButHasADifferentTone() {
        val options = MusicOptions(memory = true, dayPart = DayPart.AFTERNOON)
        fun flute(seed: Long) = BansuriMusic(sr, seed, options, accompaniment = false)
        val seed = (1L..128L).first { flute(it).ragaName == "Bhimpalasi" }
        val bansuri = flute(seed)
        val clarinet = MajesticClarinet(sr, seed, bansuri.root, dynamics = false)
        assertEquals(bansuri.ragaName, clarinet.ragaName)
        assertContentEquals(PitchSet.DORIAN.notes, Ragas.all.single { it.name == clarinet.ragaName }.union)

        val a = Bus(block)
        val b = Bus(block)
        var held = 0
        var aa = 0.0
        var ab = 0.0
        var bb = 0.0
        for (t in 0 until sr * 90 step block) {
            a.clear(block)
            b.clear(block)
            bansuri.render(a, block)
            clarinet.render(b, block)
            val sustaining = bansuri.holdsThroughBeat(t.toLong(), sr / 4L)
            assertEquals(sustaining, clarinet.holdsThroughBeat(t.toLong(), sr / 4L))
            if (sustaining) held++
            for (i in 0 until block) {
                aa += a.l[i] * a.l[i]
                ab += a.l[i] * b.l[i]
                bb += b.l[i] * b.l[i]
            }
        }
        assertTrue(held > 0)
        // A quieter copy of the flute would have squared correlation 1.
        assertTrue(ab * ab < .95 * aa * bb)
    }

    @Test fun clarinetAddsToTheUnchangedEnsembleAndFollowsPracticeEnergy() {
        val options = MusicOptions(memory = true, dynamics = true, tabla = true, pureTuning = true, dayPart = DayPart.NIGHT)
        val seed = 42L
        val mix = MajesticMusic(sr, seed, options)
        val ensemble = MajesticMusic(sr, seed, options.copy(memory = false))
        val clarinet = MajesticClarinet(sr, seed, ensemble.root, dynamics = true)
        assertEquals(ensemble.root, mix.root)
        assertEquals("Dorian", mix.scaleName)
        val actual = Bus(block)
        val expected = Bus(block)
        val solo = Bus(block)
        for (energy in listOf(0f, .4f, 1f, 0f)) {
            mix.energy = energy
            ensemble.energy = energy
            clarinet.energy = energy
            var peak = 0f
            repeat(32 * sr / block) { step ->
                actual.clear(block)
                expected.clear(block)
                solo.clear(block)
                mix.render(actual, block)
                ensemble.render(expected, block)
                clarinet.render(solo, block)
                for (i in 0 until block) {
                    expected.l[i] += solo.l[i]
                    expected.r[i] += solo.r[i]
                    expected.sl[i] += solo.sl[i]
                    expected.sr[i] += solo.sr[i]
                    if (step * block >= 20 * sr) peak = maxOf(peak, kotlin.math.abs(solo.l[i]))
                }
                assertContentEquals(expected.l, actual.l)
                assertContentEquals(expected.r, actual.r)
                assertContentEquals(expected.sl, actual.sl)
                assertContentEquals(expected.sr, actual.sr)
            }
            if (energy == 0f) assertTrue(peak < 1e-5f) else assertTrue(peak > .01f)
        }
    }
}
