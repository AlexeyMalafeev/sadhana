package sadhana.app.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/**
 * Text-to-speech, preferring an Indian English voice (en-IN) and falling back to any English one.
 * While it speaks, other apps' audio ducks and [onSpeaking] lets our own music duck too.
 */
class Speaker(context: Context) {
    private val app = context.applicationContext
    private val audio = app.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .build()
    private var ready = false
    private var pending: String? = null
    private var speakingCount = 0

    var onSpeaking: (Boolean) -> Unit = {}

    private val _voiceName = MutableStateFlow("starting…")
    /** Human-readable description of the voice in use, for the settings screen. */
    val voiceName: StateFlow<String> = _voiceName

    private val tts: TextToSpeech = TextToSpeech(app) { status ->
        if (status == TextToSpeech.SUCCESS) setUp() else _voiceName.value = "Text-to-speech is not available"
    }

    private fun setUp() {
        tts.setAudioAttributes(attributes)
        val voices: Set<Voice> = runCatching { tts.voices }.getOrNull().orEmpty()
        val installed = voices.filter { !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }
        val indian = installed.filter { it.locale.language == "en" && it.locale.country == "IN" }.maxByOrNull { it.quality }
        when {
            indian != null -> { tts.voice = indian; _voiceName.value = "Indian English (${indian.name})" }
            tts.setLanguage(Locale("en", "IN")) >= TextToSpeech.LANG_AVAILABLE -> _voiceName.value = "Indian English"
            else -> {
                val english = installed.filter { it.locale.language == "en" }.maxByOrNull { it.quality }
                if (english != null) tts.voice = english else tts.language = Locale.UK
                _voiceName.value = "English (${tts.voice?.locale?.displayName ?: "default"}) — install an Indian English voice in the phone's text-to-speech settings for the accent"
            }
        }
        tts.setPitch(0.95f)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = changed(+1)
            override fun onDone(id: String?) = changed(-1)
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) = changed(-1)
            override fun onStop(id: String?, interrupted: Boolean) = changed(-1)
        })
        ready = true
        pending?.let { pending = null; say(it) }
    }

    @Synchronized
    private fun changed(delta: Int) {
        val was = speakingCount > 0
        speakingCount = maxOf(0, speakingCount + delta)
        val now = speakingCount > 0
        if (was == now) return
        if (now) audio.requestAudioFocus(focus) else audio.abandonAudioFocusRequest(focus)
        onSpeaking(now)
    }

    fun setRate(rate: Float) { tts.setSpeechRate(rate) }

    fun say(text: String) {
        if (!ready) { pending = text; return }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), text.hashCode().toString())
    }

    fun stop() { if (ready) tts.stop() }

    fun shutdown() = tts.shutdown()
}
