package app.shikora

import android.app.Application
import app.shikora.memory.MemoryKey
import app.shikora.memory.MemoryStore
import app.shikora.voice.LiveSession
import java.io.File

class ShikoraApp : Application() {
    /** Shared by the screen, which shows it, and VoiceService, which keeps it alive. */
    val liveSession by lazy { LiveSession(this) }

    val memory by lazy {
        // Android never copies this folder to its own backups or to another phone.
        MemoryStore(
            folder = File(noBackupFilesDir, "memory"),
            loadKey = MemoryKey(File(noBackupFilesDir, "memory.key"))::load,
        )
    }
}
