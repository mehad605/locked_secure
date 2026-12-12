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
 * Translucent, touch-blocking `TYPE_ACCESSIBILITY_OVERLAY` shield that hugs only the detected
 * Quick Settings toggle area while leaving notifications below readable and touchable
 * (`FLAG_NOT_TOUCH_MODAL`).
 *
 * Includes a 16 px reposition deadzone and records [lastMutationUptimeMs] so layout updates never
 * trigger self-induced `TYPE_WINDOWS_CHANGED` flicker loops.
 */
class QuickSettingsShieldOverlay(
    private val context: Context,
    private val onSwipeUpToDismiss: () -> Unit,
) {
    private val windowManager: WindowManager? =
        context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    private val touchSlop: Int = ViewConfiguration.get(context).scaledTouchSlop

    private var overlayView: LinearLayout? = null
    private var subtitleView: TextView? = null
    private var currentRect: ScreenRect? = null
    private var downY: Float = 0f

    /** Monotonic uptime timestamp of the last overlay add/update/remove committed to WMS. */
    var lastMutationUptimeMs: Long = -1_000L
        private set

    /** True while the frosted visual shield is attached and displayed over an open shade. */
    val isShowing: Boolean get() = overlayView != null

    /** Shows or smoothly repositions the frosted visual shield strictly over [rect]. */
    fun show(rect: ScreenRect) {
        val wm = windowManager ?: return
        val existing = overlayView
        if (!rect.isNonEmpty || (existing != null && !isSignificantlyDifferent(currentRect, rect))) return

        val view = existing ?: buildOverlayView()
        if (existing == null) {
            subtitleView?.setText(R.string.shield_overlay_subtitle)
        }
        if (commitLayout(wm, existing != null, view, buildLayoutParams(rect))) {
            overlayView = view
            currentRect = rect
            lastMutationUptimeMs = SystemClock.uptimeMillis()
        }
    }

    /** Detaches and destroys the overlay window completely. */
    fun detach() {
        val view = overlayView ?: return
        overlayView = null
        subtitleView = null
        currentRect = null
        lastMutationUptimeMs = SystemClock.uptimeMillis()
        runCatching { windowManager?.removeViewImmediate(view) }
    }

    private fun isSignificantlyDifferent(
        previous: ScreenRect?,
        next: ScreenRect,
    ): Boolean {
        if (previous == null) return true
        return abs(previous.top - next.top) >= REPOSITION_DEADZONE_PX ||
            abs(previous.bottom - next.bottom) >= REPOSITION_DEADZONE_PX ||
            previous.width != next.width
    }

    private fun commitLayout(
        wm: WindowManager,
        attached: Boolean,
        view: LinearLayout,
        params: WindowManager.LayoutParams,
    ): Boolean =
        runCatching {
            if (attached) wm.updateViewLayout(view, params) else wm.addView(view, params)
        }.isSuccess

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
            MotionEvent.ACTION_DOWN -> downY = event.rawY
            MotionEvent.ACTION_UP -> {
                val deltaY = event.rawY - downY
                if (deltaY < -touchSlop * SWIPE_UP_MULTIPLIER) {
                    onSwipeUpToDismiss()
                } else {
                    subtitleView?.setText(R.string.shield_overlay_unlock_hint)
                    view.performClick()
                }
            }
        }
        return true
    }

    private companion object {
        const val SHIELD_SURFACE = 0xCC0D0D11.toInt()
        const val SHIELD_BORDER = 0x6610B981
        const val BADGE_SURFACE = 0xF217171C.toInt()
        const val BADGE_BORDER = 0xFF2B2E3B.toInt()
        const val TEXT_PRIMARY = 0xFFF4F4F5.toInt()
        const val TEXT_SECONDARY = 0xFFA1A1AA.toInt()
        const val SWIPE_UP_MULTIPLIER = 2
        const val REPOSITION_DEADZONE_PX = 16
    }
}

private fun Context.dp(value: Float): Int = (value * resources.displayMetrics.density).roundToInt()
