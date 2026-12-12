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
import com.example.lockedsecure.feature.powerblocker.domain.ShadeNodeSnapshot

/**
 * Low-latency inspector that snapshots Quick Settings & unlock-bouncer nodes across active
 * SystemUI windows while locked.
 *
 * Separates unlock-safety ID lookups from Quick Settings ID lookups so a safety hit never
 * suppresses Quick Settings discovery, never permanently disables generic QS IDs, propagates
 * parent clickability to OEM tile label children during BFS, and prunes notification-row subtrees.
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

        val safetyNodes = ArrayList<ShadeNodeSnapshot>(4)
        val qsNodes = ArrayList<ShadeNodeSnapshot>(FAST_CAPACITY)
        for (root in roots) {
            val pkg = root.packageName?.toString() ?: SYSTEM_UI_PACKAGE
            safetyNodes.addAll(queryIds(root, pkg, SAFETY_LOOKUP_IDS))
            val qsIds = if (learnedQsIds.isEmpty()) QS_LOOKUP_IDS else QS_LOOKUP_IDS + learnedQsIds
            qsNodes.addAll(queryIds(root, pkg, qsIds))
        }
        val minTileBottom = (DEFAULT_STATUS_BAR_DP * service.resources.displayMetrics.density).toInt()
        val hasActionableQs = qsNodes.any { it.bounds.bottom > minTileBottom }
        val bfsNodes =
            if (!hasActionableQs && safetyNodes.isEmpty() && allowDeepFallback) {
                collectDeepBfsNodes(roots)
            } else {
                roots.forEach(ShadeInspectorHelpers::recycleIfNeeded)
                emptyList()
            }
        return safetyNodes + qsNodes + bfsNodes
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

    private fun collectDeepBfsNodes(roots: List<AccessibilityNodeInfo>): List<ShadeNodeSnapshot> {
        val snapshots = ArrayList<ShadeNodeSnapshot>(FALLBACK_CAPACITY)
        for (root in roots) {
            snapshots.addAll(walkBoundedBfs(root))
        }
        learnDiscoveredIds(snapshots)
        return snapshots
    }

    private fun queryIds(
        root: AccessibilityNodeInfo,
        pkg: String,
        ids: List<String>,
    ): List<ShadeNodeSnapshot> {
        val snapshots = ArrayList<ShadeNodeSnapshot>(FAST_CAPACITY)
        val rect = Rect()
        for (idName in ids) {
            val fullId = if (idName.contains(":id/")) idName else "$pkg:id/$idName"
            val matches =
                runCatching { root.findAccessibilityNodeInfosByViewId(fullId) }.getOrNull().orEmpty()
            for (node in matches) {
                node.getBoundsInScreen(rect)
                if (node.isVisibleToUser && rect.width() > 0 && rect.height() > 0) {
                    snapshots.add(ShadeInspectorHelpers.toSnapshot(node, rect, node.isClickable))
                }
                ShadeInspectorHelpers.recycleIfNeeded(node)
            }
        }
        return snapshots
    }

    private fun walkBoundedBfs(root: AccessibilityNodeInfo): List<ShadeNodeSnapshot> {
        val snapshots = ArrayList<ShadeNodeSnapshot>(FALLBACK_CAPACITY)
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Boolean>>()
        val rect = Rect()
        var budget = MAX_FALLBACK_NODES_PER_ROOT
        queue.add(root to false)
        while (queue.isNotEmpty() && budget > 0) {
            val (node, parentClickable) = queue.removeFirst()
            budget--
            node.getBoundsInScreen(rect)
            val clickable = node.isClickable || parentClickable
            snapshots.add(ShadeInspectorHelpers.toSnapshot(node, rect, clickable))
            ShadeInspectorHelpers.enqueueChildrenIfAllowed(node, clickable, queue, budget)
            ShadeInspectorHelpers.recycleIfNeeded(node)
        }
        while (queue.isNotEmpty()) {
            ShadeInspectorHelpers.recycleIfNeeded(queue.removeFirst().first)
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
        val scoredRoots = collectWindowSystemUiRoots(service)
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

    private fun collectWindowSystemUiRoots(service: AccessibilityService): ArrayList<Pair<Int, AccessibilityNodeInfo>> {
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
                    ShadeInspectorHelpers.recycleIfNeeded(root)
                }
            }
        }
        return scoredRoots
    }

    private companion object {
        const val FAST_CAPACITY = 16
        const val FALLBACK_CAPACITY = 64
        const val MAX_FALLBACK_NODES_PER_ROOT = 360
        const val MAX_LEARNED_IDS = 8
        const val DEFAULT_STATUS_BAR_DP = 24f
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
