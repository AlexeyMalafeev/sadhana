package sadhana.core.audio

/**
 * Ambient drone: a low ground (tonic, fifth, octave) through a slowly breathing filter, three
 * pad voices drifting between chord tones of the current mode, faint high shimmer, sparse bells
 * and wind. Every couple of minutes the ground moves to a neighbouring degree and back.
 */
class DroneMusic(private val sr: Int, seed: Long, pure: Boolean = false, private val harmony: MixHarmony? = null) : Music {
    private val rng = Rng(seed)
    override var energy = Energy.NEUTRAL
    override val root: Int = rng.pick(listOf(38, 40, 41, 43, 45)).let { harmony?.root?.minus(12) ?: it }
    private val chosen = rng.pick(MODES)
    override val scaleName = harmony?.raga?.name ?: chosen.label
    private val mode = harmony?.scale ?: chosen.notes
    /** Chords are tuned against the ground they stand on, the ground against the tonic. */
    private val tuning = Tuning(root, pure)

    private var groundDegree = 0
    private val ground = mutableListOf<PadVoice>()
    private val pads = arrayOfNulls<PadVoice>(3)
    private val fading = mutableListOf<PadVoice>()
    private val shimmer = mutableListOf<PadVoice>()
    private val bells = mutableListOf<Voice>()
    private val wind = WindVoice(sr, rng.nextLong(), level = 0.035f, send = 0.6f)

    private val cutLfo = Lfo(47.0, rng.d())
    private val breathLfo = Lfo(13.0, rng.d())
    private val padLfo = Lfo(31.0, rng.d())

    private var t = 0L
    private var nextGround = sec(rng.range(100.0, 170.0))
    private var nextPad = sec(10.0)
    private var nextBell = sec(rng.range(12.0, 25.0))
    private var nextShimmer = sec(rng.range(5.0, 15.0))

    init {
        startGround(attack = 9.0)
        for (i in pads.indices) pads[i] = padVoice(pickPadNote(), attack = 10.0 + i * 5.0)
    }

    private fun sec(s: Double) = (s * sr).toLong()

    private fun degree(d: Int): Int = mode[Math.floorMod(d, mode.size)] + 12 * Math.floorDiv(d, mode.size)

    private fun startGround(attack: Double) {
        val base = root + degree(groundDegree)
        val saws = listOf(OscSpec(Wave.SAW, cents(-6.0), 0.4f), OscSpec(Wave.SAW, 1.0, 0.4f), OscSpec(Wave.SAW, cents(7.0), 0.4f))
        // Phone speakers barely reproduce the fundamentals, so the filter lets enough harmonics through.
        ground += PadVoice(sr, tuning.hz(base), saws + OscSpec(Wave.SINE, 0.5, 0.25f),
            level = 0.12f, pan = -0.1f, send = 0.35f, cutoff = 650.0, attackSec = attack, rng = rng)
        ground += PadVoice(sr, tuning.hz(base + (harmony?.second ?: 7), base), saws, level = 0.08f, pan = 0.25f, send = 0.4f, cutoff = 650.0, attackSec = attack * 1.3, rng = rng)
        ground += PadVoice(sr, tuning.hz(base + 12, base), saws, level = 0.07f, pan = -0.3f, send = 0.5f, cutoff = 650.0, attackSec = attack * 1.6, rng = rng)
        ground += PadVoice(sr, tuning.hz(base + 12 + (harmony?.second ?: 7), base), listOf(OscSpec(Wave.TRIANGLE, 1.0, 1f)), level = 0.03f, pan = 0.4f, send = 0.6f,
            cutoff = 2000.0, attackSec = attack * 2.0, rng = rng)
    }

    private fun pickPadNote(): Int {
        // Chord tones (1, 3, 5, 7, 9) built on the current ground degree, in the middle register.
        val tones = listOf(0, 2, 4, 6, 8).map { root + degree(groundDegree + it) }
        val taken = pads.filterNotNull().map { (it.tag) }
        val options = (12..padTop() step 1).map { root + it }.filter { m -> tones.any { Math.floorMod(m - it, 12) == 0 } }
            .filter { m -> taken.none { kotlin.math.abs(it - m) < 2 } }
        return if (options.isEmpty()) root + 19 else rng.pick(options)
    }

    /** The pads' ceiling, in semitones above the root: lower when the energy is low, higher at the peak. */
    private fun padTop() = if (energy < 0.3f) 26 else if (atPeak) 41 else 36

    private fun padVoice(midi: Int, attack: Double): PadVoice {
        val specs = listOf(OscSpec(Wave.TRIANGLE, cents(-8.0), 0.6f), OscSpec(Wave.SAW, cents(8.0), 0.25f), OscSpec(Wave.SINE, 1.0, 0.5f))
        return PadVoice(sr, tuning.hz(midi, root + degree(groundDegree)), specs, level = 0.075f, pan = rng.range(-0.7, 0.7).toFloat(),
            send = 0.6f, cutoff = 1100.0, attackSec = attack, rng = rng).also { it.tag = midi }
    }

    override fun render(b: Bus, n: Int) {
        if (harmony != null) {
            val cut = 650.0 + 250.0 * cutLfo.step(n.toDouble() / sr)
            ground.forEach { it.cutoff = cut }
            ground.renderAll(b, n)
            return
        }
        val s = n.toDouble() / sr
        // At low energy the ground stays on the tonic, and comes home early if it is away.
        if (atHome && groundDegree != 0) nextGround = t
        if (t >= nextGround && groundDegree == 0 && energy < 0.25f) nextGround = t + sec(15.0)
        if (t >= nextGround) {
            // Wander to a neighbouring degree (IV, V, VI or VII), then come home.
            groundDegree = if (groundDegree != 0) 0 else rng.pick(listOf(3, 4, 5, -1))
            ground.forEach { it.release(12.0); fading += it }
            ground.clear()
            startGround(attack = 12.0)
            nextGround = t + sec(if (groundDegree == 0) rng.range(120.0, 200.0) else rng.range(50.0, 90.0))
            nextPad = t + sec(3.0)
        }
        if (t >= nextPad) {
            val i = rng.int(pads.size)
            pads[i]?.let { it.release(10.0); fading += it }
            pads[i] = padVoice(pickPadNote(), attack = rng.range(8.0, 12.0))
            nextPad = t + sec(rng.range(9.0, 18.0))
        }
        if (t >= nextShimmer) {
            if (shimmer.size < (if (atPeak) 5 else 3) && energy >= 0.3f) {
                val m = root + 36 + degree(groundDegree + rng.pick(listOf(0, 2, 4, 7)))
                shimmer += PadVoice(sr, tuning.hz(m, root + degree(groundDegree)), listOf(OscSpec(Wave.SINE, 1.0, 1f)), level = 0.012f,
                    pan = rng.range(-0.9, 0.9).toFloat(), send = 0.85f, cutoff = 8000.0, attackSec = 14.0,
                    holdSamples = sec(rng.range(10.0, 30.0)).toInt(), autoReleaseSec = 14.0, rng = rng)
            }
            nextShimmer = t + sec(rng.range(12.0, 30.0) * eScale(2.0, 0.5))
        }
        if (t >= nextBell) {
            if (energy >= 0.2f) {
                val pent = listOf(0, 1, 2, 4, 5).map { root + 36 + degree(it) } + (root + 48)
                bells += bell(sr, tuning.hz(rng.pick(pent)), 0.05f, rng.range(-0.7, 0.7).toFloat(), 0.75f, rng)
                if (rng.chance(0.35 * eScale(0.0, 2.0))) bells += bell(sr, tuning.hz(rng.pick(pent)), 0.035f, rng.range(-0.7, 0.7).toFloat(), 0.75f, rng,
                    delay = sec(rng.range(0.5, 1.4)).toInt())
            }
            nextBell = t + sec(rng.range(10.0, 32.0) * eScale(2.5, 0.6))
        }

        val cut = (650.0 + 250.0 * cutLfo.step(s) + 90.0 * breathLfo.step(s)) * eScale(0.75, 1.25)
        ground.forEach { if (it.cutoff < 1500.0) it.cutoff = cut }
        val padCut = (1400.0 + 400.0 * padLfo.step(s)) * eScale(0.7, 1.3)
        val padLevel = 0.075f * eGain(0.25, 1.25)
        pads.forEach { it?.cutoff = padCut; it?.level = padLevel }

        ground.renderAll(b, n)
        for (p in pads) p?.render(b, n)
        fading.renderAll(b, n)
        shimmer.renderAll(b, n)
        bells.renderAll(b, n)
        wind.render(b, n)
        t += n
    }
}
