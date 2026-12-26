package app.ok200.android.service

import android.content.ComponentName
import android.util.Log

private const val TAG = "ForegroundServiceStart"

/** Contains Android's refusals to start or promote a foreground service. */
internal object ForegroundServiceStart {
    /** Runs [start], returning false if Android refused it. Unrelated failures propagate. */
    inline fun attempt(start: () -> Unit): Boolean = try {
        start()
        true
    } catch (error: RuntimeException) {
        if (!isRefusal(error)) throw error
        logRefusal(error)
        false
    }

    /** Requests a service start; Android may also refuse by returning no component. */
    inline fun attemptStart(start: () -> ComponentName?): Boolean {
        var component: ComponentName? = null
        if (!attempt { component = start() }) return false
        if (component == null) logMissingService()
        return component != null
    }

    /**
     * API 31+ throws ForegroundServiceStartNotAllowedException, a subclass of the
     * IllegalStateException older releases throw. Matching the parent covers both without
     * loading a class that is missing below API 31.
     */
    fun isRefusal(error: RuntimeException): Boolean =
        error is IllegalStateException || error is SecurityException

    fun logRefusal(error: RuntimeException) {
        Log.w(TAG, "Foreground service start refused", error)
    }

    fun logMissingService() {
        Log.w(TAG, "Foreground service start refused: no service component")
    }
}
