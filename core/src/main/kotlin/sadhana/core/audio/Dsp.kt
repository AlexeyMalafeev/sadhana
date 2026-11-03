package sadhana.core.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

internal const val TWO_PI_F = (2 * PI).toFloat()

fun midiToHz(m: Double): Double = 440.0 * 2.0.pow((m - 69.0) / 12.0)

/** xorshift64*: fast, allocation-free randomness for the audio thread. */
class Rng(seed: Long) {
    private var s = if (seed == 0L) 0x9E3779B97F4A7C15uL.toLong() else seed

    fun nextLong(): Long {
        s = s xor (s ushr 12); s = s xor (s shl 25); s = s xor (s ushr 27)
        return s * 2685821657736338717L
    }

    /** Uniform in [0, 1). */
    fun f(): Float = (nextLong() ushr 40).toFloat() / (1 shl 24).toFloat()
    fun d(): Double = (nextLong() ushr 11).toDouble() / (1L shl 53).toDouble()
    fun bipolar(): Float = f() * 2f - 1f
    fun range(a: Double, b: Double) = a + (b - a) * d()
    fun int(n: Int): Int = (d() * n).toInt().coerceIn(0, n - 1)
    fun chance(p: Double) = d() < p
    fun <T> pick(list: List<T>): T = list[int(list.size)]
}

/** Sine by table lookup with linear interpolation; phase in cycles [0, 1). */
object SineTable {
    private const val SIZE = 4096
    private val table = FloatArray(SIZE + 1) { sin(2 * PI * it / SIZE).toFloat() }

    fun at(phase: Float): Float {
        val x = phase * SIZE
        val i = x.toInt() and (SIZE - 1)
        val frac = x - x.toInt()
        return table[i] + (table[i + 1] - table[i]) * frac
    }
}

/** Waveforms for [Osc]. */
enum class Wave { SINE, SAW, TRIANGLE }

/** One oscillator with polyBLEP anti-aliasing for the saw. Phase in cycles. */
class Osc(var hz: Double, val wave: Wave, startPhase: Float = 0f) {
    private var phase = startPhase

    fun next(sr: Int): Float {
        val inc = (hz / sr).toFloat()
        phase += inc
        if (phase >= 1f) phase -= 1f
        return when (wave) {
            Wave.SINE -> SineTable.at(phase)
            Wave.TRIANGLE -> if (phase < 0.5f) 4f * phase - 1f else 3f - 4f * phase
            Wave.SAW -> 2f * phase - 1f - polyBlep(phase, inc)
        }
    }

    private fun polyBlep(t: Float, dt: Float): Float = when {
        t < dt -> { val x = t / dt; x + x - x * x - 1f }
        t > 1f - dt -> { val x = (t - 1f) / dt; x * x + x + x + 1f }
        else -> 0f
    }
}

/** Zavalishin's topology-preserving state-variable filter. Set coefficients per block. */
class Svf {
    private var g = 0f
    private var k = 1f
    private var a1 = 0f
    private var a2 = 0f
    private var a3 = 0f
    private var ic1 = 0f
    private var ic2 = 0f
    var band = 0f
        private set

    fun set(cutoffHz: Double, q: Double, sr: Int) {
        val fc = cutoffHz.coerceIn(20.0, sr * 0.45)
        g = tan(PI * fc / sr).toFloat()
        k = (1.0 / q).toFloat()
        a1 = 1f / (1f + g * (g + k))
        a2 = g * a1
        a3 = g * a2
    }

    /** Returns the lowpass output; the bandpass output is left in [band]. */
    fun process(x: Float): Float {
        val v3 = x - ic2
        val v1 = a1 * ic1 + a2 * v3
        val v2 = ic2 + a2 * ic1 + a3 * v3
        ic1 = 2f * v1 - ic1
        ic2 = 2f * v2 - ic2
        band = v1
        return v2
    }
}

/**
 * An envelope that glides exponentially towards its target: attack to 1, release to 0.
 * Times are roughly the time to get within 5% of the target.
 */
class Env(private val sr: Int) {
    var value = 0f
        private set
    private var target = 0f
    private var coef = 0f
    var releasing = false
        private set

    fun attack(sec: Double) { target = 1f; coef = rate(sec); releasing = false }
    fun release(sec: Double) { target = 0f; coef = rate(sec); releasing = true }

    fun next(): Float { value += (target - value) * coef; return value }

    val finished get() = releasing && value < 1e-4f

    private fun rate(sec: Double) = (1.0 - exp(-3.0 / (maxOf(sec, 0.001) * sr))).toFloat()
}

/** A slow sine LFO, evaluated per block. */
class Lfo(periodSec: Double, phase: Double = 0.0) {
    private val inc = 1.0 / periodSec
    private var ph = phase

    /** Advance by [sec] seconds and return a value in [-1, 1]. */
    fun step(sec: Double): Double { ph = (ph + inc * sec) % 1.0; return sin(2 * PI * ph) }
}

/** Equal-power pan gains for pan in [-1, 1]. */
internal fun panGains(pan: Float): Pair<Float, Float> {
    val a = (pan + 1f) * (PI.toFloat() / 4f)
    return kotlin.math.cos(a) to kotlin.math.sin(a)
}
