package sadhana.core.audio

import sadhana.core.run.Chime
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/** Renders each music preset and the chimes to 16-bit WAV files, printing levels. */
fun main(args: Array<String>) {
    val dir = File(args.firstOrNull() ?: "build/demos").apply { mkdirs() }
    val sr = 44100
    val minutes = (System.getenv("DEMO_MINUTES") ?: "3").toDouble()
    for (preset in MusicPreset.playable) {
        val mixer = Mixer(sr, seed = 42)
        mixer.startMusic(preset, fadeSec = 3.0)
        renderScripted(mixer, minutes * 60, emptyList(), File(dir, "music-${preset.name.lowercase()}.wav"), sr)
    }
    val mixer = Mixer(sr, seed = 7)
    mixer.musicEnabled = false
    val script = listOf(0.5 to Chime.START, 6.0 to Chime.SWITCH, 10.0 to Chime.END, 16.0 to Chime.TICK, 17.0 to Chime.TICK, 20.0 to Chime.FINISH)
    renderScripted(mixer, 34.0, script, File(dir, "chimes.wav"), sr)
}

private fun renderScripted(mixer: Mixer, seconds: Double, script: List<Pair<Double, Chime>>, file: File, sr: Int) {
    val frames = (seconds * sr).toInt()
    val pcm = ShortArray(frames * 2)
    val buf = FloatArray(1024 * 2)
    var peak = 0f
    var sum = 0.0
    var pos = 0
    var nans = 0
    val pending = script.toMutableList()
    val started = System.nanoTime()
    while (pos < frames) {
        while (pending.isNotEmpty() && pending.first().first * sr <= pos) mixer.chime(pending.removeAt(0).second)
        val n = minOf(1024, frames - pos)
        mixer.render(buf, n)
        for (i in 0 until n * 2) {
            val x = buf[i]
            if (x.isNaN()) nans++
            peak = maxOf(peak, abs(x)); sum += x * x
            pcm[pos * 2 + i] = (x.coerceIn(-1f, 1f) * 32767).toInt().toShort()
        }
        pos += n
    }
    val cpu = (System.nanoTime() - started) / 1e9
    val rms = sqrt(sum / (frames * 2))
    println("%-22s peak %6.1f dBFS  rms %6.1f dBFS  NaN %d  render %.1fx realtime".format(
        file.name, 20 * log10(peak + 1e-9), 20 * log10(rms + 1e-9), nans, seconds / cpu))
    writeWav(file, pcm, sr)
}

private fun writeWav(file: File, pcm: ShortArray, sr: Int) {
    RandomAccessFile(file, "rw").use { f ->
        f.setLength(0)
        val data = pcm.size * 2
        fun i32(v: Int) { f.write(v and 0xff); f.write(v shr 8 and 0xff); f.write(v shr 16 and 0xff); f.write(v shr 24 and 0xff) }
        fun i16(v: Int) { f.write(v and 0xff); f.write(v shr 8 and 0xff) }
        f.writeBytes("RIFF"); i32(36 + data); f.writeBytes("WAVE")
        f.writeBytes("fmt "); i32(16); i16(1); i16(2); i32(sr); i32(sr * 4); i16(4); i16(16)
        f.writeBytes("data"); i32(data)
        val bytes = ByteArray(data)
        for (i in pcm.indices) { bytes[i * 2] = (pcm[i].toInt() and 0xff).toByte(); bytes[i * 2 + 1] = (pcm[i].toInt() shr 8).toByte() }
        f.write(bytes)
    }
}
