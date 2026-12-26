package app.ok200.android.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunRequestsTest {
    private val requests = RunRequests()
    private var serviceStops = 0

    @Test
    fun stopOvertakingQueuedReliablePromotionWins() {
        requests.start() // The Background run.
        acceptServiceStart() // Switching it to Reliable.
        val promotion = requests.answerServiceStart()!!

        val stop = requests.stop()

        assertTrue("Queued startNow() must do nothing", requests.isStopped(promotion))
        assertTrue("Queued stopNow() must run", requests.isLatest(stop))
        requests.releaseServiceFor(stop, ::stopService)
        assertEquals(1, serviceStops)
    }

    @Test
    fun olderNotificationStopDoesNotCancelNewerStart() {
        acceptServiceStart()
        requests.answerServiceStart()

        // Stop is queued first, and the new start is accepted before Stop is delivered.
        acceptServiceStart()

        assertNull(requests.stopFromService())
        val request = requests.answerServiceStart()
        assertNotNull(request)
        assertFalse(requests.isStopped(request!!))
    }

    @Test
    fun notificationStopCancelsAnAnsweredStartThatIsStillStarting() {
        acceptServiceStart()
        val request = requests.answerServiceStart()!!

        val stop = requests.stopFromService()

        assertNotNull(stop)
        assertTrue(requests.isStopped(request))
    }

    @Test
    fun queuedStopIsObsoleteAfterNewerStart() {
        val stop = requests.stop()
        assertTrue(requests.stopRequested)
        acceptServiceStart()

        assertFalse(requests.stopRequested)
        assertFalse(requests.isLatest(stop))
        requests.answerServiceStart()
        requests.releaseServiceFor(stop, ::stopService)
        assertEquals("The newer start owns the service", 0, serviceStops)
    }

    @Test
    fun stopIsDeferredUntilEveryPendingServiceStartIsAnswered() {
        acceptServiceStart()
        acceptServiceStart()
        val stop = requests.stop()

        requests.releaseServiceFor(stop, ::stopService)
        assertNull(requests.answerServiceStart())
        requests.releaseServiceFor(stop, ::stopService)
        assertEquals("The second start is still pending", 0, serviceStops)
        assertNull(requests.answerServiceStart())

        requests.releaseServiceFor(stop, ::stopService)
        assertEquals(1, serviceStops)
    }

    @Test
    fun startAcceptedAfterStopRunsWhileOlderStartStaysCancelled() {
        acceptServiceStart()
        requests.stop()
        acceptServiceStart()

        assertNull(requests.answerServiceStart())
        assertNotNull(requests.answerServiceStart())
    }

    @Test
    fun releasingServiceCancelsItsPendingStartButNotTheRun() {
        val run = requests.start()
        acceptServiceStart()

        requests.releaseService(::stopService)

        assertEquals(0, serviceStops)
        assertNull(requests.answerServiceStart())
        assertFalse(requests.isStopped(run))
        assertFalse(requests.stopRequested)
    }

    @Test
    fun movingARunIntoTheServiceDoesNotOvertakeAQueuedStop() {
        requests.start()
        val stop = requests.stop()

        assertFalse(requests.continueInService { true })
        assertTrue(requests.isLatest(stop))

        requests.start()
        assertTrue(requests.continueInService { true })
    }

    @Test
    fun refusedServiceStartChangesNothing() {
        val stop = requests.stop()
        assertFalse(requests.startService { false })
        assertTrue(requests.isLatest(stop))
        requests.releaseServiceFor(stop, ::stopService)
        assertEquals(1, serviceStops)
    }

    @Test
    fun startDeliveredToANewProcessRuns() {
        assertNotNull(requests.answerServiceStart())
    }

    private fun acceptServiceStart() = assertTrue(requests.startService { true })

    private fun stopService() {
        serviceStops++
    }
}
