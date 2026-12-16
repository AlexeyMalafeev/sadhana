package sadhana.core.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** The harp has one string per note. The piano has a slightly mistuned pair and softer hammers. */
internal fun choirPluck(sr: Int, hz: Double, harp: Boolean, level: Float, pan: Float, delay: Int, rng: Rng, decaySec: Double? = null): Voice {
    val count = min(if (harp) 12 else 8, (sr * .45 / hz).toInt())
    val ratios = DoubleArray(count) {
        val k = it + 1.0
        k * (1 + (if (harp) .000013 else .000047) * (k * k - 1))
    }
    val amps = if (harp) FloatArray(count) {
        val k = it + 1.0
        (abs(sin(k * .23 * PI)) / (.66 * k.pow(1.27))).toFloat()
    } else floatArrayOf(1f, .43f, .18f, .091f, .051f, .03f, .014f, .009f).copyOf(count)
    val decay = decaySec ?: ((if (harp) 10.8 else 12.0) * (260 / hz).pow(.35))
    return BellVoice(sr, hz, ratios, amps, DoubleArray(count) { decay / (it + 1.0).pow(.60) },
        if (harp) null else DoubleArray(count) { hz * ratios[it] * .00095 },
        level, pan, .61f, strike = .042f, delaySamples = delay, rng = rng, attackSec = if (harp) .005 else .018, attackSpread = if (harp) null else 0f)
}

/** One player. Build one period of the bowed string at note onset so a whole section can
 * play with independent vibrato without evaluating dozens of harmonics per sample. */
internal class BowedVoice(
    sr: Int, hz: Double, seconds: Double, private val solo: Boolean, level: Float, pan: Float,
    delaySamples: Int, private val rng: Rng,
) : Voice(delaySamples) {
    private val wave = FloatArray(513)
    private val length = (seconds * sr).toInt()
    private val attack = min(length / 3, (sr * if (solo) .54 else 2.25).toInt())
    private val release = min(length / 2, (sr * if (solo) 1.02 else 2.8).toInt())
    private val inc = (hz / sr).toFloat()
    private val vibrato = (rng.range(4.6, 5.6) / sr).toFloat()
    private val drift = (rng.range(.25, .45) / sr).toFloat()
    private val gl: Float
    private val gr: Float
    private var age = 0
    private var phase = 0f
    private var vib = rng.f()
    private var slow = rng.f()
    private var noise = 0f
    override val done get() = age >= length

    init {
        panGains(pan).let { gl = level * it.first; gr = level * it.second }
        for (k in 1..min(41, (sr * .44 / hz).toInt())) {
            val h = hz * k
            fun resonance(centre: Double, width: Double) = exp(-((h - centre) / width).pow(2))
            val amp = if (solo) {
                val body = .24 + .58 * resonance(110.0, 41.0) + 1.1 * resonance(195.0, 50.0) +
                    .84 * resonance(285.0, 74.0) + .64 * resonance(475.0, 129.0) + .32 * resonance(790.0, 170.0) +
                    .31 * resonance(1900.0, 594.0) + .19 * resonance(2700.0, 552.0)
                body / k.toDouble().pow(.91)
            } else {
                val body = .44 + .45 * resonance(490.0, 200.0) + .35 * resonance(2200.0, 650.0)
                body * rng.range(.72, 1.23) / (k.toDouble().pow(1.04) * (1 + (h / 4100).pow(2)))
            }
            val offset = (.5 + .04 * sin(k * 1.8)).toFloat()
            for (i in 0 until 512) wave[i] += amp.toFloat() * SineTable.at(offset + k * i / 512f)
        }
        val rms = sqrt(wave.sumOf { it.toDouble() * it } / 512).toFloat()
        for (i in 0 until 512) wave[i] /= rms
        wave[512] = wave[0]
    }

    override fun render(b: Bus, n: Int) {
        forEachSample(n) { i ->
            if (age >= length) return
            val swell = SineTable.at(slow)
            val bend = .0016f * swell + (.005f + .002f * swell) * SineTable.at(vib)
            phase += inc * (1f + bend)
            if (phase >= 1f) phase -= 1f
            vib += vibrato * (1f + .025f * swell)
            if (vib >= 1f) vib -= 1f
            slow += drift
            if (slow >= 1f) slow -= 1f
            val x = phase * 512
            val j = x.toInt()
            val edge = when {
                age < attack -> age.toFloat() / attack
                length - age < release -> (length - age).toFloat() / release
                else -> 1f
            }
            val env = edge * edge * (3 - 2 * edge) * (.74f + .23f * SineTable.at(.5f * age / length) + .055f * swell)
            if (solo) noise += .18f * (rng.bipolar() - noise)
            val y = (wave[j] + (wave[j + 1] - wave[j]) * (x - j) + .075f * noise) * env
            b.l[i] += y * gl
            b.r[i] += y * gr
            b.sl[i] += y * gl * .61f
            b.sr[i] += y * gr * .61f
            age++
        }
    }
}
