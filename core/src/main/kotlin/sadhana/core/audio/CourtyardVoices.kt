package sadhana.core.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

internal enum class Part { DRONE, GUITAR, BASS, LUTE, FLUTE, BOW, TABLA, CAJON, SHAKER }

/** A pluck excites fewer upper harmonics near the middle of a string. Two
 * slightly detuned courses give the lead its shimmer. Damp at the next note. */
internal class PickedString(
    sr: Int, hz: Double, part: Part, hold: Int, level: Float, pan: Float, at: Int, rng: Rng, from: Double = 1.0,
) : Voice(at) {
    private val bass = part == Part.BASS
    private val lead = part == Part.LUTE
    private val point = rng.range(.13, .22) * PI
    private val count = minOf(if (bass) 7 else 13, (sr * .42 / hz).toInt())
    private val phase = FloatArray(count) { rng.f() }
    private val second = phase.copyOf()
    private val detune = cents(rng.range(2.2, 4.5)).toFloat()
    private val step = FloatArray(count) { (hz * (it + 1) * (1 + .000022 * it * it) / sr).toFloat() }
    private val amplitude = FloatArray(count) {
        val k = it + 1.0
        val wood = 1 + .32 * exp(-((hz * k - 205) / 58).pow(2))
        (wood * abs(sin(k * point)) / (sin(point) * k.pow(if (bass) 1.85 else if (lead) 1.15 else 1.22))).toFloat()
    }
    private val decay = FloatArray(count) {
        exp(-(if (bass) 1.5 else if (lead) 1.85 else 2.55) * (it + 1.0).pow(.56) / sr).toFloat()
    }
    private var bend = (from - 1.0).toFloat()
    private val settle = exp(-33.0 / sr).toFloat()
    private val attack = sr * (if (bass) .011f else .004f)
    private val release = (sr * if (lead) .14 else .065).toInt()
    private val duration = hold + release
    private val gains = panGains(pan)
    private val volume = level * if (lead) .5f else 1f
    private val noise = Rng(rng.nextLong())
    private val loss = exp(-129.0 / sr).toFloat()
    private var pick = if (bass) .04f else .46f
    private var age = 0
    override val done get() = age >= duration

    override fun render(b: Bus, n: Int) {
        forEachSample(n) { i ->
            if (done) return
            var sample = noise.bipolar() * pick
            pick *= loss
            bend *= settle
            for (j in 0 until count) {
                val p = phase[j] + step[j] * (1 + bend)
                phase[j] = if (p >= 1) p - 1 else p
                var tone = SineTable.at(phase[j])
                if (lead) {
                    val q = second[j] + step[j] * detune * (1 + bend)
                    second[j] = if (q >= 1) q - 1 else q
                    tone += SineTable.at(second[j])
                }
                sample += tone * amplitude[j]
                amplitude[j] *= decay[j]
            }
            val y = sample * volume * minOf(1f, age / attack, (duration - age).toFloat() / release)
            val l = y * gains.first
            val r = y * gains.second
            val send = if (bass) .11f else if (lead) .46f else .29f
            b.l[i] += l; b.r[i] += r; b.sl[i] += send * l; b.sr[i] += send * r
            age++
        }
    }
}

/** Short filtered brushes for the shaker, fingertip taps and the slap of the box. */
internal class Brush(sr: Int, part: Part, private val gain: Float, at: Int, private val rng: Rng) : Voice(at) {
    private val shake = part == Part.SHAKER
    private val length = (sr * when (part) {
        Part.SHAKER -> .122
        Part.CAJON -> .093
        else -> .027
    }).toInt()
    private val attack = if (shake) length / 5 else length / 24
    private val colour = (1 - exp(-2 * PI * (if (shake) 6800 else 3300) / sr)).toFloat()
    private val loss = exp(-5.0 / length).toFloat()
    private var age = 0
    private var low = 0f
    private var envelope = 1f
    override val done get() = age >= length
    override fun render(b: Bus, n: Int) {
        forEachSample(n) { i ->
            if (done) return
            val x = rng.bipolar()
            low += colour * (x - low)
            val y = (if (shake) x - low else low) * gain * envelope * minOf(1f, age.toFloat() / attack)
            b.l[i] += y * if (shake) .51f else .76f
            b.r[i] += y * if (shake) .84f else .65f
            b.sl[i] += y * .14f; b.sr[i] += y * .14f
            if (age++ >= attack) envelope *= loss
        }
    }
}
