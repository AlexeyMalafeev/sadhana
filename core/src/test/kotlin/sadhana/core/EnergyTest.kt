package sadhana.core

import sadhana.core.audio.Energy
import sadhana.core.audio.Mixer
import sadhana.core.audio.MusicOptions
import sadhana.core.audio.MusicPreset
import sadhana.core.model.Focus
import sadhana.core.model.Style
import sadhana.core.plan.Generator
import sadhana.core.plan.SessionParams
import sadhana.core.run.Phase
import sadhana.core.run.SessionRunner
import sadhana.core.run.practiceEnergy
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The music's energy: what a practice asks for, and that every preset answers. */
class EnergyTest {
    /** Runs a whole practice, returning each second's phase and energy. */
    private fun run(style: Style, focus: Focus, seed: Int, sun: Int = 0): List<Pair<Phase, Float>> {
        val plan = Generator(random = Random(seed)).generate(
            SessionParams(style, focus, if (style == Style.HATHA) 12 else 5, 1.0, 15, 300, sunRounds = sun))
        val r = SessionRunner(plan) {}
        r.start()
        val out = mutableListOf<Pair<Phase, Float>>()
        while (!r.isDone) { out += r.state.phase to practiceEnergy(r.state); r.advance(1000) }
        out += r.state.phase to practiceEnergy(r.state)
        return out
    }

    @Test
    fun aPracticeRisesPeaksOnceAndComesHome() {
        for (seed in 1..20) for (sun in listOf(0, 2)) {
            val e = run(Style.HATHA, Focus.BALANCED, seed, sun)
            assertTrue(e.all { it.second in 0f..1f })
            assertEquals(0.2f, e.first().second)
            assertEquals(1f, e.maxOf { it.second }, "a Hatha practice reaches full energy (seed $seed)")
            // One peak: the seconds at full energy are one unbroken stretch.
            val full = e.indices.filter { e[it].second == 1f }
            assertEquals(full.size, full.last() - full.first() + 1, "one peak (seed $seed)")
            assertTrue(e.filter { it.first == Phase.SAVASANA }.all { it.second <= 0.12f })
            assertTrue(e.takeLast(45).all { it.second == 0f }, "home on the tonic before the closing bowls")
        }
    }

    @Test
    fun yinAndGentleStayLow() {
        for (seed in 1..20) {
            assertTrue(run(Style.YIN, Focus.BALANCED, seed).maxOf { it.second } < Energy.NEUTRAL)
            assertTrue(run(Style.HATHA, Focus.GENTLE, seed).maxOf { it.second } < 0.75f)
        }
    }

    private fun rms(preset: MusicPreset, energy: Float, options: MusicOptions = MusicOptions(dynamics = true)): Double {
        val sr = 24000
        val mixer = Mixer(sr, seed = 1)
        mixer.energy = energy
        mixer.startMusic(preset, fadeSec = 0.5, options = options, seed = 99L)
        val out = FloatArray(sr * 2 * 90)
        mixer.render(out, sr * 90)
        var sum = 0.0
        for (v in out) { assertTrue(v.isFinite(), "$preset at $energy"); sum += v * v }
        return sqrt(sum / out.size)
    }

    @Test
    fun everyPresetIsFullerAtHighEnergyThanAtLow() {
        for (preset in MusicPreset.playable) {
            val low = rms(preset, 0f); val high = rms(preset, 1f)
            assertTrue(low > 0.0, "$preset still sounds at energy 0")
            assertTrue(high > low * 1.15, "$preset: $low at energy 0, $high at energy 1")
        }
    }

    @Test
    fun withoutDynamicsTheEnergyIsIgnored() {
        for (preset in MusicPreset.playable)
            assertEquals(rms(preset, 0f, MusicOptions()), rms(preset, 1f, MusicOptions()), "$preset")
    }
}
