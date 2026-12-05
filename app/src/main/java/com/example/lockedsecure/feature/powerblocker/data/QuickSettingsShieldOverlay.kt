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
 * Manages a pre-warmed `TYPE_ACCESSIBILITY_OVERLAY` guard bar positioned strictly over the
 * Quick Settings tile area while the device is locked.
 *
 * Pre-warming on `ACTION_SCREEN_ON` keeps a `0x0`, `View.GONE`, `FLAG_NOT_TOUCHABLE` surface
 * ready while locked so revealing the shield when the tray is pulled down takes a single frame
 * (< 3 ms) with zero view inflation or SurfaceFlinger allocation delay. Calling [detach] on
 * unlock or screen-off removes the window completely.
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
    private var visible: Boolean = false
    private var downY: Float = 0f

    /** True while the Quick-Toggle Shield overlay is visibly blocking touches. */
    val isShowing: Boolean get() = visible

    /** Pre-allocates and attaches a hidden `0x0` non-touchable surface while the lock screen wakes. */
    fun preWarm() {
        val wm = windowManager ?: return
        if (overlayView != null) return
        val view = buildOverlayView().apply { visibility = View.GONE }
        val params = buildLayoutParams(HIDDEN_RECT, touchable = false)
        if (runCatching { wm.addView(view, params) }.isSuccess) {
            overlayView = view
            currentRect = null
            visible = false
        }
    }

    /** Reveals or repositions the shield overlay to match [rect] with minimal single-frame latency. */
    fun show(rect: ScreenRect) {
        val wm = windowManager
        val shouldSkip = wm == null || !rect.isNonEmpty || (visible && currentRect == rect)
        if (shouldSkip) return

        val params = buildLayoutParams(rect, touchable = true)
        val existing = overlayView
        if (existing != null) {
            existing.visibility = View.VISIBLE
            subtitleView?.setText(R.string.shield_overlay_subtitle)
            runCatching { wm?.updateViewLayout(existing, params) }
            currentRect = rect
            visible = true
        } else {
            val view = buildOverlayView()
            if (runCatching { wm?.addView(view, params) }.isSuccess) {
                overlayView = view
                currentRect = rect
                visible = true
            }
        }
    }

    /** Hides the overlay immediately while keeping the surface pre-warmed for the next pull-down. */
    fun hide() {
        val view = overlayView
        if (view == null || !visible) return
        visible = false
        currentRect = null
        view.visibility = View.GONE
        val hiddenParams = buildLayoutParams(HIDDEN_RECT, touchable = false)
        runCatching { windowManager?.updateViewLayout(view, hiddenParams) }
    }

    /** Detaches and destroys the overlay window completely (called on unlock or screen off). */
    fun detach() {
        val view = overlayView ?: return
        overlayView = null
        subtitleView = null
        currentRect = null
        visible = false
        runCatching { windowManager?.removeViewImmediate(view) }
    }

    private fun buildLayoutParams(
        rect: ScreenRect,
        touchable: Boolean,
    ): WindowManager.LayoutParams {
        val baseFlags =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        val flags =
            if (touchable) {
                baseFlags
            } else {
                baseFlags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            }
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
                background = roundedBox(BADGE_SURFACE, BADGE_BORDER, 16f)
                addView(title)
                addView(subtitle)
            }

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(20f), dp(12f), dp(20f), dp(12f))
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
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(1f), borderColor)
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
        val HIDDEN_RECT = ScreenRect(0, 0, 0, 0)
        const val SHIELD_SURFACE = 0xB30D0D11.toInt()
        const val SHIELD_BORDER = 0x5510B981
        const val BADGE_SURFACE = 0xEB17171C.toInt()
        const val BADGE_BORDER = 0xFF2B2E3B.toInt()
        const val TEXT_PRIMARY = 0xFFF4F4F5.toInt()
        const val TEXT_SECONDARY = 0xFFA1A1AA.toInt()
        const val SWIPE_UP_MULTIPLIER = 3
    }
}
