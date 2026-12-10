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
        val lead = createMusic(preset, sr, 42, options.copy(tabla = false))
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

    private fun score(tala: Tala, seed: Long, cue: FluteCue? = null, energy: Float = Energy.NEUTRAL): List<List<Bol?>> {
        val player = TablaPhrases(tala, seed)
        return List(14) { cycle ->
            buildList {
                repeat(tala.beats) { beat ->
                    player.beginBeat(cycle, beat, energy, cue)
                    repeat(TablaPhrases.TICKS) { add(player.stroke(it)) }
                }
            }
        }
    }

    @Test fun phrasesDisplaceBeatsLeaveSpaceAndResolveOnTheNextDownbeat() {
        val ticks = TablaPhrases.TICKS
        for (tala in Tala.entries) for (seed in 1L..40L) {
            val cycles = score(tala, seed)
            val full = cycles.slice(4..8)
            assertTrue(full.all { it.first() == Bol.DHA })
            val hits = full.flatten().mapIndexedNotNull { i, bol -> i.takeIf { bol != null } }
            val gaps = hits.zipWithNext { a, b -> b - a }
            assertTrue(gaps.distinct().size >= 5)
            assertTrue(gaps.min() <= ticks / 4 && gaps.max() >= 2 * ticks)
            assertTrue(hits.size > 5 * tala.beats * 1.5)
            // The last four beats and the next downbeat contain three matching statements.
            val ending = cycles[8].takeLast(4 * ticks) + cycles[9].first()
            val phrase = ending.take(ticks + 1)
            assertEquals(Bol.DHA, phrase.last())
            assertEquals(phrase, ending.drop(18).take(ticks + 1))
            assertEquals(phrase, ending.takeLast(ticks + 1))
            assertTrue(cycles.last().all { it == null })
            assertEquals(1, cycles[12].count { it != null })
        }
    }

    @Test fun heldNotesInviteRunsAndBreathsLeaveSpace() {
        fun hits(cue: FluteCue) = score(Tala.DADRA, 42, cue).slice(4..7).flatten().filterNotNull()
        assertTrue(hits(FluteCue.RISING).size > hits(FluteCue.MOVING).size)
        assertTrue(hits(FluteCue.ENDING).size > hits(FluteCue.BREATH).size)
        assertTrue(hits(FluteCue.RISING) != hits(FluteCue.FALLING))
        assertTrue(hits(FluteCue.ENTRY).size < hits(FluteCue.MOVING).size)
        assertTrue(score(Tala.DADRA, 42, FluteCue.ENDING, 0.25f).all { it.filterNotNull().size <= 2 })
    }

    @Test fun theAnswerCopiesTheSpacingAndDirectionOfTheLastThreeFluteNotes() {
        fun reply(ending: FluteEnding): Map<Int, Bol> {
            val player = TablaPhrases(Tala.DADRA, 42)
            player.beginBeat(4, 0, Energy.NEUTRAL, FluteCue.ENDING, ending)
            player.beginBeat(4, 1, Energy.NEUTRAL, FluteCue.BREATH)
            return (0 until TablaPhrases.TICKS).mapNotNull { tick ->
                player.stroke(tick)?.let { tick to it }
            }.toMap()
        }
        assertEquals(mapOf(0 to Bol.TI, 3 to Bol.NA, 9 to Bol.GE), reply(FluteEnding(1, 2, true, false)))
        assertEquals(mapOf(0 to Bol.TI, 6 to Bol.KE, 9 to Bol.TIN), reply(FluteEnding(2, 1, false, true)))
    }

    @Test fun readingThePhraseNeverChangesTheFlute() {
        for (memory in listOf(false, true)) {
            val plain = BansuriMusic(sr, 42, options.copy(memory = memory))
            val observed = BansuriMusic(sr, 42, options.copy(memory = memory))
            val a = Bus(256)
            val b = Bus(256)
            val cues = mutableSetOf<FluteCue>()
            repeat(sr * 90 / 256) { block ->
                a.clear(256)
                b.clear(256)
                plain.render(a, 256)
                observed.render(b, 256)
                val cue = observed.tablaCue(block * 256L, sr.toLong())
                cues += cue
                if (cue == FluteCue.ENDING) observed.endingForTabla()
                assertTrue(a.l.contentEquals(b.l) && a.r.contentEquals(b.r))
                assertTrue(a.sl.contentEquals(b.sl) && a.sr.contentEquals(b.sr))
            }
            assertTrue(FluteCue.ENDING in cues && FluteCue.BREATH in cues && FluteCue.ENTRY in cues)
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
        assertEquals(setOf(MusicPreset.NIGHT, MusicPreset.SHRUTI, MusicPreset.BANSURI), MusicPreset.withTabla.toSet())
        for (preset in MusicPreset.playable) {
            assertEquals(preset in MusicPreset.withTabla, createMusic(preset, sr, 42, options) is WithTabla)
        }
    }
}
