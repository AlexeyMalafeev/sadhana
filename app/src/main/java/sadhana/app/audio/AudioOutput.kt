package sadhana.app.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.Process
import sadhana.core.audio.Mixer
import sadhana.core.audio.MusicOptions
import sadhana.core.audio.MusicPreset

/** Streams the [Mixer] to the speaker from a dedicated audio thread. */
class AudioOutput(onScale: ((MusicPreset, Long, MusicOptions, String) -> Unit)? = null) {
    val sampleRate: Int = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC).takeIf { it in 22050..96000 } ?: 48000
    private val main = Handler(Looper.getMainLooper())
    val mixer = Mixer(sampleRate, onScale = onScale?.let { notify ->
        { preset, seed, options, label -> main.post { notify(preset, seed, options, label) } }
    })

    @Volatile private var running = false
    private var thread: Thread? = null

    fun start() {
        if (running) return
        running = true
        thread = Thread({ loop() }, "sadhana-audio").apply { start() }
    }

    fun stop() {
        running = false
        thread?.join(1000)
        thread = null
    }

    private fun loop() {
        // A practice without sound is still a practice: never let an audio failure crash the app.
        try { play() } catch (e: Exception) { android.util.Log.e("Sadhana", "audio output failed", e) }
    }

    private fun play() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        val frames = 1024
        val minBytes = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build())
            .setAudioFormat(AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .build())
            .setBufferSizeInBytes(maxOf(minBytes, frames * 2 * 4 * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        val buf = FloatArray(frames * 2)
        try {
            track.play()
            while (running) {
                mixer.render(buf, frames)
                track.write(buf, 0, buf.size, AudioTrack.WRITE_BLOCKING)
            }
        } finally {
            track.pause()
            track.flush()
            track.release()
        }
    }
}
