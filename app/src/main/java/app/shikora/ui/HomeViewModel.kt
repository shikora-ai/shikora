package app.shikora.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import app.shikora.ShikoraApp
import app.shikora.voice.SessionState
import app.shikora.voice.VoiceService
import app.shikora.voice.VoiceSettings
import app.shikora.voice.VoiceSettingsStore
import kotlinx.coroutines.flow.StateFlow

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val store = VoiceSettingsStore(application)
    private val session = (application as ShikoraApp).liveSession

    val sessionState: StateFlow<SessionState> = session.state

    var settings by mutableStateOf(store.load())
        private set

    fun updateSettings(new: VoiceSettings) {
        settings = new
        store.save(new)
    }

    fun startSession() = VoiceService.start(getApplication())

    fun stopSession() = session.stop()
}
