package app.ok200.android.service

import android.app.Service
import android.content.Intent
import android.util.Log

private const val TAG = "ServiceStartCommand"

/** Side effects of a service start command, separated so its rules can run in JVM tests. */
internal interface ServiceStartActions {
    fun canShowOngoingNotification(): Boolean
    fun rejectHiddenRun()
    fun startForeground()
    fun stopForeground()
    /** Ends the pending-start window, returning the start's request or null if cancelled. */
    fun foregroundStartAnswered(): Int?
    fun onForegroundStartFailed(request: Int)
    fun maintainNotification()
    fun startServer(request: Int)
    /** Stops the server unless a newer start is waiting. */
    fun stopServer()
    fun clearDesiredRunning()
    /** Stops the service unless a newer start command is waiting. */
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
        intent.action == WebServerService.ACTION_START -> dispatchStart()
        else -> {
            Log.w(TAG, "Ignoring unknown service action")
            stopSelf()
        }
    }
    return Service.START_NOT_STICKY
}

/**
 * Always attempts startForeground() first, even for a start that will not run: Android
 * crashes the process when a service it started for the foreground stops without trying.
 */
private fun ServiceStartActions.dispatchStart() {
    val foreground = ForegroundServiceStart.attempt { startForeground() }
    val request = foregroundStartAnswered()
    val visible = canShowOngoingNotification()
    if (foreground && visible && request != null) {
        maintainNotification()
        startServer(request)
        return
    }
    if (foreground) stopForeground()
    when {
        !visible -> rejectHiddenRun()
        request != null -> onForegroundStartFailed(request)
    }
    stopSelf()
}
