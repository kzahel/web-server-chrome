package app.ok200.android.server

/**
 * Numbers start and stop requests so work queued by an older one cannot undo a newer one.
 *
 * It also tracks foreground starts Android accepted but the service has not yet answered
 * with startForeground(). Stopping the service in that window makes Android crash the
 * process, so the service must answer those starts, cancelled or not, before it stops.
 */
internal class RunRequests {
    private var latest = 0
    private var lastStop = -1
    private var serviceCancelledThrough = -1
    private val unanswered = ArrayDeque<Int>()

    /** Whether the newest request is a stop, even if its work has not run yet. */
    @get:Synchronized
    val stopRequested: Boolean get() = lastStop == latest

    /** Records a start that needs no service. */
    @Synchronized
    fun start(): Int = ++latest

    /** Records a service start if [start] reports that Android accepted it. */
    @Synchronized
    fun startService(start: () -> Boolean): Boolean {
        if (!start()) return false
        unanswered.addLast(++latest)
        return true
    }

    /** Moves the current run into the service, unless a stop has already been requested. */
    @Synchronized
    fun continueInService(start: () -> Boolean): Boolean = !stopRequested && startService(start)

    /** Records a stop, which cancels every earlier start. */
    @Synchronized
    fun stop(): Int {
        lastStop = ++latest
        return latest
    }

    /**
     * Records a stop delivered as a service command, or returns null if it is obsolete.
     * Android delivers commands in order, so a start still unanswered here is newer.
     */
    @Synchronized
    fun stopFromService(): Int? = if (unanswered.isEmpty()) stop() else null

    /**
     * Takes the next service start in delivery order, returning null if it was cancelled.
     * Call this only after attempting startForeground(). A start that outlived the
     * process that requested it counts as the latest request.
     */
    @Synchronized
    fun answerServiceStart(): Int? {
        val request = unanswered.removeFirstOrNull() ?: latest
        return request.takeIf { it > maxOf(lastStop, serviceCancelledThrough) }
    }

    @Synchronized
    fun isLatest(request: Int): Boolean = request == latest

    @Synchronized
    fun isStopped(request: Int): Boolean = request <= lastStop

    /** Ends the service, but not the run: an unanswered start stops itself when answered. */
    @Synchronized
    fun releaseService(stopService: () -> Unit) {
        serviceCancelledThrough = latest
        if (unanswered.isEmpty()) stopService()
    }

    /** Ends the service on behalf of [request] unless a newer request now owns it. */
    @Synchronized
    fun releaseServiceFor(request: Int, stopService: () -> Unit) {
        if (request == latest) releaseService(stopService)
    }
}
