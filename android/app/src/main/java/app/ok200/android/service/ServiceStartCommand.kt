package app.ok200.android.service

import android.app.Service
import android.content.Intent
import android.util.Log

private const val TAG = "ServiceStartCommand"

/** Side effects of a service start command, separated so its rules can run in JVM tests. */
internal interface ServiceStartActions {
    fun canShowOngoingNotification(): Boolean
    /** Reports the missing notification and stops the service. */
    fun rejectHiddenRun()
    fun startForeground()
    fun onForegroundStartFailed()
    fun maintainNotification()
    fun startServer()
    fun stopServer()
    fun clearDesiredRunning()
    fun stopSelf()
}

/**
 * Only an explicit start may enter the foreground. Every outcome is non-sticky: Android
 * commonly forbids a background process from re-entering the foreground, so asking it to
 * recreate the service would turn one process death into repeated failed restarts.
 */
internal fun ServiceStartActions.dispatchStartCommand(intent: Intent?): Int {
    when {
        intent == null -> {
            Log.w(TAG, "Ignoring service restart without an explicit request")
            clearDesiredRunning()
            stopSelf()
        }
        intent.action == WebServerService.ACTION_STOP -> {
            stopServer()
            stopSelf()
        }
        intent.action == WebServerService.ACTION_START -> when {
            !canShowOngoingNotification() -> rejectHiddenRun()
            !ForegroundServiceStart.attempt { startForeground() } -> {
                onForegroundStartFailed()
                stopSelf()
            }
            else -> {
                maintainNotification()
                startServer()
            }
        }
        else -> {
            Log.w(TAG, "Ignoring unknown service action")
            stopSelf()
        }
    }
    return Service.START_NOT_STICKY
}
