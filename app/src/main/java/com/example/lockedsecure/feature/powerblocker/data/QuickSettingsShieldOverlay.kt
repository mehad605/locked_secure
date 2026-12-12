package com.example.lockedsecure.feature.powerblocker.data

import android.content.Context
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

/**
 * Callback bundle for [QuickSettingsShieldOverlay] interactions across both `ARMED` and `SHOWN` states.
 */
class ShieldOverlayCallbacks(
    val onSwipeUpToDismiss: () -> Unit,
    val onPullDownFromArmed: () -> Unit = {},
    val onTapWhileArmed: () -> Unit = {},
)

/**
 * Three-state `TYPE_ACCESSIBILITY_OVERLAY` guard covering the Quick Settings toggle region:
 *
 * - **`DETACHED`:** No window attached (unlocked, screen off, Off mode, in-call, or PIN/bouncer).
 * - **`ARMED`:** Completely invisible (`alpha = 0f`), touch-absorbing **0 ms** barrier strictly
 *   over the upper lock-screen clock / top Quick Settings row (`statusBarHeight .. 24%`). Blocks
 *   taps on half-pulled Silent/Wi-Fi/Data toggles from millisecond 0, triggers 0 ms pull-down on
 *   downward swipes, and never flashes on bare-lock-screen taps.
 * - **`SHOWN`:** Frosted `"Quick Toggles Locked"` shield hugging live Quick Settings bounds while
 *   leaving notifications below readable and touchable (`FLAG_NOT_TOUCH_MODAL`).
 */
class QuickSettingsShieldOverlay(
    private val context: Context,
    private val callbacks: ShieldOverlayCallbacks,
) {
    private val windowManager: WindowManager? =
        context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    private val touchSlop: Int = ViewConfiguration.get(context).scaledTouchSlop

    private var overlayView: LinearLayout? = null
    private var subtitleView: TextView? = null
    private var currentRect: ScreenRect? = null
    private var state: OverlayState = OverlayState.DETACHED
    private var downY: Float = 0f
    private var pullDispatched: Boolean = false

    /** Monotonic uptime timestamp of the last overlay add/update/remove committed to WMS. */
    var lastMutationUptimeMs: Long = -1_000L
        private set

    /** True while the frosted visual shield is actively displayed over an open shade. */
    val isShowing: Boolean get() = state == OverlayState.SHOWN

    /** Pre-arms the invisible (`alpha = 0f`) 0 ms touch barrier strictly over [rect]. */
    fun arm(rect: ScreenRect) {
        applyState(rect, OverlayState.ARMED)
    }

    /** Shows or smoothly repositions the frosted visual shield strictly over [rect]. */
    fun show(rect: ScreenRect) {
        applyState(rect, OverlayState.SHOWN)
    }

    /** Detaches and destroys the overlay window completely. */
    fun detach() {
        val view = overlayView ?: return
        overlayView = null
        subtitleView = null
        currentRect = null
        state = OverlayState.DETACHED
        pullDispatched = false
        lastMutationUptimeMs = SystemClock.uptimeMillis()
        runCatching { windowManager?.removeViewImmediate(view) }
    }

    private fun applyState(
        rect: ScreenRect,
        targetState: OverlayState,
    ) {
        val wm = windowManager ?: return
        if (!rect.isNonEmpty || shouldSkipStateUpdate(state, targetState, currentRect, rect)) return

        val existing = overlayView
        val view = existing ?: buildOverlayView()
        view.alpha = if (targetState == OverlayState.SHOWN) 1f else 0f
        if (targetState == OverlayState.SHOWN && state != OverlayState.SHOWN) {
            subtitleView?.setText(R.string.shield_overlay_subtitle)
        }
        val params = buildLayoutParams(rect)
        val ok = commitWindowLayout(wm, existing != null, view, params)
        if (ok) {
            overlayView = view
            currentRect = rect
            state = targetState
            lastMutationUptimeMs = SystemClock.uptimeMillis()
        }
    }

    private fun buildLayoutParams(rect: ScreenRect): WindowManager.LayoutParams {
        val flags =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        return WindowManager
            .LayoutParams(
                rect.width,
                rect.height,
                rect.left,
                rect.top,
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

    private fun buildOverlayView(): LinearLayout {
        val padH = context.dp(18f)
        val padV = context.dp(12f)
        val title =
            TextView(context).apply {
                setText(R.string.shield_overlay_title)
                setTextColor(TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                gravity = Gravity.CENTER
            }
        val subtitle =
            TextView(context).apply {
                setText(R.string.shield_overlay_subtitle)
                setTextColor(TEXT_SECONDARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                gravity = Gravity.CENTER
            }
        subtitleView = subtitle

        val badge =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(padH, padV, padH, padV)
                background = roundedBox(BADGE_SURFACE, BADGE_BORDER, 16f)
                addView(title)
                addView(subtitle)
            }

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(context.dp(20f), context.dp(12f), context.dp(20f), context.dp(12f))
            background = roundedBox(SHIELD_SURFACE, SHIELD_BORDER, 22f)
            addView(badge)
            setOnTouchListener(::handleOverlayTouch)
        }
    }

    private fun roundedBox(
        fillColor: Int,
        borderColor: Int,
        radiusDp: Float,
    ): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            cornerRadius = context.dp(radiusDp).toFloat()
            setStroke(context.dp(1f), borderColor)
        }

    private fun handleOverlayTouch(
        view: View,
        event: MotionEvent,
    ): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = event.rawY
                pullDispatched = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (state == OverlayState.ARMED && !pullDispatched && event.rawY - downY > touchSlop) {
                    pullDispatched = true
                    callbacks.onPullDownFromArmed()
                }
            }
            MotionEvent.ACTION_UP -> handleTouchUp(view, event.rawY - downY)
            MotionEvent.ACTION_CANCEL -> pullDispatched = false
        }
        return true
    }

    private fun handleTouchUp(
        view: View,
        deltaY: Float,
    ) {
        if (state == OverlayState.SHOWN) {
            if (deltaY < -touchSlop * SWIPE_UP_MULTIPLIER) {
                callbacks.onSwipeUpToDismiss()
            } else {
                subtitleView?.setText(R.string.shield_overlay_unlock_hint)
                view.performClick()
            }
        } else if (state == OverlayState.ARMED && !pullDispatched) {
            if (deltaY > touchSlop) {
                callbacks.onPullDownFromArmed()
            } else {
                callbacks.onTapWhileArmed()
                view.performClick()
            }
        }
        pullDispatched = false
    }

    private companion object {
        const val SHIELD_SURFACE = 0xCC0D0D11.toInt()
        const val SHIELD_BORDER = 0x6610B981
        const val BADGE_SURFACE = 0xF217171C.toInt()
        const val BADGE_BORDER = 0xFF2B2E3B.toInt()
        const val TEXT_PRIMARY = 0xFFF4F4F5.toInt()
        const val TEXT_SECONDARY = 0xFFA1A1AA.toInt()
        const val SWIPE_UP_MULTIPLIER = 2
    }
}

private enum class OverlayState {
    DETACHED,
    ARMED,
    SHOWN,
}

private const val REPOSITION_DEADZONE_PX = 16

private fun shouldSkipStateUpdate(
    currentState: OverlayState,
    targetState: OverlayState,
    currentRect: ScreenRect?,
    nextRect: ScreenRect,
): Boolean =
    currentState == targetState &&
        when (targetState) {
            OverlayState.ARMED -> currentRect == nextRect
            OverlayState.SHOWN -> !isSignificantlyDifferent(currentRect, nextRect)
            OverlayState.DETACHED -> true
        }

private fun commitWindowLayout(
    wm: WindowManager,
    attached: Boolean,
    view: View,
    params: WindowManager.LayoutParams,
): Boolean =
    runCatching {
        if (attached) wm.updateViewLayout(view, params) else wm.addView(view, params)
    }.isSuccess

private fun isSignificantlyDifferent(
    previous: ScreenRect?,
    next: ScreenRect,
): Boolean =
    previous == null ||
        abs(previous.top - next.top) >= REPOSITION_DEADZONE_PX ||
        abs(previous.bottom - next.bottom) >= REPOSITION_DEADZONE_PX ||
        previous.width != next.width

private fun Context.dp(value: Float): Int = (value * resources.displayMetrics.density).roundToInt()
