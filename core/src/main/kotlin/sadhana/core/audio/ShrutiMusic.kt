package sadhana.core.audio

/**
 * A shruti box: free reeds on Sa, Pa and upper Sa (with a quiet low Sa), each a pair of reeds
 * a few cents apart for the harmonium's beating, breathing with the bellows. The bellows push
 * every 5–7 s, so the drone swells and eases but never stops; a little air hiss rides on each
 * push. Every minute or so the upper reed is closed or opened, and now and then Pa gives way
 * to Ma for a while.
 */
class ShrutiMusic(private val sr: Int, seed: Long) : Music {
    private val rng = Rng(seed)
    override val root: Int = rng.pick(listOf(48, 49, 50, 51, 52))

    private fun reed(midi: Int, level: Float, pan: Float, attack: Double) = PadVoice(sr, midiToHz(midi.toDouble()),
        listOf(OscSpec(Wave.SAW, 1.0, 0.5f), OscSpec(Wave.SAW, cents(rng.range(3.0, 6.0)), 0.5f), OscSpec(Wave.TRIANGLE, 2.0, 0.15f)),
        level = level, pan = pan, send = 0.35f, cutoff = 1600.0, q = 0.9, attackSec = attack, rng = rng)

    private val sa = reed(root, 0.15f, -0.15f, 4.0)
    private val lowSa = reed(root - 12, 0.088f, 0f, 6.0)
    private var pa = reed(root + 7, 0.105f, 0.2f, 5.0)
    private var upper: PadVoice? = reed(root + 12, 0.07f, 0.1f, 8.0)
    private val fading = mutableListOf<PadVoice>()

    private val air = Svf()
    private val noise = Rng(rng.nextLong())

    private var pushPhase = 0.0
    private var pushLen = rng.range(5.0, 7.0)
    private var bellows = 0.7f
    private var t = 0L
    private var nextUpper = sec(rng.range(50.0, 90.0))
    private var nextMa = sec(rng.range(120.0, 200.0))
    private var onMa = false

    private fun sec(s: Double) = (s * sr).toLong()

    override fun render(b: Bus, n: Int) {
        val s = n.toDouble() / sr
        if (t >= nextUpper) {
            val u = upper
            if (u != null) { u.release(8.0); fading += u; upper = null } else upper = reed(root + 12, 0.07f, 0.1f, 8.0)
            nextUpper = t + sec(rng.range(50.0, 100.0))
        }
        if (t >= nextMa) {
            onMa = !onMa
            pa.release(6.0); fading += pa
            pa = reed(root + if (onMa) 5 else 7, 0.105f, 0.2f, 6.0)
            nextMa = t + sec(if (onMa) rng.range(40.0, 70.0) else rng.range(150.0, 240.0))
        }

        // The bellows: a quick push to full, then a slow sag, repeated with a little irregularity.
        pushPhase += s / pushLen
        if (pushPhase >= 1.0) { pushPhase -= 1.0; pushLen = rng.range(5.0, 7.0) }
        val target = if (pushPhase < 0.15) 1f else (1f - 0.3f * ((pushPhase - 0.15) / 0.85).toFloat())
        bellows += (target - bellows) * 0.08f
        val swell = 0.8f + 0.2f * bellows
        val cut = 1300.0 + 600.0 * bellows
        sa.level = 0.15f * swell; lowSa.level = 0.088f * swell; pa.level = 0.105f * swell
        upper?.level = 0.07f * swell
        sa.cutoff = cut; lowSa.cutoff = cut; pa.cutoff = cut; upper?.cutoff = cut

        sa.render(b, n); lowSa.render(b, n); pa.render(b, n); upper?.render(b, n)
        fading.renderAll(b, n)

        air.set(2400.0, 0.8, sr)
        val airGain = 0.006f * bellows * bellows
        for (i in 0 until n) {
            air.process(noise.bipolar())
            val y = air.band * airGain
            b.l[i] += y; b.r[i] += y
        }
        t += n
    }
}
