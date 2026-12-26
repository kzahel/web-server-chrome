package app.ok200.android.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingForegroundStartsTest {
    private val starts = PendingForegroundStarts()
    private var serviceStops = 0

    @Test
    fun stopIsDeferredUntilThePendingStartIsAnswered() {
        starts.request { true }

        stop()
        assertEquals(0, serviceStops)
        assertTrue(starts.answered())

        stop()
        assertEquals(1, serviceStops)
    }

    @Test
    fun answeredStartWithoutStopIsNotCancelled() {
        starts.request { true }
        assertFalse(starts.answered())
    }

    @Test
    fun refusedStartLeavesNothingPending() {
        assertFalse(starts.request { false })
        stop()
        assertEquals(1, serviceStops)
    }

    @Test
    fun cancellationCoversEveryStartRequestedBeforeIt() {
        starts.request { true }
        starts.request { true }
        stop()

        assertTrue(starts.answered())
        stop()
        assertEquals("The second start is still pending", 0, serviceStops)
        assertTrue(starts.answered())
    }

    @Test
    fun startRequestedAfterCancellationRuns() {
        starts.request { true }
        stop()
        starts.request { true }

        assertFalse(starts.answered())
        assertFalse(starts.answered())
    }

    @Test
    fun cancellationDoesNotLeakIntoTheNextRun() {
        starts.request { true }
        stop()
        starts.answered()
        assertFalse(starts.cancel())

        starts.request { true }
        assertFalse(starts.answered())
    }

    private fun stop() = starts.stop { serviceStops++ }
}
