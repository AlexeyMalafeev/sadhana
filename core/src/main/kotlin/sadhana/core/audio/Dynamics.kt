package sadhana.core.audio

/**
 * Energy: how full the music is, from 0 (bare, at rest on the tonic) to 1 (its fullest). Each
 * preset decides what that means for its own material: how often it plays, how bright and how
 * high, which layers sound. See `docs/audio.md`, Ebb and flow.
 */
object Energy {
    /** At this value every preset plays exactly as it did before energy existed. */
    const val NEUTRAL = 0.5f
    /** Below this a preset comes home: the harmony returns to the tonic and the melody rests. */
    const val HOME = 0.1f
    /** Above this a preset adds what it plays at no other time. */
    const val PEAK = 0.85f
}

/** A factor that is [lo] at energy 0, exactly 1 at [Energy.NEUTRAL] and [hi] at energy 1. */
internal fun energyScale(e: Float, lo: Double, hi: Double): Double =
    if (e < Energy.NEUTRAL) lo + (1.0 - lo) * (e / Energy.NEUTRAL)
    else 1.0 + (hi - 1.0) * ((e - Energy.NEUTRAL) / (1f - Energy.NEUTRAL))

internal fun Music.eScale(lo: Double, hi: Double): Double = energyScale(energy, lo, hi)
internal fun Music.eGain(lo: Double, hi: Double): Float = energyScale(energy, lo, hi).toFloat()
internal val Music.atHome get() = energy < Energy.HOME
internal val Music.atPeak get() = energy > Energy.PEAK

/**
 * Moves the energy when [MusicOptions.dynamics] is on. On its own (the Listening Room) it is a
 * slow wave: two sines of 6–10 and 3–5 minutes, between about 0.15 and 0.85, starting low and
 * rising, with a rare event every 12–25 minutes (the first after 6–14): a bloom to full energy,
 * or now and then a hush down to the tonic, each about a minute and a half long. Given a value
 * to follow (a practice), it adds only a small ripple to it, so long holds don't stand still.
 * Everything comes from the seed, so a piece played again in the Listening Room moves the same way.
 */
internal class EnergyWave(seed: Long) {
    private val rng = Rng(seed xor 0x1F83D9ABFB41BD6BL)
    private val slow = Lfo(rng.range(360.0, 600.0), rng.range(0.6, 0.8))
    private val mid = Lfo(rng.range(180.0, 300.0), rng.d())
    private var t = 0.0
    private var eventAt = rng.range(360.0, 840.0)
    private var bloom = true
    private var value = Float.NaN

    /** Advances by [sec] and returns the energy; [follow] is the value to follow, or NaN for the wave alone. */
    fun step(sec: Double, follow: Float): Float {
        t += sec
        val a = slow.step(sec)
        val b = mid.step(sec)
        val target = if (follow.isNaN()) {
            var e = 0.5 + 0.24 * a + 0.11 * b
            if (t >= eventAt) {
                val x = (t - eventAt) / EVENT_SEC
                if (x >= 1.0) {
                    eventAt = t + rng.range(720.0, 1500.0)
                    bloom = rng.chance(0.7)
                } else {
                    val bump = 0.5 - 0.5 * kotlin.math.cos(2 * kotlin.math.PI * x)
                    e = if (bloom) e + (1.0 - e) * bump else e * (1.0 - bump)
                }
            }
            e.toFloat()
        } else {
            (follow + 0.07 * b * minOf(1f, follow / 0.3f)).toFloat().coerceIn(0f, 1f)
        }
        // Glide: about six seconds to get most of the way, so a new pose never jolts the music.
        value = if (value.isNaN()) target else value + (target - value) * (sec / 6.0).toFloat().coerceAtMost(1f)
        return value
    }

    private companion object { const val EVENT_SEC = 90.0 }
}
