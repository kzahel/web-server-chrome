package app.ok200.android

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RestrictedActivityInstrumentedTest {
    @Test
    fun activityClosesWhenHostedByAPlainApplication() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = ApplicationProvider.getApplicationContext<Ok200Application>()
        instrumentation.runOnMainSync {
            val plain = android.app.Instrumentation.newApplication(Application::class.java, app)
            val context = object : ContextWrapper(app) {
                override fun getApplicationContext(): Context = plain
            }
            val activity = instrumentation.newActivity(
                MainActivity::class.java, context, null, plain,
                Intent(app, MainActivity::class.java), ActivityInfo(), "", null, null, null
            ) as MainActivity

            instrumentation.callActivityOnCreate(activity, Bundle())

            assertTrue(activity.isFinishing)
        }
    }
}
