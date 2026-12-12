package com.example.lockedsecure.feature.powerblocker.data

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.example.lockedsecure.R
import com.example.lockedsecure.feature.powerblocker.domain.ScreenRect
import kotlin.math.abs
import kotlin.math.roundToInt

private fun overlayParams(
    w: Int,
    h: Int,
    x: Int,
    y: Int,
    flags: Int,
    grav: Int,
    cutout: Boolean = true,
): WindowManager.LayoutParams = WindowManager.LayoutParams(
    w,
    h,
    x,
    y,
    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    flags,
    PixelFormat.TRANSLUCENT,
).apply {
    gravity = grav
    if (cutout && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
}

class TouchWakeOverlay(
    private val context: Context,
    private val onTouchWake: () -> Unit,
) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    private var sensorView: View? = null
    private var lastWakeUptimeMs = -80L

    val isAttached: Boolean get() = sensorView != null

    fun attach() {
        val manager = wm ?: return
        if (sensorView != null) return
        val view = View(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setOnTouchListener { v, e ->
                if (e.actionMasked == MotionEvent.ACTION_OUTSIDE || e.actionMasked == MotionEvent.ACTION_DOWN) {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastWakeUptimeMs >= 80L) {
                        lastWakeUptimeMs = now
                        onTouchWake()
                    }
                } else if (e.actionMasked == MotionEvent.ACTION_UP) {
                    v.performClick()
                }
                false
            }
        }
        if (runCatching { manager.addView(view, buildLayoutParams()) }.isSuccess) sensorView = view
    }

    fun detach() {
        val view = sensorView ?: return
        sensorView = null
        runCatching { wm?.removeViewImmediate(view) }
    }

    internal fun buildLayoutParams(): WindowManager.LayoutParams = overlayParams(
        1,
        1,
        0,
        0,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        Gravity.BOTTOM or Gravity.END,
        cutout = false,
    )
}

class StatusBarGuardOverlay(
    private val context: Context,
    private val onPullDownDetected: () -> Unit,
) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var stripView: View? = null
    private var attachedW = 0
    private var attachedH = 0
    private var downY = 0f
    private var pullDispatched = false

    val isAttached: Boolean get() = stripView != null

    fun attach(width: Int, height: Int) {
        val manager = wm ?: return
        if (width <= 0 || height <= 0 || (stripView != null && attachedW == width && attachedH == height)) return
        val params = overlayParams(
            width,
            height,
            0,
            0,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            Gravity.TOP or Gravity.START,
        )
        val existing = stripView
        val target = existing ?: View(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downY = e.rawY
                        pullDispatched = false
                    }
                    MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                        if (!pullDispatched && e.rawY - downY > touchSlop) {
                            pullDispatched = true
                            onPullDownDetected()
                        } else if (e.actionMasked == MotionEvent.ACTION_UP && !pullDispatched) {
                            v.performClick()
                        }
                    }
                    MotionEvent.ACTION_CANCEL -> pullDispatched = false
                }
                true
            }
        }
        val ok = runCatching { if (existing != null) manager.updateViewLayout(target, params) else manager.addView(target, params) }.isSuccess
        if (ok) {
            stripView = target
            attachedW = width
            attachedH = height
        }
    }

    fun detach() {
        val view = stripView ?: return
        stripView = null
        attachedW = 0
        attachedH = 0
        pullDispatched = false
        runCatching { wm?.removeViewImmediate(view) }
    }
}

class ShieldOverlayCallbacks(
    val onSwipeUpToDismiss: () -> Unit,
    val onPullDownFromArmed: () -> Unit = {},
    val onTapWhileArmed: () -> Unit = {},
)

private enum class OverlayState { DETACHED, ARMED, SHOWN }

class QuickSettingsShieldOverlay(
    private val context: Context,
    private val callbacks: ShieldOverlayCallbacks,
) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var overlayView: LinearLayout? = null
    private var subtitleView: TextView? = null
    private var currentRect: ScreenRect? = null
    private var state = OverlayState.DETACHED
    private var downY = 0f
    private var pullDispatched = false

    var lastMutationUptimeMs: Long = -1_000L
        private set
    val isShowing: Boolean get() = state == OverlayState.SHOWN

    fun arm(rect: ScreenRect) = applyState(rect, OverlayState.ARMED)
    fun show(rect: ScreenRect) = applyState(rect, OverlayState.SHOWN)

    fun detach() {
        val view = overlayView ?: return
        overlayView = null
        subtitleView = null
        currentRect = null
        state = OverlayState.DETACHED
        pullDispatched = false
        lastMutationUptimeMs = SystemClock.uptimeMillis()
        runCatching { wm?.removeViewImmediate(view) }
    }

    private fun applyState(rect: ScreenRect, targetState: OverlayState) {
        val manager = wm ?: return
        val skip = state == targetState &&
            when (targetState) {
                OverlayState.ARMED -> currentRect == rect
                OverlayState.SHOWN ->
                    currentRect != null &&
                        abs(currentRect!!.top - rect.top) < 16 &&
                        abs(currentRect!!.bottom - rect.bottom) < 16 &&
                        currentRect!!.width == rect.width
                OverlayState.DETACHED -> true
            }
        if (!rect.isNonEmpty || skip) return
        val existing = overlayView
        val view = existing ?: buildOverlayView()
        view.alpha = if (targetState == OverlayState.SHOWN) 1f else 0f
        if (targetState == OverlayState.SHOWN && state != OverlayState.SHOWN) subtitleView?.setText(R.string.shield_overlay_subtitle)
        val params = overlayParams(
            rect.width,
            rect.height,
            rect.left,
            rect.top,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            Gravity.TOP or Gravity.START,
        )
        val ok = runCatching { if (existing != null) manager.updateViewLayout(view, params) else manager.addView(view, params) }.isSuccess
        if (ok) {
            overlayView = view
            currentRect = rect
            state = targetState
            lastMutationUptimeMs = SystemClock.uptimeMillis()
        }
    }

    private fun buildOverlayView(): LinearLayout {
        fun dp(v: Float) = (v * context.resources.displayMetrics.density).roundToInt()
        fun box(fill: Int, border: Int, r: Float) = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fill)
            cornerRadius = dp(r).toFloat()
            setStroke(dp(1f), border)
        }
        val title = TextView(context).apply {
            setText(R.string.shield_overlay_title)
            setTextColor(0xFFF4F4F5.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        val sub = TextView(context).apply {
            setText(R.string.shield_overlay_subtitle)
            setTextColor(0xFFA1A1AA.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            gravity = Gravity.CENTER
        }.also { subtitleView = it }
        val badge = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(18f), dp(12f), dp(18f), dp(12f))
            background = box(0xF217171C.toInt(), 0xFF2B2E3B.toInt(), 16f)
            addView(title)
            addView(sub)
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(20f), dp(12f), dp(20f), dp(12f))
            background = box(0xCC0D0D11.toInt(), 0x6610B981, 22f)
            addView(badge)
            setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downY = e.rawY
                        pullDispatched = false
                    }
                    MotionEvent.ACTION_MOVE -> if (state == OverlayState.ARMED && !pullDispatched && e.rawY - downY > touchSlop) {
                        pullDispatched = true
                        callbacks.onPullDownFromArmed()
                    }
                    MotionEvent.ACTION_UP -> {
                        val dy = e.rawY - downY
                        if (state == OverlayState.SHOWN) {
                            if (dy < -touchSlop * 2) {
                                callbacks.onSwipeUpToDismiss()
                            } else {
                                subtitleView?.setText(R.string.shield_overlay_unlock_hint)
                                v.performClick()
                            }
                        } else if (state == OverlayState.ARMED && !pullDispatched) {
                            if (dy > touchSlop) {
                                callbacks.onPullDownFromArmed()
                            } else {
                                callbacks.onTapWhileArmed()
                                v.performClick()
                            }
                        }
                        pullDispatched = false
                    }
                    MotionEvent.ACTION_CANCEL -> pullDispatched = false
                }
                true
            }
        }
    }
}
