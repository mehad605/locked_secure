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
 * Low-latency inspector that snapshots Quick Settings & unlock-bouncer nodes across active
 * SystemUI shade windows while locked.
 *
 * Skips tiny `StatusBar`-only windows, checks unlock/emergency safety IDs first, adapts away from
 * dead OEM fast-ID lookups once BFS discovers tiles on custom ROMs (Realme UI, MIUI, XOS), and
 * prunes notification-row subtrees so lock-screen messages never slow down or starve tile detection.
 */
class AccessibilityShadeInspector {
    private val learnedQsIds = LinkedHashSet<String>()
    private var skipGenericFastQsIds: Boolean = false

    /**
     * Snapshots relevant nodes across active SystemUI shade windows, or returns an empty list if no
     * SystemUI shade window is currently active.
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
            snapshots.addAll(queryFastIds(root, pkg))
        }
        if (snapshots.isEmpty() && allowDeepFallback) {
            val remainingBudget = intArrayOf(MAX_FALLBACK_NODES)
            for (root in roots) {
                if (remainingBudget[0] > 0) {
                    snapshots.addAll(walkBoundedBfs(root, remainingBudget))
                } else {
                    ShadeInspectorHelpers.recycleIfNeeded(root)
                }
            }
            if (snapshots.isNotEmpty()) {
                learnDiscoveredIds(snapshots)
                skipGenericFastQsIds = true
            }
        } else {
            roots.forEach(ShadeInspectorHelpers::recycleIfNeeded)
        }
        return snapshots
    }

    /**
     * Returns `(widthPx, heightPx, statusBarHeightPx)` using a consistent display source of truth
     * and accurate `StatusBar` height resolution across API 24–36 notch & punch-hole displays.
     */
    fun measureDisplay(service: AccessibilityService): Triple<Int, Int, Int> {
        val dm = service.resources.displayMetrics
        val minStatusBar = (DEFAULT_STATUS_BAR_DP * dm.density).toInt().coerceAtLeast(1)
        val systemBarHeight = ShadeInspectorHelpers.measureStatusBarWindowPx(service, minStatusBar)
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

    private fun queryFastIds(
        root: AccessibilityNodeInfo,
        pkg: String,
    ): List<ShadeNodeSnapshot> {
        val snapshots = ArrayList<ShadeNodeSnapshot>(FAST_CAPACITY)
        val rect = Rect()
        val ids =
            if (skipGenericFastQsIds) {
                SAFETY_LOOKUP_IDS + learnedQsIds
            } else {
                SAFETY_LOOKUP_IDS + QS_LOOKUP_IDS + learnedQsIds
            }
        for (idName in ids) {
            val fullId = if (idName.contains(":id/")) idName else "$pkg:id/$idName"
            val matches =
                runCatching { root.findAccessibilityNodeInfosByViewId(fullId) }.getOrNull().orEmpty()
            for (node in matches) {
                if (node.isVisibleToUser) {
                    node.getBoundsInScreen(rect)
                    snapshots.add(toSnapshot(node, rect))
                }
                ShadeInspectorHelpers.recycleIfNeeded(node)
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
            ShadeInspectorHelpers.enqueueChildrenIfAllowed(node, queue, budget[0])
            ShadeInspectorHelpers.recycleIfNeeded(node)
        }
        while (queue.isNotEmpty()) {
            ShadeInspectorHelpers.recycleIfNeeded(queue.removeFirst())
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
                    !QS_LOOKUP_IDS.contains(local) &&
                    LEARNABLE_ID_TOKENS.any { token -> local.contains(token) }
            if (isQsCandidate && learnedQsIds.size < MAX_LEARNED_IDS) {
                learnedQsIds.add(fullId)
            }
        }
    }

    private fun findSystemUiRoots(service: AccessibilityService): List<AccessibilityNodeInfo> {
        val minShadeHeight = (MIN_SHADE_WINDOW_DP * service.resources.displayMetrics.density).toInt()
        val scoredRoots = collectWindowSystemUiRoots(service, minShadeHeight)
        if (scoredRoots.isEmpty()) {
            val activeRoot = service.rootInActiveWindow
            if (activeRoot != null && isSystemUiPackage(activeRoot.packageName?.toString())) {
                scoredRoots.add(1 to activeRoot)
            } else if (activeRoot != null) {
                ShadeInspectorHelpers.recycleIfNeeded(activeRoot)
            }
        }
        scoredRoots.sortByDescending { it.first }
        return scoredRoots.map { it.second }
    }

    private fun collectWindowSystemUiRoots(
        service: AccessibilityService,
        minShadeHeight: Int,
    ): ArrayList<Pair<Int, AccessibilityNodeInfo>> {
        val scoredRoots = ArrayList<Pair<Int, AccessibilityNodeInfo>>(4)
        val windows = runCatching { service.windows }.getOrNull().orEmpty()
        val bounds = Rect()
        for (window in windows) {
            val isOverlay = window.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY
            window.getBoundsInScreen(bounds)
            val root = if (!isOverlay && bounds.height() >= minShadeHeight) window.root else null
            if (root != null) {
                if (isSystemUiPackage(root.packageName?.toString())) {
                    scoredRoots.add(bounds.height() to root)
                } else {
                    ShadeInspectorHelpers.recycleIfNeeded(root)
                }
            }
        }
        return scoredRoots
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
        const val MAX_FALLBACK_NODES = 140
        const val MAX_LEARNED_IDS = 8
        const val DEFAULT_STATUS_BAR_DP = 24f
        const val MIN_SHADE_WINDOW_DP = 72f
        const val SYSTEM_UI_PACKAGE = "com.android.systemui"
        const val SYSTEM_UI_SUFFIX = ".systemui"

        val LEARNABLE_ID_TOKENS =
            listOf("qs_tile", "quick_qs", "qs_panel", "tile_view", "control_center", "brightness")

        val SAFETY_LOOKUP_IDS =
            listOf(
                "keyguard_bouncer",
                "keyguard_pin_view",
                "keyguard_password_view",
                "keyguard_pattern_view",
                "pinEntry",
                "lockPatternView",
                "emergency_call_button",
            )

        val QS_LOOKUP_IDS =
            listOf(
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
