package app.ok200.android.server

import app.ok200.android.localization.localizedContext
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.annotation.StringRes
import app.ok200.android.R
import app.ok200.android.power.DozeMonitor
import app.ok200.android.power.WakeLockManager
import app.ok200.android.server.storage.FilesystemFileTree
import app.ok200.android.server.storage.ReadOnlyFileTree
import app.ok200.android.server.storage.SafFileTree
import app.ok200.android.service.ForegroundServiceStart
import app.ok200.android.service.ServiceNotificationPolicy
import app.ok200.android.service.WebServerService
import app.ok200.android.settings.ServerLifetimeMode
import app.ok200.android.settings.ServerLifetimePolicy
import app.ok200.android.settings.SettingsStore
import app.ok200.android.settings.WakeLockMode
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "AndroidServerController"

enum class ServerPhase {
    STOPPED,
    STARTING,
    RUNNING,
    STOPPING,
    FAILED
}

data class ServerState(
    val phase: ServerPhase = ServerPhase.STOPPED,
    val running: Boolean = false,
    val port: Int = 0,
    val configuredPort: Int = 8080,
    val host: String = "",
    val rootUri: String? = null,
    val error: String? = null
)

/** Single owner for the Android server and all resources tied to a running server. */
class AndroidServerController(
    context: Context,
    private val settings: SettingsStore,
    private val powerMonitor: DozeMonitor,
    dispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val commandMutex = Mutex()
    private val wakeLocks = WakeLockManager(appContext)
    private val requests = RunRequests()
    private val _state = MutableStateFlow(
        ServerState(configuredPort = settings.port, rootUri = settings.rootUri)
    )
    val state: StateFlow<ServerState> = _state.asStateFlow()

    private var server: KotlinHttpServer? = null
    private var batteryJob: Job? = null

    /** Entry point for UI/RPC. Background runs are initialized by the service. */
    fun requestStart() {
        when (settings.lifetimeMode) {
            ServerLifetimeMode.RELIABLE -> {
                if (!ServiceNotificationPolicy.canShowOngoingNotification(appContext)) {
                    failRun(R.string.error_reliable_notifications_required)
                    return
                }
                settings.desiredRunning = true
                if (!startForegroundService()) onForegroundServiceStartFailed()
            }
            ServerLifetimeMode.APP_OPEN,
            ServerLifetimeMode.BACKGROUND -> {
                settings.desiredRunning = false
                val request = requests.start()
                scope.launch { startNow(reliableRun = false, request) }
            }
        }
    }

    /** Called by the foreground service after it has posted its notification for [request]. */
    fun requestStartFromService(request: Int) {
        if (settings.lifetimeMode != ServerLifetimeMode.RELIABLE ||
            !ServiceNotificationPolicy.canShowOngoingNotification(appContext)
        ) {
            onNotificationAvailabilityChanged(false)
            failRun(R.string.error_reliable_notifications_required)
            return
        }
        scope.launch { startNow(reliableRun = true, request) }
    }

    /**
     * Android refused the foreground service, so a reliable run cannot be honored. Any
     * already-running server stops too rather than silently degrading to best effort.
     */
    fun onForegroundServiceStartFailed(request: Int = requests.stop()) =
        failRun(R.string.error_unable_to_start_server, request)

    fun requestStop() = requestStop(requests.stop())

    /** Handles the notification's Stop, which a newer start may already have replaced. */
    fun requestStopFromService() {
        requests.stopFromService()?.let(::requestStop)
    }

    private fun requestStop(request: Int) {
        settings.desiredRunning = false
        scope.launch { stopNow(request) }
    }

    suspend fun startNow(
        reliableRun: Boolean,
        request: Int = requests.start()
    ): ServerState = commandMutex.withLock {
        val current = _state.value
        if (requests.isStopped(request)) return current
        if (current.running) {
            if (reliableRun && settings.lifetimeMode == ServerLifetimeMode.RELIABLE) {
                wakeLocks.acquire(effectiveWakeLockMode())
            }
            return current
        }
        if (current.phase == ServerPhase.STARTING) return current

        val rootValue = settings.rootUri
        if (rootValue.isNullOrBlank()) {
            return failStart(appContext.localizedContext().getString(R.string.error_no_folder_selected), request)
        }
        val rootUri = runCatching { Uri.parse(rootValue) }.getOrNull()
            ?: return failStart(appContext.localizedContext().getString(R.string.error_selected_folder_invalid), request)

        _state.value = ServerState(
            phase = ServerPhase.STARTING,
            configuredPort = settings.port,
            host = bindHost(),
            rootUri = rootValue
        )

        try {
            val tree = createTree(rootUri)
            val httpServer = KotlinHttpServer(
                tree = tree,
                config = HttpServerConfig(
                    host = bindHost(),
                    port = settings.port,
                    cors = settings.corsEnabled,
                    spa = settings.spaEnabled,
                    directoryListing = settings.directoryListing
                ),
                onRequest = { request ->
                    val suffix = request.error?.let { " error=$it" }.orEmpty()
                    Log.i(TAG, "${request.method} ${request.path} ${request.status} ${request.durationMillis}ms$suffix")
                }
            )
            val info = httpServer.start()
            server = httpServer
            if (reliableRun && settings.lifetimeMode == ServerLifetimeMode.RELIABLE) {
                wakeLocks.acquire(effectiveWakeLockMode())
            } else {
                wakeLocks.release()
            }
            startBatteryMonitoring()
            _state.value = ServerState(
                phase = ServerPhase.RUNNING,
                running = true,
                port = info.port,
                configuredPort = info.configuredPort,
                host = info.host,
                rootUri = rootValue
            )
            Log.i(TAG, "Server running on ${info.host}:${info.port}")
            return _state.value
        } catch (error: Exception) {
            Log.e(TAG, "Failed to start server", error)
            return failStart(
                error.message ?: appContext.localizedContext().getString(R.string.error_unable_to_start_server),
                request
            )
        }
    }

    suspend fun stopNow(request: Int = requests.stop()): ServerState = commandMutex.withLock {
        val current = _state.value
        if (!requests.isLatest(request)) return current
        if (!current.running && current.phase != ServerPhase.STARTING && current.phase != ServerPhase.FAILED) {
            stopForegroundServiceFor(request)
            return current
        }

        _state.value = current.copy(phase = ServerPhase.STOPPING, running = false, error = null)
        batteryJob?.cancel()
        batteryJob = null
        runCatching { server?.stop() }
            .onFailure { Log.w(TAG, "Server stop failed", it) }
        server = null
        wakeLocks.release()
        _state.value = ServerState(
            phase = ServerPhase.STOPPED,
            configuredPort = settings.port,
            rootUri = settings.rootUri
        )
        stopForegroundServiceFor(request)
        Log.i(TAG, "Server stopped")
        return _state.value
    }

    fun onAppBackgrounded() {
        if (settings.lifetimeMode == ServerLifetimeMode.APP_OPEN && _state.value.running) requestStop()
    }

    /**
     * Returns false, leaving the previous mode and any running server untouched, when
     * Reliable background is unavailable or Android refuses its foreground service.
     */
    fun onLifetimeModeChanged(mode: ServerLifetimeMode): Boolean {
        if (mode == ServerLifetimeMode.RELIABLE &&
            !ServiceNotificationPolicy.canShowOngoingNotification(appContext)
        ) {
            return false
        }

        val previousMode = settings.lifetimeMode
        val previousDesiredRunning = settings.desiredRunning
        settings.lifetimeMode = mode
        if (mode != ServerLifetimeMode.RELIABLE) {
            settings.desiredRunning = false
            if (settings.startOnBoot) settings.startOnBoot = false
            wakeLocks.release()
            stopForegroundService()
        } else if (_state.value.running || _state.value.phase == ServerPhase.STARTING) {
            settings.desiredRunning = true
            if (!requests.continueInService(::launchForegroundService)) {
                // A run that is already stopping needs no service, so its new mode stands.
                val stopping = requests.stopRequested
                settings.desiredRunning = previousDesiredRunning && !stopping
                if (!stopping) settings.lifetimeMode = previousMode
                return stopping
            }
        }
        return true
    }

    fun updateWakeLockMode(mode: WakeLockMode): Boolean {
        if (mode != WakeLockMode.NONE && !reliableBackgroundAvailable()) return false
        settings.wakeLockMode = mode
        if (_state.value.running && reliableBackgroundAvailable()) {
            wakeLocks.updateMode(effectiveWakeLockMode())
        } else {
            wakeLocks.release()
        }
        return true
    }

    fun setStartOnBoot(enabled: Boolean): Boolean {
        if (enabled && !ServerLifetimePolicy.startOnBootAvailable(
                settings.lifetimeMode,
                ServiceNotificationPolicy.canShowOngoingNotification(appContext)
            )
        ) return false
        settings.startOnBoot = enabled
        return true
    }

    /** Enforces the visible-notification prerequisite across resume/service paths. */
    fun onNotificationAvailabilityChanged(available: Boolean): Boolean {
        if (available || settings.lifetimeMode != ServerLifetimeMode.RELIABLE) return false

        val affectedRun = settings.desiredRunning || _state.value.running ||
            _state.value.phase == ServerPhase.STARTING || settings.startOnBoot
        settings.desiredRunning = false
        settings.startOnBoot = false
        if (affectedRun) settings.reliableNotificationBlockedNotice = true
        wakeLocks.release()
        if (affectedRun) {
            requestStop()
        } else {
            stopForegroundService()
        }
        return affectedRun
    }

    fun onPowerSettingsChanged() {
        if (_state.value.running) startBatteryMonitoring()
    }

    fun shutdown() {
        settings.desiredRunning = false
        runCatching { server?.stop() }
        server = null
        batteryJob?.cancel()
        wakeLocks.release()
        powerMonitor.stop()
        scope.cancel()
    }

    /** Reports a run that never reached [startNow], unless a newer request replaced it. */
    private fun failRun(@StringRes message: Int, request: Int = requests.stop()) {
        if (requests.isLatest(request)) settings.desiredRunning = false
        scope.launch {
            commandMutex.withLock {
                if (requests.isLatest(request)) {
                    failStart(appContext.localizedContext().getString(message), request)
                }
            }
        }
    }

    private fun failStart(message: String, request: Int): ServerState {
        if (requests.isLatest(request)) settings.desiredRunning = false
        batteryJob?.cancel()
        batteryJob = null
        runCatching { server?.stop() }
        server = null
        wakeLocks.release()
        _state.value = ServerState(
            phase = ServerPhase.FAILED,
            configuredPort = settings.port,
            rootUri = settings.rootUri,
            error = message
        )
        stopForegroundServiceFor(request)
        return _state.value
    }

    private fun createTree(uri: Uri): ReadOnlyFileTree = when (uri.scheme?.lowercase()) {
        "file" -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
                error(appContext.localizedContext().getString(R.string.error_all_files_access_required))
            }
            val path = uri.path ?: error(appContext.localizedContext().getString(R.string.error_filesystem_root_has_no_path))
            val root = File(path).canonicalFile
            require(root.path != File.separator) {
                appContext.localizedContext().getString(R.string.error_android_root_cannot_be_served)
            }
            FilesystemFileTree(
                root,
                appContext.localizedContext().getString(R.string.error_serving_root_not_readable)
            )
        }
        "content" -> {
            val hasPersistedReadAccess = appContext.contentResolver.persistedUriPermissions.any {
                it.uri == uri && it.isReadPermission
            }
            check(hasPersistedReadAccess) {
                appContext.localizedContext().getString(R.string.error_folder_access_revoked)
            }
            SafFileTree(appContext, uri)
        }
        else -> error(appContext.localizedContext().getString(R.string.error_unsupported_folder))
    }

    private fun bindHost(): String = if (settings.lanEnabled) "0.0.0.0" else "127.0.0.1"

    private fun reliableBackgroundAvailable(): Boolean =
        ServerLifetimePolicy.modeAvailable(
            settings.lifetimeMode,
            ServiceNotificationPolicy.canShowOngoingNotification(appContext)
        ) && settings.lifetimeMode == ServerLifetimeMode.RELIABLE

    private fun effectiveWakeLockMode(): WakeLockMode =
        ServerLifetimePolicy.effectiveWakeLockMode(
            settings.lifetimeMode,
            ServiceNotificationPolicy.canShowOngoingNotification(appContext),
            settings.wakeLockMode
        )

    private fun startBatteryMonitoring() {
        batteryJob?.cancel()
        batteryJob = null
        if (!settings.shutdownOnLowBattery) return
        batteryJob = scope.launch {
            combine(powerMonitor.batteryLevel, powerMonitor.isCharging) { level, charging -> level to charging }
                .collect { (level, charging) ->
                    if (settings.shutdownOnLowBattery && !charging &&
                        level in 1..settings.shutdownBatteryThreshold && _state.value.running
                    ) {
                        Log.w(TAG, "Battery low ($level%) — stopping server")
                        // This collector cannot wait for itself to be cancelled under stopNow.
                        requestStop()
                    }
                }
        }
    }

    /** Returns false when Android refuses to start the reliable-run service. */
    fun startForegroundService(): Boolean = requests.startService(::launchForegroundService)

    private fun launchForegroundService(): Boolean = ForegroundServiceStart.attemptStart {
        appContext.startForegroundService(WebServerService.startIntent(appContext))
    }

    /** Stops the service, waiting for any pending foreground start to be answered first. */
    fun stopForegroundService() = requests.releaseService(::stopService)

    private fun stopForegroundServiceFor(request: Int) = requests.releaseServiceFor(request, ::stopService)

    private fun stopService() {
        appContext.stopService(Intent(appContext, WebServerService::class.java))
    }

    /** Called once per start command; returns its request, or null if it was cancelled. */
    fun onForegroundServiceStartAnswered(): Int? = requests.answerServiceStart()
}
