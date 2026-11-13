package sadhana.core.audio

/**
 * Prints a checksum of what each preset plays for a fixed seed (two minutes, with and without
 * pure tuning). Run it before and after a change in `audio/` with `./gradlew :core:fingerprint`:
 * a line that differs means saved pieces of that preset no longer play as they were heard.
 * The values depend on the JVM's maths, so compare runs on one machine only.
 */
fun main() {
    val sr = 24000
    val frames = sr * 120
    for (preset in MusicPreset.playable) for (o in listOf(MusicOptions(), MusicOptions(pureTuning = true))) {
        if (o.pureTuning && preset !in MusicPreset.pureTunable) continue
        val mixer = Mixer(sr, seed = 1)
        mixer.startMusic(preset, fadeSec = 0.5, options = o, seed = 20261113L)
        val out = FloatArray(frames * 2)
        mixer.render(out, frames)
        var h = 1125899906842597L
        for (v in out) h = 31 * h + v.toRawBits()
        println("%-16s %-5s %016x".format(preset.name, if (o.pureTuning) "pure" else "", h))
    }
}
