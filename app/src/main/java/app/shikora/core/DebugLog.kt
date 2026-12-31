package app.shikora.core

import android.util.Log
import app.shikora.BuildConfig

/** Logcat output for debug builds. Never pass keys, transcripts or memory content. */
object DebugLog {
    private const val TAG = "Shikora"

    fun log(message: String) {
        if (BuildConfig.DEBUG) Log.d(TAG, message)
    }
}
