package sadhana.core.audio

import sadhana.core.run.Chime
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Renders each music preset, each ambience and the chimes to 16-bit WAV files, printing levels
 * (peak, RMS and BS.1770 loudness), the largest sample-to-sample jump (clicks), how the energy
 * splits across bands, and how much of the render is near-silent.
 */
fun main(args: Array<String>) {
    val dir = File(args.firstOrNull() ?: "build/demos").apply { mkdirs() }
    val sr = 44100
    val minutes = (System.getenv("DEMO_MINUTES") ?: "3").toDouble()
    println("%-22s %6s %6s %6s %5s %5s  %s  %6s  %s".format("render", "peak", "rms", "LUFS", "jump", "quiet", "<150 / <1k / <3k / >3k Hz", "speed", "NaN"))
    for (preset in MusicPreset.playable) {
        val mixer = Mixer(sr, seed = 42)
        mixer.startMusic(preset, fadeSec = 3.0)
        renderScripted(mixer, minutes * 60, emptyList(), File(dir, "music-${preset.name.lowercase()}.wav"), sr)
    }
    for (preset in MusicPreset.revisedInstruments) {
        val mixer = Mixer(sr, seed = 42)
        mixer.startMusic(preset, fadeSec = 3.0, options = MusicOptions(legacyInstruments = true))
        renderScripted(mixer, minutes * 60, emptyList(), File(dir, "previous-${preset.name.lowercase()}.wav"), sr)
    }
    for ((name, seed, options) in listOf(
        Triple("majestic", 42L, MusicOptions()),
        Triple("majestic-quiet", 153L, MusicOptions(dynamics = true)),
        Triple("majestic-clarinet", 708L, MusicOptions(memory = true)),
        Triple("darbar", 50L, MusicOptions(mehfil = MehfilArrangement.DARBAR)),
        Triple("riverside", 114L, MusicOptions(mehfil = MehfilArrangement.RIVERSIDE, dynamics = true)),
        Triple("dialogue", 26L, MusicOptions(mehfil = MehfilArrangement.DIALOGUE))
    )) {
        val preset = if (options.mehfil == null) MusicPreset.MAJESTIC else MusicPreset.MEHFIL
        for (varied in listOf(false, true)) {
            val mixer = Mixer(sr, seed = 42)
            mixer.energy = .22f
            mixer.startMusic(preset, fadeSec = 1.2, options = options.copy(variedEnsemble = varied), seed = seed)
            val version = if (varied) "after" else "before"
            val file = File(dir, "duet-$name-$version.wav")
            renderScripted(mixer, minutes * 60, emptyList(), file, sr, fadeOut = true)
        }
    }
    for (preset in listOf(MusicPreset.HANDPAN, MusicPreset.HANDPAN_GROOVES)) {
        for (quiet in listOf(false, true)) for (varied in listOf(false, true)) {
            val mixer = Mixer(sr, seed = 42)
            mixer.energy = .22f
            val options = MusicOptions(dynamics = quiet, variedHandpan = varied)
            mixer.startMusic(preset, fadeSec = 1.2, options = options, seed = if (quiet) 153L else 42L)
            val take = if (quiet) "quiet" else "steady"
            val version = if (varied) "after" else "before"
            val file = File(dir, "pan-${preset.name.lowercase()}-$take-$version.wav")
            renderScripted(mixer, minutes * 60, emptyList(), file, sr, fadeOut = true)
        }
    }
    for ((name, seed, energy) in listOf(Triple("steady", 708L, .5f), Triple("quiet", 153L, .22f), Triple("full", 3L, .9f))) {
        for (old in listOf(true, false)) {
            val mixer = Mixer(sr, seed = 42)
            mixer.energy = energy
            val options = MusicOptions(dynamics = energy != Energy.NEUTRAL, legacyInstruments = old)
            mixer.startMusic(MusicPreset.SHRUTI_BELLS, fadeSec = 3.0, options = options, seed = seed)
            val version = if (old) "before" else "after"
            renderScripted(mixer, minutes * 60, emptyList(), File(dir, "shruti-$name-$version.wav"), sr, fadeOut = true)
        }
    }
    for (varied in listOf(false, true)) {
        val mixer = Mixer(sr, seed = 42)
        mixer.energy = .22f
        mixer.startMusic(MusicPreset.CELESTIAL, fadeSec = 1.2, seed = 42L,
            options = MusicOptions(dynamics = true, variedCelestial = varied))
        val name = if (varied) "celestial-quiet" else "celestial-quiet-before"
        renderScripted(mixer, minutes * 60, emptyList(), File(dir, "$name.wav"), sr, fadeOut = true)
    }
    for (seed in listOf(42L, 153L, 708L)) {
        val celestial = Mixer(sr, seed = 42)
        celestial.startMusic(MusicPreset.CELESTIAL, fadeSec = 1.2, seed = seed)
        renderScripted(celestial, minutes * 60, emptyList(), File(dir, "take-celestial-$seed-varied.wav"), sr, fadeOut = true)
        val clarinet = Mixer(sr, seed = 42)
        clarinet.startMusic(MusicPreset.MAJESTIC, fadeSec = 1.2, options = MusicOptions(memory = true, variedEnsemble = false), seed = seed)
        renderScripted(clarinet, minutes * 60, emptyList(), File(dir, "take-majestic-$seed-clarinet.wav"), sr, fadeOut = true)
        for (preset in listOf(MusicPreset.MYSTICAL, MusicPreset.MYSTICAL_II, MusicPreset.CELESTIAL, MusicPreset.MAJESTIC)) {
            for (old in if (preset in MusicPreset.revisedInstruments) listOf(true, false) else listOf(false)) {
                val mixer = Mixer(sr, seed = 42)
                mixer.startMusic(preset, fadeSec = 1.2, options = MusicOptions(legacyInstruments = old, variedCelestial = false, variedEnsemble = false), seed = seed)
                val name = "take-${preset.name.lowercase()}-$seed" + if (old) "-before" else ""
                renderScripted(mixer, minutes * 60, emptyList(), File(dir, "$name.wav"), sr, fadeOut = true)
            }
        }
    }
    val courtyard = listOf("darbar" to 50L, "darbar-2" to 207L, "riverside" to 114L, "twilight" to 7L,
        "earth" to 81L, "dialogue" to 26L, "moonlight" to 43L)
    for ((take, seed) in courtyard.filter { it.first in setOf("darbar", "twilight", "riverside") }) {
        for (speed in listOf(75, 90, 100)) {
            val mixer = Mixer(sr, seed = 42)
            val options = MusicOptions(variedEnsemble = false, mehfil = MehfilArrangement.valueOf(take.uppercase()), courtyardSpeed = speed / 100.0)
            mixer.startMusic(MusicPreset.MEHFIL, fadeSec = 1.2, options = options, seed = seed)
            renderScripted(mixer, minutes * 60, emptyList(), File(dir, "tempo-$take-$speed.wav"), sr, fadeOut = true)
        }
    }
    for ((take, seed) in courtyard) {
        val file = File(dir, "courtyard-$take.wav")
        if (skipped(file)) continue
        val a = MehfilArrangement.valueOf(take.substringBefore('-').uppercase())
        val o = MusicOptions(variedEnsemble = false, mehfil = a, mehfilVersion = MehfilVersion.COURTYARD)
        val mixer = Mixer(sr, seed = 42)
        mixer.startMusic(MusicPreset.MEHFIL, fadeSec = 1.2, options = o, seed = seed)
        println("Courtyard $take: ${MusicPreset.MEHFIL.replayScaleName(seed, o)}")
        renderScripted(mixer, minutes * 60, emptyList(), file, sr, fadeOut = true)
    }
    if (ONLY == "courtyard-parts") {
        val o = MusicOptions(mehfil = MehfilArrangement.DARBAR, mehfilVersion = MehfilVersion.COURTYARD)
        val bus = Bus(256)
        for (part in Part.entries) {
            val solo = CourtyardMusic(sr, 50L, o, part)
            val out = FloatArray(sr * 32 * 2)
            for (pos in 0 until out.size / 2 step 256) {
                val n = minOf(256, out.size / 2 - pos)
                bus.clear(n)
                solo.render(bus, n)
                for (i in 0 until n) {
                    out[2 * (pos + i)] = bus.l[i]
                    out[2 * (pos + i) + 1] = bus.r[i]
                }
            }
            writeWav(File(dir, "courtyard-parts-${part.name.lowercase()}.wav"), out, sr)
        }
    }
    val withoutDrums = Mixer(sr, seed = 42)
    withoutDrums.startMusic(MusicPreset.MEHFIL, fadeSec = 2.0, seed = 50L,
        options = MusicOptions(mehfil = MehfilArrangement.DARBAR, mehfilPercussion = false))
    renderScripted(withoutDrums, minutes * 60, emptyList(), File(dir, "mehfil-darbar-quiet.wav"), sr, fadeOut = true)
    val flute = MusicOptions(memory = true, tabla = true, melodyEcho = false)
    for ((name, options) in listOf(
        "free" to flute.copy(tabla = false),
        "legacy" to flute.copy(meteredFlute = false),
        "echo" to flute.copy(melodyEcho = true),
        "second" to flute,
    )) {
        val mixer = Mixer(sr, seed = 42)
        mixer.startMusic(MusicPreset.BANSURI, fadeSec = 3.0, options = options, seed = if (name == "second") 207L else 42L)
        renderScripted(mixer, minutes * 60, emptyList(), File(dir, "tabla-bansuri-$name.wav"), sr)
    }
    for (preset in MusicPreset.withEcho) {
        for (on in listOf(false, true)) {
            val mixer = Mixer(sr, seed = 42)
            mixer.startMusic(preset, fadeSec = 3.0, options = MusicOptions(melodyEcho = on, memory = true), seed = 42L)
            val name = "echo-${preset.name.lowercase()}" + if (on) "" else "-off"
            renderScripted(mixer, minutes * 60, emptyList(), File(dir, "$name.wav"), sr)
        }
    }
    for (preset in MusicPreset.withTabla) {
        val mixer = Mixer(sr, seed = 42)
        mixer.startMusic(preset, fadeSec = 3.0, options = MusicOptions(tabla = true, memory = true, melodyEcho = false), seed = 42L)
        renderScripted(mixer, minutes * 60, emptyList(), File(dir, "tabla-${preset.name.lowercase()}.wav"), sr)
    }
    for (a in ChoirArrangement.entries) {
        // Keep the original listening-page filenames for the earlier cello parts.
        for (varied in if (a.hasSoloCello) listOf(false, true) else listOf(true)) {
            val name = "choir-${a.name.lowercase()}" + if (a.hasSoloCello && varied) "-varied" else ""
            val mixer = Mixer(sr, seed = 42)
            mixer.startMusic(MusicPreset.ENSEMBLE, fadeSec = 3.0, options = MusicOptions(arrangement = a, variedCello = varied),
                seed = if (a.uplifting) 2L else 3L)
            renderScripted(mixer, minutes * 60, emptyList(), File(dir, "$name.wav"), sr, fadeOut = a.hasSoloCello)
        }
    }
    for (ground in Ground.entries) for (voice in MixVoice.entries) {
        if (ground == Ground.NONE && voice == MixVoice.NONE) continue
        val mixer = Mixer(sr, seed = 42)
        mixer.startMusic(MusicPreset.CUSTOM, fadeSec = 3.0,
            options = MusicOptions(ground = ground, voice = voice, memory = true), seed = 42L)
        renderScripted(mixer, minutes * 60, emptyList(), File(dir, "mix-${ground.name.lowercase()}-${voice.name.lowercase()}.wav"), sr)
    }
    // The same seeds with pure tuning (the Music lab switch), for the presets it changes.
    for (preset in MusicPreset.pureTunable) {
        val mixer = Mixer(sr, seed = 42)
        mixer.startMusic(preset, fadeSec = 3.0, options = MusicOptions(pureTuning = true))
        renderScripted(mixer, minutes * 60, emptyList(), File(dir, "music-${preset.name.lowercase()}-pure.wav"), sr)
    }
    // Ebb and flow (the other Music lab switch): the same seeds through a practice in miniature,
    // three and a half minutes from sparse to the peak, down to the floor, savasana and home.
    for (preset in MusicPreset.playable) {
        val mixer = Mixer(sr, seed = 42)
        mixer.energy = FLOW_ARC.first().second
        mixer.startMusic(preset, fadeSec = 3.0, options = MusicOptions(dynamics = true, memory = preset == MusicPreset.MAJESTIC))
        renderScripted(mixer, FLOW_ARC.last().first, emptyList(), File(dir, "flow-${preset.name.lowercase()}.wav"), sr, FLOW_ARC)
    }
    // Melodies with memory and raga by time of day: seven minutes of the flute in a raga of each
    // part of the day, long enough for the alap to open and arrive on the upper Sa.
    for (part in DayPart.entries) {
        val o = MusicOptions(memory = true, dayPart = part)
        val mixer = Mixer(sr, seed = 42)
        mixer.startMusic(MusicPreset.BANSURI, fadeSec = 3.0, options = o, seed = 42L)
        println("Bansuri, ${part.label}: ${BansuriMusic(sr, 42L, o).ragaName}")
        renderScripted(mixer, 7 * 60.0, emptyList(), File(dir, "melody-bansuri-${part.name.lowercase()}.wav"), sr)
    }
    // The other raga-based presets in a morning and a night raga.
    for (preset in listOf(MusicPreset.TANPURA, MusicPreset.SHRUTI_BELLS)) for (part in listOf(DayPart.MORNING, DayPart.NIGHT)) {
        val mixer = Mixer(sr, seed = 42)
        mixer.startMusic(preset, fadeSec = 3.0, options = MusicOptions(dayPart = part), seed = 43L)
        renderScripted(mixer, minOf(minutes, 2.0) * 60, emptyList(), File(dir, "raga-${preset.name.lowercase()}-${part.name.lowercase()}.wav"), sr)
    }
    for (a in Ambience.entries.filter { it != Ambience.NONE && it != Ambience.SHUFFLE }) {
        renderAmbience(a, minOf(minutes, 1.5) * 60, File(dir, "ambience-${a.name.lowercase()}.wav"), sr)
    }
    val mixer = Mixer(sr, seed = 7)
    mixer.musicEnabled = false
    val script = listOf(0.5 to Chime.START, 6.0 to Chime.SWITCH, 10.0 to Chime.END, 16.0 to Chime.TICK, 17.0 to Chime.TICK, 20.0 to Chime.FINISH)
    renderScripted(mixer, 34.0, script, File(dir, "chimes.wav"), sr)
    // The gong that ends Savasana, on its own: it rings for about 18 s.
    val gong = Mixer(sr, seed = 7)
    gong.musicEnabled = false
    renderScripted(gong, 22.0, listOf(0.5 to Chime.GONG), File(dir, "gong.wav"), sr)
}

/** Seconds to energy: get ready, warm up, the standing poses and their peak, seated, the floor, savasana, home. */
private val FLOW_ARC = listOf(0.0 to 0.2f, 20.0 to 0.4f, 50.0 to 0.85f, 80.0 to 1f, 105.0 to 0.5f, 135.0 to 0.25f, 160.0 to 0.12f, 185.0 to 0f, 210.0 to 0f)

/** An ambience on its own, through the same reverb as the music (no limiter). */
private fun renderAmbience(a: Ambience, seconds: Double, file: File, sr: Int) {
    if (skipped(file)) return
    val voice = createAmbience(a, sr, 42)!!
    val reverb = Reverb(sr)
    val bus = Bus(Mixer.BLOCK)
    val outL = FloatArray(Mixer.BLOCK)
    val outR = FloatArray(Mixer.BLOCK)
    val frames = (seconds * sr).toInt()
    val out = FloatArray(frames * 2)
    var pos = 0
    val started = System.nanoTime()
    while (pos < frames) {
        val n = minOf(Mixer.BLOCK, frames - pos)
        bus.clear(n)
        voice.render(bus, n)
        for (i in 0 until n) { outL[i] = bus.l[i]; outR[i] = bus.r[i] }
        reverb.process(bus.sl, bus.sr, outL, outR, n, wet = 1f)
        for (i in 0 until n) { out[(pos + i) * 2] = outL[i]; out[(pos + i) * 2 + 1] = outR[i] }
        pos += n
    }
    finish(file, out, sr, seconds / ((System.nanoTime() - started) / 1e9))
}

private fun renderScripted(mixer: Mixer, seconds: Double, script: List<Pair<Double, Chime>>, file: File, sr: Int, energy: List<Pair<Double, Float>> = emptyList(), fadeOut: Boolean = false) {
    if (skipped(file)) return
    val frames = (seconds * sr).toInt()
    val out = FloatArray(frames * 2)
    val buf = FloatArray(1024 * 2)
    var pos = 0
    val pending = script.toMutableList()
    val started = System.nanoTime()
    while (pos < frames) {
        if (fadeOut && pos < frames - 5 * sr && pos + 1024 >= frames - 5 * sr) mixer.stopMusic(3.5)
        while (pending.isNotEmpty() && pending.first().first * sr <= pos) mixer.chime(pending.removeAt(0).second)
        // Energy steps, as a practice gives them; the mixer glides between.
        energy.lastOrNull { it.first * sr <= pos }?.let { mixer.energy = it.second }
        val n = minOf(1024, frames - pos)
        mixer.render(buf, n)
        System.arraycopy(buf, 0, out, pos * 2, n * 2)
        pos += n
    }
    finish(file, out, sr, seconds / ((System.nanoTime() - started) / 1e9))
}

private fun db(x: Double) = 20 * log10(x + 1e-9)

/** With DEMO_ONLY set, only the renders whose file name contains it are made. */
private val ONLY: String? = System.getenv("DEMO_ONLY")
private fun skipped(file: File) = ONLY != null && ONLY !in file.name

/** Prints the analysis line for [x] (interleaved stereo) and writes it to [file]. */
private fun finish(file: File, x: FloatArray, sr: Int, speed: Double) {
    var peak = 0f; var sum = 0.0; var nans = 0; var jump = 0f
    for (i in x.indices) {
        val v = x[i]
        if (v.isNaN()) nans++
        peak = maxOf(peak, abs(v)); sum += v * v
        if (i >= 2) jump = maxOf(jump, abs(v - x[i - 2]))
    }
    // Band split of the mid signal by cascaded low-passes.
    val cuts = doubleArrayOf(150.0, 1000.0, 3000.0)
    val filters = Array(cuts.size) { Svf().apply { set(cuts[it], 0.7, sr) } }
    val bandE = DoubleArray(cuts.size + 1)
    for (f in 0 until x.size / 2) {
        val m = (x[f * 2] + x[f * 2 + 1]) * 0.5f
        val lows = DoubleArray(cuts.size) { filters[it].process(m).toDouble() }
        bandE[0] += lows[0] * lows[0]
        for (k in 1 until cuts.size) { val d = lows[k] - lows[k - 1]; bandE[k] += d * d }
        val hi = m - lows[cuts.size - 1]; bandE[cuts.size] += hi * hi
    }
    val totalE = bandE.sum().coerceAtLeast(1e-12)
    // Share of one-second windows more than 30 dB below the overall RMS.
    val rms = sqrt(sum / x.size)
    var quiet = 0; var windows = 0
    val win = sr * 2
    for (w in 0 until x.size / win) {
        var s = 0.0
        for (i in w * win until (w + 1) * win) s += x[i] * x[i]
        windows++
        if (db(sqrt(s / win)) < db(rms) - 30) quiet++
    }
    println("%-22s %6.1f %6.1f %6.1f %5.2f %4.0f%%  %s  %5.0fx  %d".format(file.name, db(peak.toDouble()), db(rms), loudness(x, sr), jump,
        100.0 * quiet / windows.coerceAtLeast(1), bandE.joinToString(" / ") { "%3.0f%%".format(100 * it / totalE) }, speed, nans))
    writeWav(file, x, sr)
}

private fun writeWav(file: File, x: FloatArray, sr: Int) {
    RandomAccessFile(file, "rw").use { f ->
        f.setLength(0)
        val data = x.size * 2
        fun i32(v: Int) { f.write(v and 0xff); f.write(v shr 8 and 0xff); f.write(v shr 16 and 0xff); f.write(v shr 24 and 0xff) }
        fun i16(v: Int) { f.write(v and 0xff); f.write(v shr 8 and 0xff) }
        f.writeBytes("RIFF"); i32(36 + data); f.writeBytes("WAVE")
        f.writeBytes("fmt "); i32(16); i16(1); i16(2); i32(sr); i32(sr * 4); i16(4); i16(16)
        f.writeBytes("data"); i32(data)
        val bytes = ByteArray(data)
        for (i in x.indices) {
            val s = (x[i].coerceIn(-1f, 1f) * 32767).toInt()
            bytes[i * 2] = (s and 0xff).toByte(); bytes[i * 2 + 1] = (s shr 8).toByte()
        }
        f.write(bytes)
    }
}
