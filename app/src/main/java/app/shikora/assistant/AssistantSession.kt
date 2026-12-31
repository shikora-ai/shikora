package app.shikora.assistant

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.view.View
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.shikora.MainActivity
import app.shikora.ShikoraApp
import app.shikora.ui.ShikoraTheme
import app.shikora.voice.SessionState
import app.shikora.voice.VoiceService
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Why the conversation cannot start from here. */
enum class AssistantBlock { LOCKED, NO_MICROPHONE }

/**
 * The small panel over the current app. It only shows the conversation, which lives in
 * VoiceService: hiding the panel does not end it.
 */
class AssistantSession(context: Context) : VoiceInteractionSession(context) {
    private val scope = MainScope()
    private val liveSession = (context.applicationContext as ShikoraApp).liveSession
    private val owner = PanelOwner()
    private var watcher: Job? = null
    private var block by mutableStateOf<AssistantBlock?>(null)

    override fun onCreateContentView(): View {
        // Compose looks for these on the window; an activity would provide them by itself.
        window.window?.decorView?.let {
            it.setViewTreeLifecycleOwner(owner)
            it.setViewTreeSavedStateRegistryOwner(owner)
        }
        return ComposeView(context).apply {
            setContent {
                val state by liveSession.state.collectAsState()
                ShikoraTheme {
                    AssistantPanel(
                        state = state,
                        block = block,
                        onStop = {
                            liveSession.stop()
                            hide()
                        },
                        onOpenApp = {
                            startAssistantActivity(Intent(context, MainActivity::class.java))
                            hide()
                        },
                        onDismiss = ::hide,
                    )
                }
            }
        }
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        owner.moveTo(Lifecycle.State.RESUMED)
        block = findBlock()
        watcher?.cancel()
        if (block != null) return

        liveSession.clearFailure()
        VoiceService.start(context)
        watcher = scope.launch {
            var started = false
            liveSession.state.collect { state ->
                if (state.isActive) started = true
                if (started && state == SessionState.Idle) hide()
            }
        }
    }

    override fun onHide() {
        super.onHide()
        watcher?.cancel()
        owner.moveTo(Lifecycle.State.CREATED)
    }

    override fun onDestroy() {
        scope.cancel()
        owner.moveTo(Lifecycle.State.DESTROYED)
        super.onDestroy()
    }

    private fun findBlock(): AssistantBlock? = when {
        context.getSystemService(KeyguardManager::class.java).isDeviceLocked ->
            AssistantBlock.LOCKED
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED -> AssistantBlock.NO_MICROPHONE
        else -> null
    }

    private class PanelOwner : SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val savedState = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

        init {
            savedState.performRestore(null)
            registry.currentState = Lifecycle.State.CREATED
        }

        fun moveTo(state: Lifecycle.State) {
            registry.currentState = state
        }
    }
}
