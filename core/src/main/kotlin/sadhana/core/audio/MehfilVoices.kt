package sadhana.core.audio

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min

internal enum class Player(val pan: Float, val attack: Double, val level: Float) {
    SITAR(-.27f, .006, .103f), FLUTE(.24f, .096, .095f),
    SARANGI(-.12f, .16, .073f), SAROD(.08f, .009, .128f)
}

/** Two spectra per player. Plucks lose their bright bridge harmonics first, while
 * the flute and bow open up through the attack. Pitch slides carry both spectra. */
internal class MehfilNote(
    sr: Int, player: Player, hz: Double, from: Double, duration: Int, gain: Float, delay: Int, rng: Rng,
) : Voice(delay) {
    private val bowed = player == Player.SARANGI
    private val flute = player == Player.FLUTE
    private val sustained = bowed || flute
    private val attack = min(duration / 3, (sr * player.attack).toInt()).coerceAtLeast(1)
    private val length = if (sustained) duration + attack else duration + sr
    private val release = min(length / 2, if (sustained) attack * 2 else sr)
    private val slide = min(duration / 2, (sr * rng.range(.09, .24)).toInt()).coerceAtLeast(1)
    private val bend = (from / hz - 1).toFloat()
    private val inc = (hz / sr).toFloat()
    private val rate = (rng.range(4.5, 5.7) / sr).toFloat()
    private val depth = if (bowed) .009f else if (flute) .004f else .0025f
    private val noise = Rng(rng.nextLong())
    private var breath = 0f
    private var vibrato = rng.f()
    private var phase = 0f
    private var age = 0
    private var level = player.level * gain
    private val loss = if (sustained) 1f else exp((if (player == Player.SITAR) -2.1 else -1.65) / sr).toFloat()
    private var brightness = 1f
    private val fade = exp(-4.0 / sr).toFloat()
    private val pan = panGains(player.pan)
    private val body = FloatArray(257)
    private val edge = FloatArray(257)
    override val done get() = age >= length

    init {
        val spectrum = when (player) {
            Player.SITAR -> floatArrayOf(.73f,.49f,.32f,.24f,.29f,.18f,.10f,.13f,.11f,.06f,.045f,.03f)
            Player.SAROD -> floatArrayOf(.88f,.56f,.28f,.124f,.16f,.08f,.04f,.031f)
            Player.SARANGI -> floatArrayOf(.85f,.44f,.31f,.21f,.24f,.12f,.11f,.08f,.06f,.04f)
            Player.FLUTE -> floatArrayOf(1f,.19f,.09f,.026f,.012f)
        }
        for (k in spectrum.indices) {
            if (hz * (k + 1) > sr * .4) break
            val table = if (k < 2) body else edge
            val offset = rng.f()
            for (i in 0..255) table[i] += spectrum[k] * SineTable.at(i * (k + 1) / 256f + offset)
            table[256] = table[0]
        }
    }

    override fun render(b: Bus, n: Int) {
        forEachSample(n) { i ->
            if (done) return
            val a = min(1f, age.toFloat() / attack)
            val env = a * min(1f, (length - age).toFloat() / release)
            val v = SineTable.at(vibrato)
            vibrato += rate
            if (vibrato >= 1f) vibrato--
            val glide = 1f - min(1f, age.toFloat() / slide)
            phase += inc * (1f + bend * glide * glide + depth * v * a)
            if (phase >= 1f) phase--
            val x = phase * 256f
            val j = x.toInt()
            val f = x - j
            val low = body[j] + f * (body[j + 1] - body[j])
            val high = edge[j] + f * (edge[j + 1] - edge[j])
            breath += .28f * (noise.bipolar() - breath)
            val air = if (flute) .068f else if (bowed) .033f else .075f * brightness * brightness
            val colour = if (sustained) a * (.82f + .15f * v) else .23f + brightness * (.75f + .18f * abs(v))
            val y = level * env * (low + high * colour + air * breath)
            b.l[i] += y * pan.first
            b.r[i] += y * pan.second
            b.sl[i] += y * pan.first * .48f
            b.sr[i] += y * pan.second * .48f
            level *= loss
            brightness *= fade
            age++
        }
    }
}
