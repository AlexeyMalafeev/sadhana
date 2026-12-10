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
    private var time = 0L
    private var next = entrance
    private var step = 0
    private var quietCycle = false
    private var variation = 0

    override fun render(b: Bus, n: Int) {
        music.render(b, n)
        while (next < time + n) {
            if (step == 0) {
                quietCycle = next != entrance && !quietCycle && rng.chance(if (flute != null) 0.32 else 0.16)
                variation = rng.int(3)
            }
            if (!resting && energy > 0.18f && !quietCycle) play((next - time).toInt())
            step = (step + 1) % 8
            next += beat
        }
        if (resting) strokes.removeAll { it.pending }
        strokes.renderAll(b, n)
        time += n
    }

    private fun play(delay: Int) {
        // Leave the start of a flute phrase clear. Answer its held ending or the space after it.
        val answering = flute?.atPhraseEnd ?: true
        val sparse = preset == MusicPreset.SHRUTI
        val night = preset == MusicPreset.NIGHT
        val open = step == 0 || (step == 5 && variation != 1) || (step == 3 && variation == 1) ||
            (night && step == 1 && variation == 0)
        val tap = step == 2 || step == 4 || (step == 7 && variation == 2) || (night && step == 6)
        val lift = ((energy - 0.18f) / 0.82f).toDouble()
        val fade = 0.65 + 0.35 * ((next - entrance).toDouble() / (16 * sr)).coerceAtMost(1.0)
        val gain = (fade * (0.42 + lift * 0.78) * rng.range(0.82, 1.08)).toFloat()
        val space = if (!answering) 0.22 else if (sparse) 0.68 else 1.0
        val anchor = step == 0 && (answering || next == entrance)
        if (open && (anchor || rng.chance(space * (0.42 + lift * 0.57)))) {
            strike(true, false, gain * if (step == 0) 1f else 0.8f, delay)
        }
        // Night pairs the drums on the first beat and answers with a muted fifth beat.
        val pair = step == 0 && !sparse
        val accent = night && (pair || step == 4)
        val chance = if (accent) 0.78 else space * (0.25 + lift * 0.65)
        if (energy > 0.34f && (tap || pair) && rng.chance(chance)) {
            strike(false, step == 4 || (!pair && rng.chance(0.35)), gain, delay)
        }
        if (!sparse && answering && energy > 0.65f && (step == 1 || step == 6) && rng.chance(0.38)) {
            strike(false, true, gain * 0.55f, delay + (beat / 2).toInt())
        }
    }

    private fun strike(low: Boolean, muted: Boolean, gain: Float, delay: Int) {
        val lag = (rng.range(0.0, 0.019) * sr).toInt()
        strokes += TablaStroke(sr, if (low) bass else treble, low, muted, gain, delay + lag, Rng(rng.nextLong()))
    }
}

/** Damped membrane modes and a short, filtered fingertip sound. The bass skin bends under
 * palm pressure, then settles back towards the tonic. Muting shortens the higher drum's ring. */
private class TablaStroke(
    private val sr: Int, hz: Double, low: Boolean, muted: Boolean, gain: Float, delay: Int, private val rng: Rng,
) : Voice(delay) {
    private val ratios = if (low) BASS else TREBLE
    private val phase = FloatArray(ratios.size) { rng.f() }
    private val inc = FloatArray(ratios.size) { (hz * ratios[it] / sr).toFloat() }
    private val amp = (if (low) BASS_GAIN else TREBLE_GAIN).copyOf()
    private val duration = rng.range(0.88, 1.12) * when {
        low -> 1.65
        muted -> 0.24
        else -> 1.05
    }
    private fun decay(seconds: Double) = exp(-6.908 / (sr * seconds)).toFloat()
    private val loss = FloatArray(ratios.size) { decay(duration / (1 + it * 0.48)) }
    private val bend = if (low) rng.range(-0.08, 0.13).toFloat() else 0f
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
