package com.example.lockedsecure.feature.powerblocker.data

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager

/**
 * Invisible `1x1` corner `TYPE_ACCESSIBILITY_OVERLAY` sensor using
 * `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL | FLAG_WATCH_OUTSIDE_TOUCH` while the device is awake
 * and locked.
 *
 * Uses `FLAG_NOT_TOUCH_MODAL` (NOT `FLAG_NOT_TOUCHABLE` — Android's InputDispatcher suppresses
 * `ACTION_OUTSIDE` on `FLAG_NOT_TOUCHABLE` windows). Because the window is strictly `1x1` pixel at
 * `(0, 0)`, virtually all touches pass straight through to Android natively while waking
 * [onTouchWake] at 0 ms via `ACTION_OUTSIDE` the instant a finger touches the locked screen.
 */
class TouchWakeOverlay(
    private val context: Context,
    private val onTouchWake: () -> Unit,
) {
    private val windowManager: WindowManager? =
        context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private var sensorView: View? = null
    private var lastWakeUptimeMs: Long = -WAKE_DEBOUNCE_MS

    /** True while the touch-wake sensor is attached to [WindowManager]. */
    val isAttached: Boolean get() = sensorView != null

    /** Attaches the `1x1` outside-touch sensor if not already attached. */
    fun attach() {
        val wm = windowManager ?: return
        if (sensorView != null) return
        val view =
            View(context).apply {
                setBackgroundColor(Color.TRANSPARENT)
                setOnTouchListener(::handleOutsideTouch)
            }
        val ok = runCatching { wm.addView(view, buildLayoutParams()) }.isSuccess
        if (ok) {
            sensorView = view
        }
    }

    /** Detaches the sensor completely (called on unlock, screen off, or Off mode). */
    fun detach() {
        val view = sensorView ?: return
        sensorView = null
        runCatching { windowManager?.removeViewImmediate(view) }
    }

    internal fun buildLayoutParams(): WindowManager.LayoutParams {
        val flags =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        return WindowManager
            .LayoutParams(
                1,
                1,
                0,
                0,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT,
            ).apply {
                // Anchor at the bottom-right 1x1 pixel so it never overlaps StatusBarGuardOverlay.
                gravity = Gravity.BOTTOM or Gravity.END
            }
    }

    private fun handleOutsideTouch(
        view: View,
        event: MotionEvent,
    ): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE ||
            event.actionMasked == MotionEvent.ACTION_DOWN
        ) {
            val now = SystemClock.uptimeMillis()
            if (now - lastWakeUptimeMs >= WAKE_DEBOUNCE_MS) {
                lastWakeUptimeMs = now
                onTouchWake()
            }
        } else if (event.actionMasked == MotionEvent.ACTION_UP) {
            view.performClick()
        }
        return false
    }

    private companion object {
        const val WAKE_DEBOUNCE_MS = 80L
    }
}
