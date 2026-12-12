package com.example.lockedsecure.feature.powerblocker.data

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.lockedsecure.feature.powerblocker.domain.ScreenRect
import com.example.lockedsecure.feature.powerblocker.domain.ShadeNodeSnapshot

/**
 * Low-latency inspector that snapshots Quick Settings & unlock-bouncer nodes across all active
 * SystemUI windows while locked (handling split StatusBar / NotificationShade / ControlCenter
 * windows across AOSP, Realme UI, MIUI, Infinix XOS, and Samsung One UI).
 */
class AccessibilityShadeInspector {
    private val learnedQsIds = LinkedHashSet<String>()

    /**
     * Snapshots relevant nodes across active SystemUI windows, or returns an empty list if no
     * SystemUI window is currently active.
     */
    fun captureSystemUiNodes(
        service: AccessibilityService,
        allowDeepFallback: Boolean = true,
    ): List<ShadeNodeSnapshot> {
        val roots = findSystemUiRoots(service)
        if (roots.isEmpty()) return emptyList()

        val snapshots = ArrayList<ShadeNodeSnapshot>(FAST_CAPACITY)
        for (root in roots) {
            val pkg = root.packageName?.toString() ?: SYSTEM_UI_PACKAGE
            snapshots.addAll(queryKnownSystemUiIds(root, pkg))
        }
        if (snapshots.isEmpty() && allowDeepFallback) {
            val remainingBudget = intArrayOf(MAX_FALLBACK_NODES)
            for (root in roots) {
                if (remainingBudget[0] > 0) {
                    snapshots.addAll(walkBoundedBfs(root, remainingBudget))
                } else {
                    recycleIfNeeded(root)
                }
            }
            learnDiscoveredIds(snapshots)
        } else {
            roots.forEach(::recycleIfNeeded)
        }
        return snapshots
    }

    /**
     * Returns `(widthPx, heightPx, statusBarHeightPx)` using a consistent display source of truth
     * and accurate `status_bar_height` resolution across API 24–36 notch & punch-hole displays.
     */
    fun measureDisplay(service: AccessibilityService): Triple<Int, Int, Int> {
        val dm = service.resources.displayMetrics
        val minStatusBar = (DEFAULT_STATUS_BAR_DP * dm.density).toInt().coerceAtLeast(1)
        val systemBarHeight = service.measureStatusBarWindowPx(minStatusBar)
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            val bounds = wm.maximumWindowMetrics.bounds
            val insetTop =
                wm.currentWindowMetrics.windowInsets
                    .getInsets(WindowInsets.Type.statusBars())
                    .top
            Triple(bounds.width(), bounds.height(), maxOf(insetTop, systemBarHeight, minStatusBar))
        } else {
            val realMetrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm?.defaultDisplay?.getRealMetrics(realMetrics)
            val width = if (realMetrics.widthPixels > 0) realMetrics.widthPixels else dm.widthPixels
            val height = if (realMetrics.heightPixels > 0) realMetrics.heightPixels else dm.heightPixels
            Triple(width, height, maxOf(systemBarHeight, minStatusBar))
        }
    }

    /** Returns true when [packageName] belongs to Android or OEM SystemUI. */
    fun isSystemUiPackage(packageName: String?): Boolean =
        packageName != null &&
            (packageName == SYSTEM_UI_PACKAGE || packageName.endsWith(SYSTEM_UI_SUFFIX))

    private fun queryKnownSystemUiIds(
        root: AccessibilityNodeInfo,
        pkg: String,
    ): List<ShadeNodeSnapshot> {
        val snapshots = ArrayList<ShadeNodeSnapshot>(FAST_CAPACITY)
        val rect = Rect()
        val ids = if (learnedQsIds.isEmpty()) FAST_LOOKUP_IDS else FAST_LOOKUP_IDS + learnedQsIds
        for (idName in ids) {
            val fullId = if (idName.contains(":id/")) idName else "$pkg:id/$idName"
            val matches =
                runCatching { root.findAccessibilityNodeInfosByViewId(fullId) }.getOrNull().orEmpty()
            for (node in matches) {
                if (node.isVisibleToUser) {
                    node.getBoundsInScreen(rect)
                    snapshots.add(toSnapshot(node, rect))
                }
                recycleIfNeeded(node)
            }
        }
        return snapshots
    }

    private fun walkBoundedBfs(
        root: AccessibilityNodeInfo,
        budget: IntArray,
    ): List<ShadeNodeSnapshot> {
        val snapshots = ArrayList<ShadeNodeSnapshot>(FALLBACK_CAPACITY)
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        val rect = Rect()
        queue.add(root)
        while (queue.isNotEmpty() && budget[0] > 0) {
            val node = queue.removeFirst()
            budget[0]--
            node.getBoundsInScreen(rect)
            snapshots.add(toSnapshot(node, rect))
            enqueueChildrenIfAllowed(node, queue, budget[0])
            recycleIfNeeded(node)
        }
        while (queue.isNotEmpty()) {
            recycleIfNeeded(queue.removeFirst())
        }
        return snapshots
    }

    private fun learnDiscoveredIds(snapshots: List<ShadeNodeSnapshot>) {
        if (learnedQsIds.size >= MAX_LEARNED_IDS) return
        for (snapshot in snapshots) {
            val fullId = snapshot.viewId ?: continue
            val local = fullId.substringAfter(":id/", "").lowercase()
            val isQsCandidate =
                local.isNotEmpty() &&
                    !FAST_LOOKUP_IDS.contains(local) &&
                    LEARNABLE_ID_TOKENS.any { token -> local.contains(token) }
            if (isQsCandidate && learnedQsIds.size < MAX_LEARNED_IDS) {
                learnedQsIds.add(fullId)
            }
        }
    }

    private fun findSystemUiRoots(service: AccessibilityService): List<AccessibilityNodeInfo> {
        val scoredRoots = ArrayList<Pair<Int, AccessibilityNodeInfo>>(4)
        val windows = runCatching { service.windows }.getOrNull().orEmpty()
        val bounds = Rect()
        for (window in windows) {
            val isOverlay = window.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY
            val root = if (!isOverlay) window.root else null
            if (root != null) {
                if (isSystemUiPackage(root.packageName?.toString())) {
                    window.getBoundsInScreen(bounds)
                    scoredRoots.add(bounds.height() to root)
                } else {
                    recycleIfNeeded(root)
                }
            }
        }
        if (scoredRoots.isEmpty()) {
            val activeRoot = service.rootInActiveWindow
            if (activeRoot != null && isSystemUiPackage(activeRoot.packageName?.toString())) {
                scoredRoots.add(1 to activeRoot)
            } else if (activeRoot != null) {
                recycleIfNeeded(activeRoot)
            }
        }
        // Inspect the tallest SystemUI window first (NotificationShade / ControlCenter before StatusBar)
        scoredRoots.sortByDescending { it.first }
        return scoredRoots.map { it.second }
    }

    private fun toSnapshot(
        node: AccessibilityNodeInfo,
        rect: Rect,
    ): ShadeNodeSnapshot {
        val bounds = ScreenRect(rect.left, rect.top, rect.right, rect.bottom)
        return ShadeNodeSnapshot(
            viewId = node.viewIdResourceName,
            className = node.className?.toString(),
            contentDescription = node.contentDescription?.toString(),
            text = node.text?.toString(),
            bounds = bounds,
            isVisibleToUser = node.isVisibleToUser,
            isClickable = node.isClickable,
        )
    }

    private companion object {
        const val FAST_CAPACITY = 16
        const val FALLBACK_CAPACITY = 64
        const val MAX_FALLBACK_NODES = 160
        const val MAX_LEARNED_IDS = 8
        const val DEFAULT_STATUS_BAR_DP = 24f
        const val SYSTEM_UI_PACKAGE = "com.android.systemui"
        const val SYSTEM_UI_SUFFIX = ".systemui"

        val LEARNABLE_ID_TOKENS =
            listOf(
                "qs_tile",
                "quick_qs",
                "qs_panel",
                "tile_view",
                "control_center",
                "brightness",
            )

        val FAST_LOOKUP_IDS =
            listOf(
                // Unlock & emergency safety exclusions checked in-process first
                "keyguard_bouncer",
                "keyguard_pin_view",
                "keyguard_password_view",
                "keyguard_pattern_view",
                "pinEntry",
                "lockPatternView",
                "emergency_call_button",
                // Cross-OEM Quick Settings toggle & brightness containers
                "quick_qs_panel",
                "quick_settings_panel",
                "tile_page",
                "qs_panel",
                "qs_container",
                "qs_pager",
                "qs_footer",
                "qs_bottom",
                "qs_brightness",
                "brightness_slider",
                "toggle_slider",
                "qs_tile",
                "tile_view",
                "quick_tile",
                "qs_detail",
                "control_center",
                "miui_qs",
                "oplus_qs",
                "color_qs",
                "xos_qs",
            )
    }
}

private fun enqueueChildrenIfAllowed(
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

private val PRUNED_SUBTREE_IDS =
    listOf(
        "notification_stack_scroller",
        "expandable_notification_row",
        "keyguard_clock",
        "keyguard_bottom_area",
        "keyguard_indication",
    )

private fun AccessibilityService.measureStatusBarWindowPx(minStatusBarPx: Int): Int {
    val maxStatusBarPx = (MAX_STATUS_BAR_DP * resources.displayMetrics.density).toInt()
    val bounds = Rect()
    var detected = 0
    val windows = runCatching { this.windows }.getOrNull().orEmpty()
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

private const val MAX_STATUS_BAR_DP = 64f

private fun recycleIfNeeded(node: AccessibilityNodeInfo) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        @Suppress("DEPRECATION")
        node.recycle()
    }
}
