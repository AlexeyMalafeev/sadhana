package sadhana.core.audio

/**
 * Measures each preset's loudness (BS.1770, see [loudness]) over several seeds, as heard through
 * the mixer with its [MusicPreset.trimDb] applied, and suggests the trims that would bring every
 * preset to the median. Run with `./gradlew :core:measureLoudness` (`LOUDNESS_SEEDS`, `DEMO_MINUTES`).
 */
fun main() {
    val sr = 44100
    val seeds = (System.getenv("LOUDNESS_SEEDS") ?: "6").toInt()
    val minutes = (System.getenv("DEMO_MINUTES") ?: "3").toDouble()
    val frames = (minutes * 60 * sr).toInt()
    val skip = 10 * sr  // past the fade-in
    data class Row(val name: String, val trim: Double, val mean: Double, val min: Double, val max: Double, val phone: Double)
    // Keep the reference set fixed when comparing the optional clarinet to the old mix.
    val presets = MusicPreset.playable.map { it to MusicOptions() } + (MusicPreset.BANSURI to MusicOptions(memory = true))
    val clarinet = MusicPreset.MAJESTIC to MusicOptions(memory = true)
    val arrangements = ChoirArrangement.entries.map { MusicPreset.ENSEMBLE to MusicOptions(arrangement = it) }
    val rows = (presets + clarinet + arrangements).map { (preset, options) ->
        val k = DoubleArray(seeds); val p = DoubleArray(seeds)
        for (s in 0 until seeds) {
            val mixer = Mixer(sr, seed = 1000L + s)
            mixer.startMusic(preset, fadeSec = 3.0, options = options)
            val out = FloatArray((frames + skip) * 2)
            val buf = FloatArray(2048)
            var pos = 0
            while (pos < frames + skip) {
                val n = minOf(1024, frames + skip - pos)
                mixer.render(buf, n)
                System.arraycopy(buf, 0, out, pos * 2, n * 2)
                pos += n
            }
            val x = out.copyOfRange(skip * 2, out.size)
            k[s] = loudness(x, sr); p[s] = loudness(x, sr, phone = true)
        }
        val name = options.arrangement?.let { "Choir / ${it.name}" } ?: preset.name + if (options.memory) " + memory" else ""
        Row(name, options.arrangement?.trimDb ?: preset.trimFor(options), k.average(), k.min(), k.max(), p.average())
    }
    val target = rows.take(presets.size).map { it.mean }.sorted().let { (it[(it.size - 1) / 2] + it[it.size / 2]) / 2 }
    println("%-26s %7s %13s %7s %6s %6s".format("preset", "LUFS", "seed range", "phone", "trim", "new"))
    for (r in rows) {
        val suggested = r.trim + (target - r.mean)
        println("%-26s %7.1f %6.1f..%5.1f %7.1f %+6.1f %+6.1f".format(r.name, r.mean, r.min, r.max, r.phone, r.trim, suggested))
    }
    println("median %.1f LUFS; spread %.1f LU (phone %.1f LU)".format(target,
        rows.maxOf { it.mean } - rows.minOf { it.mean }, rows.maxOf { it.phone } - rows.minOf { it.phone }))
}
