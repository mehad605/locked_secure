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
 * Non-touchable `1x1` transparent `TYPE_ACCESSIBILITY_OVERLAY` sensor using
 * `FLAG_WATCH_OUTSIDE_TOUCH` while the device is awake and locked.
 *
 * Intercepts **zero** touches — every drag, notification swipe, PIN tap, and biometric gesture
 * passes through to Android natively — while waking [onTouchWake] at 0 ms the instant any finger
 * touches the locked screen so shade expansion is detected during the drag rather than waiting for
 * Android's debounced post-animation accessibility events.
 */
class TouchWakeOverlay(
    private val context: Context,
    private val onTouchWake: () -> Unit,
) {
    private val windowManager: WindowManager? =
        context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private var sensorView: View? = null
    private var lastWakeUptimeMs: Long = -WAKE_DEBOUNCE_MS

    /** True while the non-touchable touch-wake sensor is attached to [WindowManager]. */
    val isAttached: Boolean get() = sensorView != null

    /** Attaches the `1x1` non-touchable outside-touch sensor if not already attached. */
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

    /** Detaches the sensor completely (called on unlock, screen off, Off mode, or security UI). */
    fun detach() {
        val view = sensorView ?: return
        sensorView = null
        runCatching { windowManager?.removeViewImmediate(view) }
    }

    private fun handleOutsideTouch(
        view: View,
        event: MotionEvent,
    ): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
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

    private fun buildLayoutParams(): WindowManager.LayoutParams {
        val flags =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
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
                gravity = Gravity.TOP or Gravity.START
            }
    }

    private companion object {
        const val WAKE_DEBOUNCE_MS = 80L
    }
}
