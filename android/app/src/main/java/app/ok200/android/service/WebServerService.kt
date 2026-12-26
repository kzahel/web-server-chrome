package app.ok200.android.service

import app.ok200.android.localization.localizedContext
import kotlinx.coroutines.flow.combine
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.ok200.android.MainActivity
import app.ok200.android.Ok200Application
import app.ok200.android.R
import app.ok200.android.ok200ApplicationOrNull
import app.ok200.android.server.ServerPhase
import app.ok200.android.settings.WakeLockMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val TAG = "WebServerService"
private const val NOTIFICATION_ID = 1

/** Foreground-service adapter for background and boot-started server runs. */
class WebServerService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var notificationJob: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = ok200ApplicationOrNull()
        if (app == null) {
            Log.w(TAG, "Start ignored: restricted application process")
            // An accepted foreground start can outlive the process that requested it, and
            // Android crashes this one unless it is answered.
            if (intent?.action == ACTION_START &&
                ForegroundServiceStart.attempt { enterForeground(notificationBuilder().build()) }
            ) {
                leaveForeground()
            }
            stopSelf(startId)
            return START_NOT_STICKY
        }
        return StartActions(app, startId).dispatchStartCommand(intent)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        Log.i(TAG, "Foreground service destroyed")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private inner class StartActions(
        private val app: Ok200Application,
        private val startId: Int
    ) : ServiceStartActions {
        override fun canShowOngoingNotification(): Boolean =
            ServiceNotificationPolicy.canShowOngoingNotification(this@WebServerService)

        override fun rejectHiddenRun() = reportHiddenRun(app)

        override fun startForeground() = enterForeground(buildNotification(app))

        override fun stopForeground() = leaveForeground()

        override fun foregroundStartAnswered(): Int? =
            app.serverController.onForegroundServiceStartAnswered()

        override fun onForegroundStartFailed(request: Int) =
            app.serverController.onForegroundServiceStartFailed(request)

        override fun maintainNotification() = maintainNotification(app)

        override fun startServer(request: Int) = app.serverController.requestStartFromService(request)

        override fun stopServer() = app.serverController.requestStopFromService()

        override fun clearDesiredRunning() {
            app.settingsStore.desiredRunning = false
        }

        override fun stopSelf() = this@WebServerService.stopSelf(startId)
    }

    @SuppressLint("InlinedApi") // ServiceCompat ignores the type below API 29.
    private fun enterForeground(notification: Notification) = ServiceCompat.startForeground(
        this,
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
    )

    private fun leaveForeground() =
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)

    /** Keeps the notification current and enforced. Repeated starts share one job. */
    private fun maintainNotification(app: Ok200Application) {
        if (notificationJob?.isActive == true) return
        notificationJob = serviceScope.launch {
            launch {
                app.serverController.state.combine(app.localizationChanges) { state, _ -> state }.collectLatest {
                    // Posting after the run ends could outlive the service as a stale notification.
                    val phase = app.serverController.state.value.phase
                    if (phase == ServerPhase.STARTING || phase == ServerPhase.RUNNING) {
                        getSystemService(NotificationManager::class.java)
                            .notify(NOTIFICATION_ID, buildNotification(app))
                    }
                }
            }
            while (isActive) {
                delay(NOTIFICATION_CHECK_INTERVAL_MILLIS)
                if (!ServiceNotificationPolicy.canShowOngoingNotification(this@WebServerService)) {
                    reportHiddenRun(app)
                    app.serverController.stopForegroundService()
                    break
                }
            }
        }
    }

    private fun reportHiddenRun(app: Ok200Application) {
        app.serverController.onNotificationAvailabilityChanged(false)
        Log.w(TAG, "Reliable background stopped: notification unavailable")
    }

    private fun buildNotification(app: Ok200Application): Notification {
        val state = app.serverController.state.value
        val port = if (state.port > 0) state.port else app.settingsStore.port
        val lock = when (app.settingsStore.wakeLockMode) {
            WakeLockMode.FULL -> localizedContext().getString(R.string.notification_wake_lock_cpu_wifi)
            WakeLockMode.WIFI_ONLY -> localizedContext().getString(R.string.notification_wake_lock_wifi)
            WakeLockMode.NONE -> ""
        }
        val content = when {
            state.running -> localizedContext().getString(R.string.notification_serving_on_port, port, lock)
            state.error != null -> state.error
            else -> localizedContext().getString(R.string.notification_starting)
        }
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return notificationBuilder()
            .setContentText(content)
            .setContentIntent(openPending)
            .addAction(0, localizedContext().getString(R.string.action_stop), stopPending)
            .build()
    }

    private fun notificationBuilder(): NotificationCompat.Builder =
        NotificationCompat.Builder(this, SERVICE_NOTIFICATION_CHANNEL_ID)
            .setContentTitle(localizedContext().getString(R.string.brand_name))
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .setSilent(true)

    companion object {
        private const val NOTIFICATION_CHECK_INTERVAL_MILLIS = 5_000L
        const val ACTION_START = "app.ok200.android.action.START_SERVER"
        const val ACTION_STOP = "app.ok200.android.action.STOP_SERVER"

        fun startIntent(context: Context): Intent =
            Intent(context, WebServerService::class.java).setAction(ACTION_START)

        fun stopIntent(context: Context): Intent =
            Intent(context, WebServerService::class.java).setAction(ACTION_STOP)
    }
}
