package com.example.lockedsecure.feature.powerblocker.data

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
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
import kotlin.math.roundToInt

/**
 * Manages a lightweight `TYPE_ACCESSIBILITY_OVERLAY` guard bar positioned strictly over the
 * Quick Settings tile area while the device is locked.
 *
 * Notifications below [ScreenRect.bottom] remain completely visible and interactive. Swiping up
 * on the guard bar invokes [onSwipeUpToDismiss] to smoothly collapse the notification shade.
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

    /** True while the Quick-Toggle Shield overlay is attached to [WindowManager]. */
    val isShowing: Boolean get() = overlayView != null

    /** Displays or repositions the shield overlay to match [rect] without visual flicker. */
    fun show(rect: ScreenRect) {
        val wm = windowManager
        val shouldSkip = wm == null || !rect.isNonEmpty || (overlayView != null && currentRect == rect)
        if (shouldSkip) return

        val params = buildLayoutParams(rect)
        val existing = overlayView
        if (existing != null) {
            runCatching { wm?.updateViewLayout(existing, params) }
            currentRect = rect
        } else {
            val view = buildOverlayView()
            if (runCatching { wm?.addView(view, params) }.isSuccess) {
                overlayView = view
                currentRect = rect
            }
        }
    }

    /** Detaches and clears the shield overlay if currently displayed. */
    fun hide() {
        val view = overlayView ?: return
        overlayView = null
        subtitleView = null
        currentRect = null
        runCatching { windowManager?.removeViewImmediate(view) }
    }

    private fun buildLayoutParams(rect: ScreenRect): WindowManager.LayoutParams {
        val flags =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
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
        val padH = dp(18f)
        val padV = dp(12f)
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
                background = buildBadgeBackground()
                addView(title)
                addView(subtitle)
            }

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(20f), dp(12f), dp(20f), dp(12f))
            background = buildShieldBackground()
            addView(badge)
            setOnTouchListener(::handleOverlayTouch)
        }
    }

    private fun buildShieldBackground(): GradientDrawable {
        val radius = dp(22f).toFloat()
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(SHIELD_SURFACE)
            cornerRadius = radius
            setStroke(dp(1f), SHIELD_BORDER)
        }
    }

    private fun buildBadgeBackground(): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(BADGE_SURFACE)
            cornerRadius = dp(16f).toFloat()
            setStroke(dp(1f), BADGE_BORDER)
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

    private fun dp(value: Float): Int = (value * context.resources.displayMetrics.density).roundToInt()

    private companion object {
        const val SHIELD_SURFACE = 0xB30D0D11.toInt()
        const val SHIELD_BORDER = 0x5510B981
        const val BADGE_SURFACE = 0xEB17171C.toInt()
        const val BADGE_BORDER = 0xFF2B2E3B.toInt()
        const val TEXT_PRIMARY = 0xFFF4F4F5.toInt()
        const val TEXT_SECONDARY = 0xFFA1A1AA.toInt()
        const val SWIPE_UP_MULTIPLIER = 3
    }
}
