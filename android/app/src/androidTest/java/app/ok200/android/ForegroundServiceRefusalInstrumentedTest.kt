package app.ok200.android

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.ok200.android.localization.localizedContext
import app.ok200.android.server.AndroidServerController
import app.ok200.android.server.ServerPhase
import app.ok200.android.settings.ServerLifetimeMode
import app.ok200.android.settings.SettingsStore
import java.util.concurrent.LinkedBlockingQueue
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Drives a real controller through a context whose foreground-service starts are refused. */
@RunWith(AndroidJUnit4::class)
class ForegroundServiceRefusalInstrumentedTest {
    private val app = ApplicationProvider.getApplicationContext<Ok200Application>()
    private var refusal: () -> ComponentName? = {
        throw IllegalStateException("startForegroundService() not allowed")
    }
    private val context = RefusingContext(app) { refusal() }
    private val settings = SettingsStore(context)
    @Volatile
    private var heldWork: LinkedBlockingQueue<Runnable>? = null
    private val dispatcher = object : CoroutineDispatcher() {
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            heldWork?.add(block) ?: Dispatchers.IO.dispatch(context, block)
        }
    }
    private val controller = AndroidServerController(context, settings, app.dozeMonitor, dispatcher)

    @Before
    fun allowNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    @After
    fun cleanUp() {
        runBlocking { controller.stopNow() }
        context.deleteSettings()
    }

    @Test
    fun refusedStartReportsFailureAndClearsDesiredRun() {
        settings.lifetimeMode = ServerLifetimeMode.RELIABLE

        controller.requestStart()

        assertFalse(settings.desiredRunning)
        awaitFailure()
    }

    @Test
    fun startWithoutServiceComponentReportsFailure() {
        settings.lifetimeMode = ServerLifetimeMode.RELIABLE
        refusal = { null }

        controller.requestStart()

        assertFalse(settings.desiredRunning)
        awaitFailure()
    }

    @Test
    fun refusedSwitchToReliableKeepsRunningServerInItsPreviousMode() {
        startBestEffortServer()
        val before = controller.state.value

        assertFalse(controller.onLifetimeModeChanged(ServerLifetimeMode.RELIABLE))

        assertEquals(ServerLifetimeMode.BACKGROUND, settings.lifetimeMode)
        assertFalse(settings.desiredRunning)
        assertEquals(before, controller.state.value)
    }

    @Test
    fun refusedPromotionStopsAnAlreadyRunningServer() {
        startBestEffortServer()

        controller.onForegroundServiceStartFailed()

        assertFalse(settings.desiredRunning)
        awaitFailure()
        assertFalse(controller.state.value.running)
    }

    @Test
    fun stopOvertakingQueuedReliablePromotionStopsServerAndService() {
        startBestEffortServer()
        refusal = { ComponentName(app, "accepted") }
        assertTrue(controller.onLifetimeModeChanged(ServerLifetimeMode.RELIABLE))
        val work = LinkedBlockingQueue<Runnable>()
        heldWork = work

        controller.requestStartFromService(controller.onForegroundServiceStartAnswered()!!)
        controller.requestStop()
        heldWork = null
        while (true) (work.poll() ?: break).run()

        assertEquals(ServerPhase.STOPPED, controller.state.value.phase)
        assertFalse(settings.desiredRunning)
        assertEquals(1, context.serviceStops)
    }

    private fun startBestEffortServer() {
        val document = app.contentResolver.persistedUriPermissions.firstOrNull { it.isReadPermission }?.uri
        val root = document ?: Uri.fromFile(app.cacheDir).takeIf { canServeFiles() }
        assumeTrue("Serving needs all-files access or a persisted folder", root != null)
        settings.lifetimeMode = ServerLifetimeMode.BACKGROUND
        settings.lanEnabled = false
        settings.rootUri = root.toString()
        settings.port = java.net.ServerSocket(0).use { it.localPort }
        assertEquals(ServerPhase.RUNNING, runBlocking { controller.startNow(reliableRun = false) }.phase)
    }

    private fun canServeFiles(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || android.os.Environment.isExternalStorageManager()

    private fun awaitFailure() {
        val failed = runBlocking {
            withTimeout(5_000) { controller.state.first { it.phase == ServerPhase.FAILED } }
        }
        assertEquals(app.localizedContext().getString(R.string.error_unable_to_start_server), failed.error)
    }

    private class RefusingContext(
        base: Context,
        private val refuse: () -> ComponentName?
    ) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this

        override fun startForegroundService(service: Intent): ComponentName? = refuse()

        var serviceStops = 0

        override fun stopService(name: Intent): Boolean {
            serviceStops++
            return true
        }

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            super.getSharedPreferences(TEST_PREFS, mode)

        fun deleteSettings() {
            deleteSharedPreferences(TEST_PREFS)
        }

        private companion object {
            const val TEST_PREFS = "foreground_service_refusal_test"
        }
    }
}
