package sadhana.core.audio

import sadhana.core.run.Chime
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.abs

/**
 * Everything audible except speech: the music, the chimes, a shared reverb and a limiter.
 * [render] runs on the audio thread; every other method may be called from any thread.
 */
class Mixer(private val sr: Int, private val seed: Long = System.nanoTime(),
    private val onScale: ((MusicPreset, Long, MusicOptions, String) -> Unit)? = null,
) {
    @Volatile var musicVolume = 0.7f
    @Volatile var natureVolume = 0.7f
    private var natureLevel = 0f
    @Volatile var chimeVolume = 0.8f
    @Volatile var musicEnabled = true
    /** Lowers the music while the voice speaks. */
    @Volatile var ducked = false
    /**
     * What the music's energy follows when it plays with [MusicOptions.dynamics]: a value from 0
     * to 1 (the practice sets it as it goes), or NaN, the default, for a slow wave of its own.
     */
    @Volatile var energy = Float.NaN
    /** Opening and closing rests apply even when the rest of the music stays at neutral energy. */
    @Volatile var restTabla = false

    private val commands = ConcurrentLinkedQueue<() -> Unit>()
    private var music: Music? = null
    private var outgoing: Music? = null
    private var musicGain = 0f
    private var outgoingGain = 0f
    private var fadeTarget = 0f
    private var fadeRate = 0f
    private val chimes = mutableListOf<Voice>()
    private val rng = Rng(seed)
    private val musicBus = Bus(BLOCK)
    private val outBus = Bus(BLOCK)
    private val chimeBus = Bus(BLOCK)
    private val sendL = FloatArray(BLOCK)
    private val sendR = FloatArray(BLOCK)
    private val mixL = FloatArray(BLOCK)
    private val mixR = FloatArray(BLOCK)
    private val reverb = Reverb(sr, damp = REVERB_DAMP)
    private var limit = 1f
    private var musicRoot = 50
    private var musicPreset: MusicPreset? = null
    private var musicSeed = 0L
    private var wave: EnergyWave? = null

    // The nature sound: its own layer, so either can change without restarting the other.
    private var ambienceKind = Ambience.NONE
    private var ambience: Voice? = null
    private var ambienceOut: Voice? = null
    private var ambienceGain = 0f
    private var ambienceOutGain = 0f
    /** Follows [fadeTarget] like the music, but is not reset when the preset changes. */
    private var ambienceMaster = 0f

    /**
     * Starts [preset] with [ambience] under it, crossfading from whatever played before, fading
     * in over [fadeSec]. The ambience shares the music's toggle, ducking and fade-out;
     * if it is already playing it carries on undisturbed.
     *
     * [seed] decides the key, scale and every note: the same preset, seed and [options] play the
     * same piece again from its beginning. Without one the piece is new.
     */
    fun startMusic(
        preset: MusicPreset, fadeSec: Double = 8.0, ambience: Ambience = Ambience.NONE, options: MusicOptions = MusicOptions(),
        seed: Long? = null,
    ) {
        // Read the shared recording on the caller's thread before queuing playback.
        if (preset == MusicPreset.MAJESTIC || preset == MusicPreset.SHUFFLE) CorAnglais.preload()
        post {
            begin(preset, seed ?: rng.nextLong(), options, fadeSec)
            changeAmbience(ambience)
        }
    }

    /**
     * Starts the current preset again from its beginning with the same seed under [options],
     * crossfading from the old one: the same key, scale and notes, so only the options differ.
     * Does nothing if no music plays.
     */
    fun setOptions(options: MusicOptions, fadeSec: Double = 3.0) = post {
        val p = musicPreset
        if (p != null && fadeTarget > 0f) begin(p, musicSeed, options, fadeSec)
    }

    private fun begin(preset: MusicPreset, seed: Long, options: MusicOptions, fadeSec: Double) {
        outgoing = music
        outgoingGain = musicGain
        music = createMusic(preset, sr, seed, options).also {
            musicRoot = it.root
            onScale?.invoke(preset, seed, options, it.scaleName)
        }
        // The outgoing music keeps the energy it had.
        wave = if (options.dynamics) EnergyWave(seed) else null
        // One reverb serves the music, the nature sound and the chimes: its room follows the preset.
        reverb.set(preset.resolved(seed).room, REVERB_DAMP)
        musicPreset = preset
        musicSeed = seed
        musicGain = 0f
        fadeTarget = 1f
        fadeRate = rate(fadeSec)
    }

    /** Crossfades to another nature sound (or none) over about 4 s, leaving the music alone. */
    fun setAmbience(a: Ambience) = post { changeAmbience(a) }

    private fun changeAmbience(a: Ambience) {
        if (a == ambienceKind) return
        ambienceKind = a
        ambienceOut = ambience
        ambienceOutGain = ambienceGain
        ambience = createAmbience(a, sr, rng.nextLong())
        ambienceGain = 0f
    }

    fun stopMusic(fadeSec: Double = 6.0) = post { fadeTarget = 0f; fadeRate = rate(fadeSec) }

    fun chime(c: Chime) = post { chimes += makeChime(c) }

    private fun post(cmd: () -> Unit) { commands += cmd }

    private fun rate(sec: Double) = (1.0 / (maxOf(sec, 0.05) * sr / BLOCK)).toFloat()

    /** Fills [out] with [frames] interleaved stereo frames. */
    fun render(out: FloatArray, frames: Int) {
        while (true) (commands.poll() ?: break).invoke()
        var done = 0
        while (done < frames) {
            val n = minOf(BLOCK, frames - done)
            renderBlock(n)
            for (i in 0 until n) {
                out[(done + i) * 2] = mixL[i]
                out[(done + i) * 2 + 1] = mixR[i]
            }
            done += n
        }
    }

    private fun renderBlock(n: Int) {
        musicBus.clear(n); chimeBus.clear(n); outBus.clear(n)
        sendL.fill(0f, 0, n); sendR.fill(0f, 0, n)
        mixL.fill(0f, 0, n); mixR.fill(0f, 0, n)

        wave?.let { music?.energy = it.step(n.toDouble() / sr, energy) }
        // Fades move once per block: smooth enough at these speeds.
        musicGain = approach(musicGain, fadeTarget, fadeRate)
        outgoingGain = approach(outgoingGain, 0f, rate(4.0))
        val gate = (if (musicEnabled) 1f else 0f) * (if (ducked) 0.45f else 1f)
        val audible = gate * musicVolume
        natureLevel = approach(natureLevel, gate * natureVolume, rate(if (ducked) 0.3 else 1.2))
        currentLevel = approach(currentLevel, audible, rate(if (ducked) 0.3 else 1.2))

        if (currentLevel > 1e-4f || audible > 0f) {
            music?.let { if (musicGain > 1e-4f) addScaled(it, musicGain * currentLevel, n) }
            outgoing?.let { if (outgoingGain > 1e-4f) addScaled(it, outgoingGain * currentLevel, n) else outgoing = null }
        }
        if (natureLevel > 1e-4f) {
            val ar = rate(4.0)
            ambienceMaster = approach(ambienceMaster, fadeTarget, fadeRate)
            ambienceGain = approach(ambienceGain, 1f, ar)
            ambienceOutGain = approach(ambienceOutGain, 0f, ar)
            ambience?.let { if (ambienceMaster > 1e-4f) addVoice(it, ambienceGain * ambienceMaster * natureLevel, n) }
            ambienceOut?.let { if (ambienceOutGain > 1e-4f) addVoice(it, ambienceOutGain * ambienceMaster * natureLevel, n) else ambienceOut = null }
        }
        chimes.renderAll(chimeBus, n)
        val cv = chimeVolume
        for (i in 0 until n) {
            mixL[i] += chimeBus.l[i] * cv; mixR[i] += chimeBus.r[i] * cv
            sendL[i] += chimeBus.sl[i] * cv; sendR[i] += chimeBus.sr[i] * cv
        }
        reverb.process(sendL, sendR, mixL, mixR, n, wet = 1f)

        // Peak limiter: instant attack, ~300 ms release, then a hard safety clip.
        for (i in 0 until n) {
            val peak = maxOf(abs(mixL[i]), abs(mixR[i]))
            val needed = if (peak > 0.9f) 0.9f / peak else 1f
            limit = if (needed < limit) needed else limit + (1f - limit) * 0.00008f
            mixL[i] = (mixL[i] * limit).coerceIn(-1f, 1f)
            mixR[i] = (mixR[i] * limit).coerceIn(-1f, 1f)
        }
    }

    private var currentLevel = 0f

    private fun addScaled(m: Music, g: Float, n: Int) {
        musicBus.clear(n)
        m.restPercussion(restTabla)
        m.render(musicBus, n)
        for (i in 0 until n) {
            mixL[i] += musicBus.l[i] * g; mixR[i] += musicBus.r[i] * g
            sendL[i] += musicBus.sl[i] * g; sendR[i] += musicBus.sr[i] * g
        }
    }

    private fun addVoice(v: Voice, g: Float, n: Int) {
        musicBus.clear(n)
        v.render(musicBus, n)
        for (i in 0 until n) {
            mixL[i] += musicBus.l[i] * g; mixR[i] += musicBus.r[i] * g
            sendL[i] += musicBus.sl[i] * g; sendR[i] += musicBus.sr[i] * g
        }
    }

    private fun approach(v: Float, target: Float, step: Float) =
        if (v < target) minOf(target, v + step) else maxOf(target, v - step)

    private fun makeChime(c: Chime): Voice {
        // Tune the bowl to the music's tonic, in the 280–470 Hz range.
        var m = musicRoot
        while (midiToHz(m.toDouble()) < 280.0) m += 12
        while (midiToHz(m.toDouble()) > 470.0) m -= 12
        val hz = midiToHz(m.toDouble())
        return when (c) {
            Chime.START -> bowl(sr, hz, 0.9f, rng)
            Chime.END -> bowl(sr, hz * 0.75, 0.65f, rng)
            Chime.SWITCH -> BellVoice(sr, hz * 4,
                ratios = doubleArrayOf(1.0, 2.32, 4.25, 6.63), amps = floatArrayOf(1f, 0.6f, 0.3f, 0.15f),
                t60 = doubleArrayOf(3.0, 2.0, 1.2, 0.7), beats = doubleArrayOf(3.0, 4.0, 5.0, 6.0),
                level = 0.07f, pan = 0f, send = 0.4f, rng = rng)
            Chime.TICK -> bell(sr, hz * 6, 0.035f, 0f, 0.3f, rng, decay = 0.15)
            Chime.FINISH -> Group(listOf(
                bowl(sr, hz, 0.9f, rng),
                bowl(sr, hz, 0.8f, rng, delay = (2.8 * sr).toInt()),
                bowl(sr, hz, 0.75f, rng, delay = (5.6 * sr).toInt()),
            ))
            // The same tonic, two octaves below the bowl (70–118 Hz).
            Chime.GONG -> GongVoice(sr, hz / 4, 0.34f, rng = rng)
        }
    }

    private class Group(private val parts: List<Voice>) : Voice() {
        override val done get() = parts.all { it.done }
        override fun render(b: Bus, n: Int) { for (p in parts) if (!p.done) p.render(b, n) }
    }

    companion object {
        const val BLOCK = 256
        private const val REVERB_DAMP = 0.35f
    }
}
