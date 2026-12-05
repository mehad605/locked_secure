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
    /**
     * Snapshots relevant nodes across active SystemUI windows, or returns an empty list if no
     * SystemUI window is currently active.
     */
    fun captureSystemUiNodes(
        service: AccessibilityService,
        allowDeepFallback: Boolean = false,
    ): List<ShadeNodeSnapshot> {
        val roots = findSystemUiRoots(service)
        if (roots.isEmpty()) return emptyList()

        val snapshots = ArrayList<ShadeNodeSnapshot>(FAST_CAPACITY)
        for (root in roots) {
            val pkg = root.packageName?.toString() ?: SYSTEM_UI_PACKAGE
            snapshots.addAll(queryKnownSystemUiIds(root, pkg))
        }
        if (snapshots.isEmpty() && allowDeepFallback) {
            snapshots.addAll(walkBoundedBfs(roots.first()))
            roots.drop(1).forEach(::recycleIfNeeded)
        } else {
            roots.forEach(::recycleIfNeeded)
        }
        return snapshots
    }

    /**
     * Returns `(widthPx, heightPx, statusBarHeightPx)` using a consistent display source of truth
     * and ensuring `statusBarHeightPx` is never zero on service contexts.
     */
    fun measureDisplay(service: AccessibilityService): Triple<Int, Int, Int> {
        val dm = service.resources.displayMetrics
        val minStatusBar = (DEFAULT_STATUS_BAR_DP * dm.density).toInt().coerceAtLeast(1)
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            val bounds = wm.maximumWindowMetrics.bounds
            val insetTop =
                wm.currentWindowMetrics.windowInsets
                    .getInsets(WindowInsets.Type.statusBars())
                    .top
            Triple(bounds.width(), bounds.height(), maxOf(insetTop, minStatusBar))
        } else {
            val realMetrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm?.defaultDisplay?.getRealMetrics(realMetrics)
            val width = if (realMetrics.widthPixels > 0) realMetrics.widthPixels else dm.widthPixels
            val height = if (realMetrics.heightPixels > 0) realMetrics.heightPixels else dm.heightPixels
            Triple(width, height, minStatusBar)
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
        for (idName in FAST_LOOKUP_IDS) {
            val fullId = "$pkg:id/$idName"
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

    private fun walkBoundedBfs(root: AccessibilityNodeInfo): List<ShadeNodeSnapshot> {
        val snapshots = ArrayList<ShadeNodeSnapshot>(FALLBACK_CAPACITY)
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        val rect = Rect()
        queue.add(root)
        while (queue.isNotEmpty() && snapshots.size < MAX_FALLBACK_NODES) {
            val node = queue.removeFirst()
            node.getBoundsInScreen(rect)
            snapshots.add(toSnapshot(node, rect))
            val remaining = MAX_FALLBACK_NODES - snapshots.size - queue.size
            val childLimit = minOf(node.childCount, remaining.coerceAtLeast(0))
            for (index in 0 until childLimit) {
                node.getChild(index)?.let { queue.addLast(it) }
            }
            recycleIfNeeded(node)
        }
        while (queue.isNotEmpty()) {
            recycleIfNeeded(queue.removeFirst())
        }
        return snapshots
    }

    private fun findSystemUiRoots(service: AccessibilityService): List<AccessibilityNodeInfo> {
        val roots = ArrayList<AccessibilityNodeInfo>(2)
        val windows = runCatching { service.windows }.getOrNull().orEmpty()
        for (window in windows) {
            val isOverlay = window.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY
            val root = if (!isOverlay) window.root else null
            if (root != null) {
                if (isSystemUiPackage(root.packageName?.toString())) {
                    roots.add(root)
                } else {
                    recycleIfNeeded(root)
                }
            }
        }
        if (roots.isEmpty()) {
            val activeRoot = service.rootInActiveWindow
            if (activeRoot != null && isSystemUiPackage(activeRoot.packageName?.toString())) {
                roots.add(activeRoot)
            } else if (activeRoot != null) {
                recycleIfNeeded(activeRoot)
            }
        }
        return roots
    }

    private fun toSnapshot(
        node: AccessibilityNodeInfo,
        rect: Rect,
    ): ShadeNodeSnapshot =
        ShadeNodeSnapshot(
            viewId = node.viewIdResourceName,
            className = node.className?.toString(),
            contentDescription = node.contentDescription?.toString(),
            text = node.text?.toString(),
            bounds = ScreenRect(rect.left, rect.top, rect.right, rect.bottom),
            isVisibleToUser = node.isVisibleToUser,
        )

    private fun recycleIfNeeded(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            @Suppress("DEPRECATION")
            node.recycle()
        }
    }

    private companion object {
        const val FAST_CAPACITY = 16
        const val FALLBACK_CAPACITY = 64
        const val MAX_FALLBACK_NODES = 200
        const val DEFAULT_STATUS_BAR_DP = 24f
        const val SYSTEM_UI_PACKAGE = "com.android.systemui"
        const val SYSTEM_UI_SUFFIX = ".systemui"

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
