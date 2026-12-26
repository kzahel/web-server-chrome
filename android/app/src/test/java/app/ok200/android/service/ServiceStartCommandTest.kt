package app.ok200.android.service

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Service
import android.content.ComponentName
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceStartCommandTest {
    @Test
    fun systemRestartWithoutIntentStopsWithoutEnteringForeground() {
        assertCommand(null, "clearDesiredRunning", "stopSelf")
    }

    @Test
    fun stopActionStopsServerWithoutEnteringForeground() {
        assertCommand(intent(WebServerService.ACTION_STOP), "stopServer", "stopSelf")
    }

    @Test
    fun startWithNotificationsDisabledAnswersAndroidBeforeRejectingHiddenRun() {
        assertCommand(
            intent(WebServerService.ACTION_START),
            "startForeground",
            "foregroundStartAnswered",
            "stopForeground",
            "rejectHiddenRun",
            "stopSelf",
            actions = RecordingActions(notificationsAvailable = false)
        )
    }

    @Test
    fun cancelledStartAnswersAndroidBeforeStopping() {
        assertCommand(
            intent(WebServerService.ACTION_START),
            "startForeground",
            "foregroundStartAnswered",
            "stopForeground",
            "stopSelf",
            actions = RecordingActions(cancelled = true)
        )
    }

    @Test
    fun refusedPromotionOfCancelledStartReportsNoFailure() {
        assertCommand(
            intent(WebServerService.ACTION_START),
            "startForeground",
            "foregroundStartAnswered",
            "stopSelf",
            actions = RecordingActions(cancelled = true, foregroundFailure = SecurityException("blocked"))
        )
    }

    @Test
    fun refusedForegroundPromotionFailsControllerAndStops() {
        listOf(
            ForegroundServiceStartNotAllowedException("blocked"),
            IllegalStateException("blocked"),
            SecurityException("blocked"),
        ).forEach { refusal ->
            assertCommand(
                intent(WebServerService.ACTION_START),
                "startForeground",
                "foregroundStartAnswered",
                "onForegroundStartFailed $REQUEST",
                "stopSelf",
                actions = RecordingActions(foregroundFailure = refusal)
            )
        }
    }

    @Test
    fun allowedStartEntersForegroundBeforeStartingServer() {
        assertCommand(
            intent(WebServerService.ACTION_START),
            "startForeground",
            "foregroundStartAnswered",
            "maintainNotification",
            "startServer $REQUEST"
        )
    }

    @Test
    fun unknownOrMissingActionStopsWithoutEnteringForeground() {
        assertCommand(intent("app.ok200.android.action.UNKNOWN"), "stopSelf")
        assertCommand(intent(null), "stopSelf")
    }

    @Test
    fun foregroundStartGuardContainsOnlyAndroidRefusals() {
        assertTrue(ForegroundServiceStart.attempt { })
        assertFalse(ForegroundServiceStart.attempt { throw SecurityException("blocked") })
        assertThrows(IllegalArgumentException::class.java) {
            ForegroundServiceStart.attempt { throw IllegalArgumentException("programming error") }
        }
    }

    @Test
    fun serviceStartWithoutComponentIsARefusal() {
        assertFalse(ForegroundServiceStart.attemptStart { null })
        assertFalse(ForegroundServiceStart.attemptStart { throw IllegalStateException("blocked") })
        assertTrue(ForegroundServiceStart.attemptStart { ComponentName("package", "service") })
    }

    private fun assertCommand(
        intent: Intent?,
        vararg expected: String,
        actions: RecordingActions = RecordingActions()
    ) {
        assertEquals(Service.START_NOT_STICKY, actions.dispatchStartCommand(intent))
        assertEquals(expected.toList(), actions.calls)
    }

    private companion object {
        const val REQUEST = 7
    }

    private fun intent(value: String?): Intent = object : Intent() {
        override fun getAction(): String? = value
    }

    private class RecordingActions(
        private val notificationsAvailable: Boolean = true,
        private val cancelled: Boolean = false,
        private val foregroundFailure: RuntimeException? = null
    ) : ServiceStartActions {
        val calls = mutableListOf<String>()

        override fun canShowOngoingNotification() = notificationsAvailable
        override fun rejectHiddenRun() = record("rejectHiddenRun")
        override fun startForeground() {
            record("startForeground")
            foregroundFailure?.let { throw it }
        }
        override fun stopForeground() = record("stopForeground")
        override fun foregroundStartAnswered(): Int? {
            record("foregroundStartAnswered")
            return REQUEST.takeUnless { cancelled }
        }
        override fun onForegroundStartFailed(request: Int) = record("onForegroundStartFailed $request")
        override fun maintainNotification() = record("maintainNotification")
        override fun startServer(request: Int) = record("startServer $request")
        override fun stopServer() = record("stopServer")
        override fun clearDesiredRunning() = record("clearDesiredRunning")
        override fun stopSelf() = record("stopSelf")

        private fun record(call: String) {
            calls += call
        }
    }
}
