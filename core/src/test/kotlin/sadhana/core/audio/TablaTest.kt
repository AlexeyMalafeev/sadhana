package sadhana.core.audio

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TablaTest {
    private val sr = 16000
    private val options = MusicOptions(tabla = true, memory = true)

    // Subtract the same lead played without tabla, before the shared reverb.
    private fun drums(preset: MusicPreset, seconds: Int, energy: Float = Energy.NEUTRAL, restAt: Int = seconds): FloatArray {
        val lead = (createMusic(preset, sr, 42, options) as WithTabla).apply { resting = true }
        val both = createMusic(preset, sr, 42, options) as WithTabla
        lead.energy = energy
        both.energy = energy
        assertEquals(lead.root, both.root)
        assertEquals(lead.scaleName, both.scaleName)
        val a = Bus(256)
        val b = Bus(256)
        val result = FloatArray(seconds * sr)
        for (pos in result.indices step 256) {
            val n = minOf(256, result.size - pos)
            both.resting = pos >= restAt * sr
            a.clear(n)
            b.clear(n)
            lead.render(a, n)
            both.render(b, n)
            for (i in 0 until n) result[pos + i] = b.l[i] - a.l[i]
        }
        return result
    }

    private fun score(tala: Tala, seed: Long, held: Boolean? = null, energy: Float = Energy.NEUTRAL): List<List<Bol?>> {
        val player = TablaPhrases(tala, seed)
        return List(28) { cycle ->
            buildList {
                repeat(tala.beats) { beat ->
                    player.beginBeat(cycle, beat, energy, held)
                    repeat(TablaPhrases.TICKS) { add(player.stroke(it)) }
                }
            }
        }
    }

    @Test fun eachPieceKeepsItsRhythmAndOnlyVariesTheLastBeat() {
        for (tala in Tala.entries) {
            val patterns = mutableSetOf<List<Boolean>>()
            for (seed in 1L..128L) {
                val cycles = score(tala, seed)
                val home = cycles[4]
                patterns += home.map { it != null }
                assertEquals(cycles.take(14), cycles.drop(14))
                assertEquals(Bol.DHA, home.first())
                assertEquals(home, cycles[5])
                assertEquals(home, cycles[7])
                assertEquals(home, cycles[9])
                for (turn in listOf(cycles[6], cycles[8])) {
                    assertEquals(home.dropLast(12), turn.dropLast(12))
                    assertTrue(turn != home)
                    assertTrue(home.indices.all { home[it] == null || home[it] == turn[it] }, "$tala $seed")
                }
                assertTrue(cycles[2].indices.all { cycles[2][it] == null || cycles[2][it] == home[it] })
                assertTrue(cycles[13].all { it == null })
                assertEquals(1, cycles[12].count { it != null })
            }
            assertEquals(8, patterns.size)
        }
    }

    @Test fun heldNotesOnlyAddStrokesAndNeverDisplaceTheGroove() {
        for (seed in 1L..64L) {
            val moving = score(Tala.DADRA, seed, false).flatten()
            val held = score(Tala.DADRA, seed, true).flatten()
            assertTrue(held.filterNotNull().size > moving.filterNotNull().size)
            assertTrue(moving.indices.all { moving[it] == null || moving[it] == held[it] })
        }
        assertTrue(score(Tala.DADRA, 42, true, 0.25f).all { it.filterNotNull().size <= 2 })
    }

    @Test fun readingThePhraseNeverChangesTheFlute() {
        for (memory in listOf(false, true)) {
            val plain = BansuriMusic(sr, 42, options.copy(memory = memory))
            val observed = BansuriMusic(sr, 42, options.copy(memory = memory))
            val a = Bus(256)
            val b = Bus(256)
            val cues = mutableSetOf<Boolean>()
            repeat(sr * 90 / 256) { block ->
                a.clear(256)
                b.clear(256)
                plain.render(a, 256)
                observed.render(b, 256)
                cues += observed.holdsThroughBeat(block * 256L, sr.toLong())
                assertTrue(a.l.contentEquals(b.l) && a.r.contentEquals(b.r))
                assertTrue(a.sl.contentEquals(b.sl) && a.sr.contentEquals(b.sr))
            }
            assertEquals(setOf(false, true), cues)
        }
    }

    @Test fun fluteFollowsHalfCyclesAndHalfBeatsWithoutDrift() {
        val beat = 57023L
        val entrance = 60L * 44100
        val pulse = FlutePulse(entrance, beat)
        assertEquals(entrance - 1, pulse.phraseStart(entrance - 1, 0))
        assertEquals(entrance - 1, pulse.noteEnd(entrance - 1001, 1000))
        for (cycle in 0..10000) {
            val start = entrance + cycle * 3 * beat
            assertEquals(start, pulse.phraseStart(start + beat, start))
            val half = pulse.noteEnd(start, 26000)
            assertEquals(start + beat / 2, half)
            assertEquals(start + beat, pulse.noteEnd(half, 31000))
        }
    }

    @Test fun fluteGrooveKeepsBothAccentsAcrossTheTurnaround() {
        val player = TablaPhrases(Tala.DADRA, 42, continuous = true)
        repeat(42) { cycle ->
            repeat(6) { beat ->
                player.beginBeat(cycle, beat, Energy.NEUTRAL, false)
                if (cycle > 0 && beat % 3 == 0) assertEquals(Bol.DHA, player.stroke(0))
            }
        }
    }

    @Test fun entrancesAndReplay() {
        for ((preset, start) in listOf(MusicPreset.BANSURI to 60.0, MusicPreset.SHRUTI to 12.0, MusicPreset.NIGHT to 9.43)) {
            val audio = drums(preset, 96)
            val first = audio.indexOfFirst { it != 0f }.toDouble() / sr
            assertTrue(abs(first - start) < 0.03, "$preset starts at $first")
            // Check the isolated drums. The full mix barely changes when the drums are too faint.
            val rms = sqrt(audio.sumOf { it.toDouble() * it } / audio.size)
            assertTrue(rms in 0.007..0.020, "$preset drum RMS $rms")
            assertTrue(audio.all { it.isFinite() && abs(it) < 0.5f })
            assertContentEquals(audio, drums(preset, 96))
        }
    }

    @Test fun followsEnergyAndLetsTheLastStrikeDecayInSavasana() {
        fun power(e: Float) = drums(MusicPreset.NIGHT, 48, e).sumOf { it.toDouble() * it }
        assertEquals(0.0, power(0f))
        assertTrue(power(1f) > power(0.25f))
        val audio = drums(MusicPreset.NIGHT, 48, restAt = 20)
        assertTrue(audio.any { it != 0f })
        assertTrue(audio.copyOfRange(24 * sr, audio.size).all { it == 0f })
    }

    @Test fun onlyTheThreeArrangementsGetDrums() {
        assertEquals(setOf(MusicPreset.NIGHT, MusicPreset.SHRUTI, MusicPreset.SHRUTI_BELLS, MusicPreset.BANSURI), MusicPreset.withTabla.toSet())
        for (preset in MusicPreset.playable) {
            assertEquals(preset in MusicPreset.withTabla, createMusic(preset, sr, 42, options) is WithTabla)
        }
    }
}
