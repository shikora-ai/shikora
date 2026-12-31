package app.shikora

import android.app.Application
import app.shikora.voice.LiveSession

class ShikoraApp : Application() {
    /** Shared by the screen, which shows it, and VoiceService, which keeps it alive. */
    val liveSession by lazy { LiveSession(this) }
}
