package app.ok200.android

import android.app.Application
import android.app.Service
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import app.ok200.android.receiver.BootReceiver
import app.ok200.android.service.WebServerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Android's backup/restore process hosts components in a plain [Application]. */
@OptIn(ExperimentalCoroutinesApi::class)
class RestrictedApplicationTest {
    @Before
    fun setMainDispatcher() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun plainApplicationIsNotTreatedAsTheProductApplication() {
        assertNull(RestrictedContext().ok200ApplicationOrNull())
    }

    @Test
    fun serviceIgnoresStartsInRestrictedProcess() {
        // JVM stubs give the service no Ok200Application, so an unsafe access would throw.
        val service = WebServerService()
        service.onCreate()
        assertEquals(Service.START_NOT_STICKY, service.onStartCommand(null, 0, 1))
        assertEquals(Service.START_NOT_STICKY, service.onStartCommand(Intent(), 0, 2))
        service.onDestroy()
    }

    @Test
    fun bootReceiverReturnsInRestrictedProcess() {
        val context = RestrictedContext()
        val boot = object : Intent() {
            override fun getAction(): String = ACTION_BOOT_COMPLETED
        }
        BootReceiver().onReceive(context, boot)
        assertTrue("Receiver never reached the application lookup", context.applicationLookups > 0)
        assertEquals(0, context.serviceStarts)
    }

    private class RestrictedContext : ContextWrapper(null) {
        var applicationLookups = 0
        var serviceStarts = 0

        override fun getApplicationContext(): Context {
            applicationLookups++
            return Application()
        }

        override fun startService(service: Intent?) = null.also { serviceStarts++ }
        override fun startForegroundService(service: Intent?) = null.also { serviceStarts++ }
    }
}
