package app.shikora.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import app.shikora.MainActivity
import app.shikora.R
import app.shikora.ShikoraApp
import app.shikora.model.VoiceProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the conversation and the microphone alive while the screen is off or another app is open.
 * Android only allows this while a notification is shown, and only if the app was visible at start.
 */
class VoiceService : Service() {
    private val scope = MainScope()
    private val session by lazy { (application as ShikoraApp).liveSession }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private var wakeLock: PowerManager.WakeLock? = null
    private var watcher: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "shikora:conversation")
            .apply { acquire(MAX_WAKE_MS) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            session.stop()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, buildNotification(SessionState.Connecting))
        session.start(
            provider = VoiceProvider.fromId(intent?.getStringExtra(EXTRA_PROVIDER).orEmpty()),
            settings = VoiceSettingsStore(this).load(),
        )
        watcher?.cancel()
        watcher = scope.launch {
            session.state.collect { state ->
                if (state.isActive) {
                    notifications.notify(NOTIFICATION_ID, buildNotification(state))
                } else {
                    // Does nothing if another start is already on its way.
                    stopSelf(startId)
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        session.stop()
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    private fun buildNotification(state: SessionState): Notification {
        val text = when (state) {
            SessionState.Connecting -> R.string.session_connecting
            SessionState.Speaking -> R.string.session_speaking
            else -> R.string.session_listening
        }
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this,
            0,
            Intent(this, VoiceService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_microphone)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(text))
            .setContentIntent(open)
            .addAction(
                Notification.Action.Builder(null, getString(R.string.session_stop), stop).build(),
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            // Shows no conversation content, so it can appear on the lock screen.
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                }
            }
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "conversation"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "app.shikora.action.STOP"
        private const val EXTRA_PROVIDER = "provider"
        private const val MAX_WAKE_MS = 60 * 60 * 1000L

        /** Needs the microphone permission and a visible app. */
        fun start(context: Context, provider: VoiceProvider) {
            context.startForegroundService(
                Intent(context, VoiceService::class.java).putExtra(EXTRA_PROVIDER, provider.id),
            )
        }
    }
}
