package com.example.lockedsecure.feature.powerblocker.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.lockedsecure.feature.powerblocker.domain.ScreenRect
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Behavioral Robolectric test verifying [QuickSettingsShieldOverlay]'s 3-state `DETACHED / ARMED /
 * SHOWN` transitions so the invisible 0 ms half-pull barrier never claims `isShowing == true`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class QuickSettingsShieldOverlayTest {
    @Test
    fun armKeepsShieldInvisibleWhileShowAndDetachTransitionCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val overlay = QuickSettingsShieldOverlay(context, ShieldOverlayCallbacks(onSwipeUpToDismiss = {}))

        assertFalse(overlay.isShowing)

        overlay.arm(ScreenRect(0, 64, 720, 384))
        assertFalse(overlay.isShowing)

        overlay.show(ScreenRect(0, 64, 720, 620))
        assertTrue(overlay.isShowing)

        overlay.arm(ScreenRect(0, 64, 720, 384))
        assertFalse(overlay.isShowing)

        overlay.detach()
        assertFalse(overlay.isShowing)
    }
}
