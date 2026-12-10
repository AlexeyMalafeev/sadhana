package sadhana.core.audio

import kotlin.math.exp

/** A separate player so adding tabla never advances the lead instrument's random sequence. */
internal class WithTabla(
    private val music: Music, private val preset: MusicPreset, private val sr: Int, seed: Long,
    private val flute: BansuriMusic?,
) : Music by music {
    var resting = false
    private val rng = Rng(seed xor 0x517CC1B727220A95L)
    private val tonic = midiToHz(root.toDouble())
    private val treble = if (tonic < 180) tonic * 2 else tonic
    private val bass = treble / 4
    private val strokes = mutableListOf<TablaStroke>()
    // Night uses the same truncated beat length and start offset as NightMusic, even on long plays.
    private val beat = when (preset) {
        MusicPreset.NIGHT -> NightMusic.beatSamples(sr)
        MusicPreset.SHRUTI -> (sr * (60.0 / rng.range(34.0, 41.0))).toLong()
        else -> (sr * (60.0 / rng.range(43.0, 50.0))).toLong()
    }
    private val entrance = when (preset) {
        MusicPreset.NIGHT -> NightMusic.firstBar(sr) + 8 * beat
        MusicPreset.SHRUTI -> 12L * sr
        else -> 60L * sr
    }
    private val rhythm = if (preset == MusicPreset.NIGHT) Tala.KEHARWA else Tala.DADRA
    private val firstVariation = rng.int(3)
    private var time = 0L
    private var next = entrance
    private var step = 0
    private var cycle = 0
    private var density = 0

    override fun render(b: Bus, n: Int) {
        music.render(b, n)
        while (next < time + n) {
            // Change the texture on a cycle boundary. Never move the underlying pulse.
            if (step == 0) density = rhythm.density(cycle, energy)
            if (!resting && energy > 0.18f) play((next - time).toInt())
            if (++step == rhythm.beats) {
                step = 0
                cycle++
            }
            next += beat
        }
        if (resting) strokes.removeAll { it.pending }
        strokes.renderAll(b, n)
        time += n
    }

    private fun play(delay: Int) {
        val main = rhythm.main(step, density) ?: return
        val lift = ((energy - 0.18f) / 0.82f).toDouble()
        val fade = 0.65 + 0.35 * ((next - entrance).toDouble() / (16 * sr)).coerceAtMost(1.0)
        val gain = (fade * (0.42 + lift * 0.78) * rng.range(0.82, 1.08)).toFloat()
        val accent = when (step) {
            0 -> 1f
            rhythm.beats / 2 -> 0.84f
            else -> 0.76f
        }
        strike(main, gain * accent, delay)

        // Repeat each set of decorations twice. Leave the flute more space until its held ending.
        val variation = (firstVariation + cycle / 2) % 3
        val extra = rhythm.between(step, density, variation) ?: return
        val strength = if (flute?.atPhraseEnd == false) 0.38f else 0.55f
        strike(extra, gain * strength, delay + (beat / 2).toInt())
    }

    private fun strike(bol: Bol, gain: Float, delay: Int) {
        // Both hands land together on a combined stroke.
        val at = delay + (rng.range(0.0, 0.012) * sr).toInt()
        if (bol == Bol.DHA || bol == Bol.DHIN || bol == Bol.GE || bol == Bol.KE) {
            strokes += TablaStroke(sr, bass, true, bol == Bol.KE, gain, at, Rng(rng.nextLong()))
        }
        if (bol != Bol.GE && bol != Bol.KE) {
            strokes += TablaStroke(sr, treble, false, bol == Bol.TI, gain, at, Rng(rng.nextLong()),
                rim = bol == Bol.NA || bol == Bol.DHA)
        }
    }
}

/** Spoken names for the strokes. Dha and Dhin use both hands, Ge and Ke the bass alone. */
internal enum class Bol { DHA, DHIN, GE, KE, NA, TIN, TI }

/** Keep the basic pattern (theka) intact through the middle of each rise and fall. */
internal enum class Tala(private vararg val pattern: Bol) {
    KEHARWA(Bol.DHA, Bol.GE, Bol.NA, Bol.TI, Bol.NA, Bol.KE, Bol.DHIN, Bol.NA),
    DADRA(Bol.DHA, Bol.DHIN, Bol.NA, Bol.DHA, Bol.TIN, Bol.NA);

    val beats get() = pattern.size

    fun density(cycle: Int, energy: Float): Int {
        val ceiling = when {
            energy <= 0.18f -> -1
            energy < 0.26f -> 1
            energy < 0.32f -> 2
            energy < 0.40f -> 3
            else -> 4
        }
        return minOf(arc[cycle % arc.size], ceiling)
    }

    fun main(step: Int, density: Int): Bol? = when {
        density < 0 -> null
        density == 0 -> if (step == 0) Bol.GE else null
        density == 1 && step % (beats / 2) != 0 -> null
        else -> pattern[step]
    }

    fun between(step: Int, density: Int, variation: Int): Bol? {
        if (density < 3 || (density == 3 && step % 2 == 0)) return null
        // A small change at the end of each group leads back to the same downbeat.
        return when {
            step == beats - 1 -> when (variation) {
                0 -> Bol.TI
                1 -> Bol.KE
                else -> null
            }
            step == beats / 2 - 1 && variation == 1 -> Bol.NA
            step % 2 == 0 -> Bol.TI
            else -> Bol.KE
        }
    }

    private companion object {
        val arc = intArrayOf(0, 1, 2, 3, 4, 4, 4, 4, 4, 3, 2, 1, 0, -1)
    }
}

/** Damped membrane modes and a short, filtered fingertip sound. The bass skin bends under
 * palm pressure, then settles back towards the tonic. Muting shortens the higher drum's ring. */
private class TablaStroke(
    private val sr: Int, hz: Double, low: Boolean, muted: Boolean, gain: Float, delay: Int, private val rng: Rng,
    rim: Boolean = false,
) : Voice(delay) {
    private val ratios = if (low) BASS else TREBLE
    private val phase = FloatArray(ratios.size) { rng.f() }
    private val inc = FloatArray(ratios.size) { (hz * ratios[it] / sr).toFloat() }
    private val amp = (if (low) BASS_GAIN else TREBLE_GAIN).copyOf()
    private val duration = rng.range(0.88, 1.12) * when {
        muted -> 0.24
        low -> 1.65
        rim -> 0.65
        else -> 1.05
    }
    private fun decay(seconds: Double) = exp(-6.908 / (sr * seconds)).toFloat()
    private val loss = FloatArray(ratios.size) { decay(duration / (1 + it * 0.48)) }
    private val bend = if (low && !muted) rng.range(-0.08, 0.13).toFloat() else 0f
    private var pressure = 1f
    private var release = 1f
    private val pressRate = decay(0.19)
    private val releaseRate = decay(1.45)
    private var finger = if (muted) 0.5f else 0.24f
    private val fingerLoss = decay(0.085)
    private val colour = (1 - exp(-2.0 * Math.PI * (if (low) 850 else 1650) / sr)).toFloat()
    private var noise = 0f
    private val level = gain * if (low) 0.25f else if (muted) 0.13f else 0.17f
    private val pan = panGains(if (low) -0.13f else 0.13f)
    private val attack = 1f / (sr * 0.004f)
    private var env = 0f
    private var remaining = (sr * duration * 1.5).toInt()
    val pending get() = delay > 0
    override val done get() = remaining <= 0

    override fun render(b: Bus, n: Int) {
        forEachSample(n) { i ->
            val pitch = 1f + 0.045f * pressure + bend * (release - pressure)
            pressure *= pressRate
            release *= releaseRate
            noise += colour * (rng.bipolar() - noise)
            var x = noise * finger
            finger *= fingerLoss
            for (k in phase.indices) {
                val p = phase[k] + inc[k] * pitch
                phase[k] = if (p >= 1f) p - 1f else p
                x += amp[k] * SineTable.at(phase[k])
                amp[k] *= loss[k]
            }
            env = minOf(1f, env + attack)
            val y = x * env * level
            val l = y * pan.first
            val r = y * pan.second
            b.l[i] += l; b.r[i] += r
            b.sl[i] += l * 0.24f; b.sr[i] += r * 0.24f
            remaining--
        }
    }

    private companion object {
        val BASS = doubleArrayOf(1.0, 2.01, 3.04, 4.17, 5.42)
        val TREBLE = doubleArrayOf(1.0, 1.997, 3.01, 4.03, 5.08, 6.37)
        // Let the pitch bend carry on speakers that lose the low fundamental.
        val BASS_GAIN = floatArrayOf(1f, 0.78f, 0.55f, 0.26f, 0.11f)
        val TREBLE_GAIN = floatArrayOf(0.66f, 0.67f, 0.42f, 0.24f, 0.13f, 0.06f)
    }
}
