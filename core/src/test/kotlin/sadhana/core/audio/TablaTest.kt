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

    @Test fun theMainBeatsStayFixedWhileTheOffbeatsVary() {
        val patterns = mapOf(
            Tala.KEHARWA to "DHA GE NA TI NA KE DHIN NA",
            Tala.DADRA to "DHA DHIN NA DHA TIN NA",
        )
        for ((tala, expected) in patterns) {
            val beats = 0 until tala.beats
            for (density in 2..4) {
                assertEquals(expected, beats.joinToString(" ") { tala.main(it, density)!!.name })
            }
            val variations = (0..2).map { v -> beats.map { tala.between(it, 4, v) } }
            assertEquals(3, variations.distinct().size)
            assertTrue(variations.all { it.count { stroke -> stroke != null } >= tala.beats - 1 })
        }
    }

    @Test fun thePulseBuildsHoldsAndRecedesEvenAtConstantEnergy() {
        for (tala in Tala.entries) {
            fun count(cycle: Int, energy: Float = Energy.NEUTRAL): Int {
                val density = tala.density(cycle, energy)
                val beats = 0 until tala.beats
                return beats.count { tala.main(it, density) != null } +
                    beats.count { tala.between(it, density, 0) != null }
            }
            val full = 2 * tala.beats
            val build = listOf(1, 2, tala.beats, full * 3 / 4)
            assertEquals(build + List(5) { full } + build.reversed() + listOf(0, 1),
                (0..14).map { count(it) })
            assertEquals(2, count(5, 0.25f))
            assertEquals(0, count(5, 0.12f))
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
