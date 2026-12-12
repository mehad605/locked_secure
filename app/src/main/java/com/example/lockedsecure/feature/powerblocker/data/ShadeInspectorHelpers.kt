package com.example.lockedsecure.feature.powerblocker.data

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Internal Android accessibility-tree helpers used by [AccessibilityShadeInspector].
 */
internal object ShadeInspectorHelpers {
    private const val MAX_STATUS_BAR_DP = 64f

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
        queue: ArrayDeque<AccessibilityNodeInfo>,
        remainingBudget: Int,
    ) {
        val local =
            node.viewIdResourceName
                .orEmpty()
                .substringAfter(":id/", "")
                .lowercase()
        if (local.isNotEmpty() && PRUNED_SUBTREE_IDS.any { token -> local.contains(token) }) return
        val childLimit = minOf(node.childCount, (remainingBudget - queue.size).coerceAtLeast(0))
        for (index in 0 until childLimit) {
            node.getChild(index)?.let { queue.addLast(it) }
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

    fun recycleIfNeeded(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            @Suppress("DEPRECATION")
            node.recycle()
        }
    }
}
