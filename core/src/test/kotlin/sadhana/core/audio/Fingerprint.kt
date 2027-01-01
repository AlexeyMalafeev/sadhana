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
    val originals = listOf(MusicPreset.CHOIR, MusicPreset.CHOIR_UPLIFTING, MusicPreset.SHRUTI, MusicPreset.BANSURI_SOLO)
    val pieces = (MusicPreset.playable - MusicPreset.ENSEMBLE + originals).map { it to MusicOptions(mehfilVersion = MehfilVersion.ORIGINAL, variedEnsemble = false) } +
        ChoirArrangement.entries.map { MusicPreset.ENSEMBLE to MusicOptions(arrangement = it, variedCello = !it.hasSoloCello) } +
        ChoirArrangement.entries.filter { it.hasSoloCello }.map { MusicPreset.ENSEMBLE to MusicOptions(arrangement = it) } +
        (MusicPreset.HANDPAN to MusicOptions(variedHandpan = false)) +
        (MusicPreset.HANDPAN_GROOVES to MusicOptions(variedHandpan = false)) +
        (MusicPreset.SHRUTI_BELLS to MusicOptions(legacyInstruments = true)) +
        (MusicPreset.CELESTIAL to MusicOptions(legacyInstruments = true)) +
        (MusicPreset.CELESTIAL to MusicOptions(variedCelestial = false)) +
        (MusicPreset.MAJESTIC to MusicOptions(legacyInstruments = true)) +
        (MusicPreset.MAJESTIC to MusicOptions(memory = true, variedEnsemble = false)) +
        (MusicPreset.MAJESTIC to MusicOptions()) +
        (MusicPreset.MAJESTIC to MusicOptions(memory = true)) +
        (MusicPreset.MEHFIL to MusicOptions(variedEnsemble = false)) +
        (MusicPreset.MEHFIL to MusicOptions(courtyardSpeed = .75, variedEnsemble = false)) +
        (MusicPreset.MEHFIL to MusicOptions())
    for ((preset, options) in pieces) for (o in listOf(options, options.copy(pureTuning = true))) {
        if (o.pureTuning && preset !in MusicPreset.pureTunable) continue
        val mixer = Mixer(sr, seed = 1)
        mixer.startMusic(preset, fadeSec = 0.5, options = o, seed = 20261113L)
        val out = FloatArray(frames * 2)
        mixer.render(out, frames)
        var h = 1125899906842597L
        for (v in out) h = 31 * h + v.toRawBits()
        val name = if (preset == MusicPreset.MAJESTIC && !o.legacyInstruments && o.variedEnsemble)
            if (o.memory) "MAJESTIC/ALAP/VARIED" else "MAJESTIC/VARIED"
            else if (preset == MusicPreset.MEHFIL && o.variedEnsemble) "MEHFIL/COURTYARD/VARIED"
            else if (preset == MusicPreset.MEHFIL && o.mehfilVersion == MehfilVersion.COURTYARD) "MEHFIL/COURTYARD" + if (o.courtyardSpeed == .75) "/75" else ""
            else if (o.legacyInstruments) "${preset.name}/OLD"
            else if (!o.variedHandpan) "${preset.name}/V2.12"
            else if (!o.variedCelestial) "CELESTIAL/V2.11"
            else if (o.memory) "${preset.name}/ALAP"
            else o.arrangement?.let { "CHOIR/${it.name}" + if (it.hasSoloCello && o.variedCello) "/VARIED" else "" } ?: preset.name
        println("%-16s %-5s %016x".format(name, if (o.pureTuning) "pure" else "", h))
    }
}
