package sadhana.app

import android.app.Application
import sadhana.app.data.Store
import sadhana.app.listen.ListeningPlayer
import sadhana.app.session.SessionController
import sadhana.app.voice.Speaker

class SadhanaApp : Application() {
    lateinit var store: Store
        private set
    lateinit var controller: SessionController
        private set
    lateinit var listening: ListeningPlayer
        private set

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        // Text-to-speech takes a moment to start, so warm it up with the app.
        controller = SessionController(this, store, Speaker(this) { store.settings.value.voiceVolume })
        listening = ListeningPlayer(this, store)
    }
}
