package com.example.lockedsecure.feature.powerblocker.data

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager

/**
 * Invisible `TYPE_ACCESSIBILITY_OVERLAY` touch strip anchored strictly over the top status bar
 * while the device is awake and locked.
 *
 * Because it is registered with `WindowManagerService` above `StatusBar` and `NotificationShade`
 * before any pull gesture starts, Android's InputDispatcher routes top-edge downward swipes here
 * at 0 ms — even if an OEM battery manager froze the app process — allowing LockedSecure to arm
 * the Quick-Toggle Shield *before* opening notifications (or block pulls outright).
 *
 * Everything below the status bar (notifications, clock, fingerprint, PIN pad, emergency call)
 * stays 100% untouched.
 */
class StatusBarGuardOverlay(
    private val context: Context,
    private val onPullDownDetected: () -> Unit,
) {
    private val windowManager: WindowManager? =
        context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    private val touchSlop: Int = ViewConfiguration.get(context).scaledTouchSlop

    private var stripView: View? = null
    private var attachedWidth: Int = 0
    private var attachedHeight: Int = 0
    private var downY: Float = 0f
    private var pullDispatched: Boolean = false

    /** True while the invisible top status-bar guard strip is attached to [WindowManager]. */
    val isAttached: Boolean get() = stripView != null

    /** Attaches or resizes the invisible status-bar strip to `(0, 0, width, height)`. */
    fun attach(
        width: Int,
        height: Int,
    ) {
        val wm = windowManager ?: return
        val unchanged = stripView != null && attachedWidth == width && attachedHeight == height
        if (width <= 0 || height <= 0 || unchanged) return
        commitStripLayout(wm, width, height)
    }

    private fun commitStripLayout(
        wm: WindowManager,
        width: Int,
        height: Int,
    ) {
        val params = buildLayoutParams(width, height)
        val existing = stripView
        val target = existing ?: buildStripView()
        val ok =
            if (existing != null) {
                runCatching { wm.updateViewLayout(target, params) }.isSuccess
            } else {
                runCatching { wm.addView(target, params) }.isSuccess
            }
        if (ok) {
            stripView = target
            attachedWidth = width
            attachedHeight = height
        }
    }

    /** Completely detaches the status-bar guard strip (called on unlock, screen off, or mode Off). */
    fun detach() {
        val view = stripView ?: return
        stripView = null
        attachedWidth = 0
        attachedHeight = 0
        pullDispatched = false
        runCatching { windowManager?.removeViewImmediate(view) }
    }

    private fun buildLayoutParams(
        width: Int,
        height: Int,
    ): WindowManager.LayoutParams {
        val flags =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        return WindowManager
            .LayoutParams(
                width,
                height,
                0,
                0,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
    }

    private fun buildStripView(): View =
        View(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setOnTouchListener(::handleStripTouch)
        }

    private fun handleStripTouch(
        view: View,
        event: MotionEvent,
    ): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = event.rawY
                pullDispatched = false
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                val pulled = !pullDispatched && event.rawY - downY > touchSlop
                if (pulled) {
                    pullDispatched = true
                    onPullDownDetected()
                } else if (event.actionMasked == MotionEvent.ACTION_UP && !pullDispatched) {
                    view.performClick()
                }
            }
            MotionEvent.ACTION_CANCEL -> pullDispatched = false
        }
        return true
    }
}
