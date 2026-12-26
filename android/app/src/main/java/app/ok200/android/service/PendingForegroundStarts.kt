package app.ok200.android.service

/**
 * Tracks foreground starts Android accepted but the service has not yet answered with
 * startForeground(). Stopping the service in that window makes Android crash the process,
 * so a stop is recorded here and carried out by the service once the start is answered.
 */
internal class PendingForegroundStarts {
    private var pending = 0
    private var cancelled = false

    /** Runs [start], which returns whether Android accepted it. The newest start wins. */
    @Synchronized
    fun request(start: () -> Boolean): Boolean {
        if (!start()) return false
        pending++
        cancelled = false
        return true
    }

    /** Cancels pending starts, returning false when there are none. */
    @Synchronized
    fun cancel(): Boolean {
        if (pending == 0) return false
        cancelled = true
        return true
    }

    /** Runs [stopService] only when that is safe; otherwise cancels the pending starts. */
    @Synchronized
    fun stop(stopService: () -> Unit) {
        if (!cancel()) stopService()
    }

    /**
     * Records that the service answered one start, returning whether it was cancelled.
     * Call this only after attempting startForeground(), while a stop is still deferred.
     */
    @Synchronized
    fun answered(): Boolean {
        val wasCancelled = cancelled
        if (pending > 0) pending--
        if (pending == 0) cancelled = false
        return wasCancelled
    }
}
