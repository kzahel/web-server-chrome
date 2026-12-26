package app.ok200.android

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.ok200.android.server.ServerPhase
import app.ok200.android.service.WebServerService
import app.ok200.android.settings.ServerLifetimeMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Stops real, accepted foreground starts before the service can answer them. Android
 * crashes this process if such a service goes away without calling startForeground().
 */
@RunWith(AndroidJUnit4::class)
class PendingForegroundStartInstrumentedTest {
    private val app = ApplicationProvider.getApplicationContext<Ok200Application>()
    private val controller = app.serverController
    private val settings = app.settingsStore
    private val originalMode = settings.lifetimeMode
    private val originalRoot = settings.rootUri
    private lateinit var activity: ActivityScenario<MainActivity>

    @Before
    fun openApp() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        activity = ActivityScenario.launch(MainActivity::class.java)
        settings.lifetimeMode = ServerLifetimeMode.RELIABLE
        settings.rootUri = null
        runBlocking { controller.stopNow() }
    }

    @After
    fun restore() {
        activity.close()
        runBlocking { controller.stopNow() }
        settings.lifetimeMode = originalMode
        settings.rootUri = originalRoot
    }

    @Test
    fun stopBeforePromotionDoesNotCrash() = assertSurvives {
        controller.requestStop()
        runBlocking { controller.stopNow() }
    }

    @Test
    fun leavingReliableModeBeforePromotionDoesNotCrash() = assertSurvives {
        controller.onLifetimeModeChanged(ServerLifetimeMode.BACKGROUND)
    }

    @Test
    fun olderNotificationStopDoesNotCancelNewerStart() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            app.startService(WebServerService.stopIntent(app))
            controller.requestStart()
        }

        // Without a folder the start fails, which proves it ran instead of being cancelled.
        runBlocking { withTimeout(5_000) { controller.state.first { it.phase == ServerPhase.FAILED } } }
    }

    private fun assertSurvives(stop: () -> Unit) {
        // Holding the main thread keeps the accepted start pending while it is stopped.
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            controller.requestStart()
            assertTrue("Android refused the start", settings.desiredRunning)
            assertTrue("No start is pending", serviceExists())
            stop()
        }

        val deadline = SystemClock.uptimeMillis() + 5_000
        while (serviceExists() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(50)
        assertFalse("Cancelled service is still present", serviceExists())
        // Android posts its crash after removing the service, so let it arrive in this test.
        SystemClock.sleep(1_000)
        assertFalse(controller.state.value.running)
    }

    @Suppress("DEPRECATION") // Still reports the caller's own services.
    private fun serviceExists(): Boolean =
        (app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
            .getRunningServices(Int.MAX_VALUE)
            .any { it.service.className == WebServerService::class.java.name }
}
