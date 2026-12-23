package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `english app name and action strings load cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Social Video Downloader", context.getString(R.string.app_name))
        assertEquals("Analyze", context.getString(R.string.action_analyze))
    }

    @Test
    fun `arabic localization loads RTL strings`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val arLocale = Locale.forLanguageTag("ar")
        val config = Configuration(baseContext.resources.configuration).apply {
            setLocale(arLocale)
            setLayoutDirection(arLocale)
        }
        val arContext = baseContext.createConfigurationContext(config)
        assertEquals("تحليل", arContext.getString(R.string.action_analyze))
        assertTrue(arContext.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL)
    }
}
