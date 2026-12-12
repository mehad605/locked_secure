package com.example.lockedsecure.feature.powerblocker.data

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode
import com.example.lockedsecure.feature.powerblocker.domain.ScreenRect
import com.example.lockedsecure.feature.powerblocker.domain.ShadeNodeSnapshot
import kotlin.math.roundToInt

/**
 * Internal Android accessibility-tree helpers used by [AccessibilityShadeInspector].
 */
internal object ShadeInspectorHelpers {
    private const val MAX_STATUS_BAR_DP = 64f
    private const val ARMED_BAND_DP = 160f
    private const val MAX_ARMED_RATIO = 0.24f
    private const val SELF_MUTATION_GRACE_MS = 100L
    private const val MUTATION_INSPECT_INTERVAL_MS = 65L

    private val PRUNED_SUBTREE_IDS =
        listOf(
            "notification_stack_scroller",
            "expandable_notification_row",
            "keyguard_clock",
            "keyguard_bottom_area",
            "keyguard_indication",
        )

    fun enqueueChildrenIfAllowed(
        node: AccessibilityNodeInfo,
        parentClickable: Boolean,
        queue: ArrayDeque<Pair<AccessibilityNodeInfo, Boolean>>,
        remainingBudget: Int,
    ) {
        val local =
            node.viewIdResourceName
                .orEmpty()
                .substringAfter(":id/", "")
                .lowercase()
        if (local.isNotEmpty() && PRUNED_SUBTREE_IDS.any { token -> local.contains(token) }) return
        val effectiveClickable = node.isClickable || parentClickable
        val childLimit = minOf(node.childCount, (remainingBudget - queue.size).coerceAtLeast(0))
        for (index in 0 until childLimit) {
            node.getChild(index)?.let { queue.addLast(it to effectiveClickable) }
        }
    }

    fun measureStatusBarWindowPx(
        service: AccessibilityService,
        minStatusBarPx: Int,
    ): Int {
        val maxStatusBarPx = (MAX_STATUS_BAR_DP * service.resources.displayMetrics.density).toInt()
        val bounds = Rect()
        var detected = 0
        val windows = runCatching { service.windows }.getOrNull().orEmpty()
        for (window in windows) {
            if (window.type == AccessibilityWindowInfo.TYPE_SYSTEM) {
                window.getBoundsInScreen(bounds)
                if (bounds.top == 0 && bounds.height() in minStatusBarPx..maxStatusBarPx) {
                    detected = maxOf(detected, bounds.height())
                }
            }
        }
        return detected
    }

    fun toSnapshot(
        node: AccessibilityNodeInfo,
        rect: Rect,
        effectiveClickable: Boolean,
    ): ShadeNodeSnapshot {
        val bounds = ScreenRect(rect.left, rect.top, rect.right, rect.bottom)
        return ShadeNodeSnapshot(
            viewId = node.viewIdResourceName,
            className = node.className?.toString(),
            contentDescription = node.contentDescription?.toString(),
            text = node.text?.toString(),
            bounds = bounds,
            isVisibleToUser = node.isVisibleToUser,
            isClickable = effectiveClickable,
        )
    }

    fun recycleIfNeeded(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            @Suppress("DEPRECATION")
            node.recycle()
        }
    }

    fun armedBandRect(
        display: Triple<Int, Int, Int>,
        density: Float,
    ): ScreenRect {
        val (width, height, statusBarHeight) = display
        val bandHeightPx = (ARMED_BAND_DP * density).roundToInt()
        val bottom = (statusBarHeight + bandHeightPx).coerceAtMost((height * MAX_ARMED_RATIO).toInt())
        return ScreenRect(0, statusBarHeight, width, bottom)
    }

    fun isGuardActive(
        mode: LockScreenShadeMode,
        lockedAndIdle: Boolean,
    ): Boolean = mode != LockScreenShadeMode.ALLOW_SHADE && lockedAndIdle

    fun shouldSkipMutation(
        type: Int,
        isSystemUi: Boolean,
        now: Long,
        lastOverlayMutationMs: Long,
        lastContentInspectMs: Long,
    ): Boolean =
        when {
            type == AccessibilityEvent.TYPE_WINDOWS_CHANGED -> now - lastOverlayMutationMs < SELF_MUTATION_GRACE_MS
            isContentOrScrollEvent(type) -> !isSystemUi || now - lastContentInspectMs < MUTATION_INSPECT_INTERVAL_MS
            else -> false
        }

    fun isContentOrScrollEvent(type: Int): Boolean =
        type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED || type == AccessibilityEvent.TYPE_VIEW_SCROLLED
}
