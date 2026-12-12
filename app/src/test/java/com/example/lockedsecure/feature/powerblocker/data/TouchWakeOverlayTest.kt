package com.example.lockedsecure.feature.powerblocker.data

import android.content.Context
import android.view.Gravity
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Contract test locking [TouchWakeOverlay]'s WindowManager flag mask so `ACTION_OUTSIDE` is
 * never broken by adding `FLAG_NOT_TOUCHABLE`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class TouchWakeOverlayTest {
    @Test
    fun usesNotTouchModalAndWatchOutsideTouchWithoutNotTouchable() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val overlay = TouchWakeOverlay(context) {}
        val params = overlay.buildLayoutParams()

        assertEquals(1, params.width)
        assertEquals(1, params.height)
        assertEquals(Gravity.BOTTOM or Gravity.END, params.gravity)
        assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, params.type)
        assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL != 0)
        assertTrue(params.flags and WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH != 0)
        assertEquals(0, params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
    }
}
