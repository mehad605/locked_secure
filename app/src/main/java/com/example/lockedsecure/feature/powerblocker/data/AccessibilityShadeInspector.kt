package com.example.lockedsecure.feature.powerblocker.data

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.lockedsecure.feature.powerblocker.domain.ScreenRect
import com.example.lockedsecure.feature.powerblocker.domain.ShadeNodeSnapshot

/**
 * Low-latency inspector that snapshots Quick Settings & unlock-bouncer nodes strictly from
 * SystemUI windows while locked.
 *
 * Uses in-process `findAccessibilityNodeInfosByViewId` queries first (~2 ms total) so the
 * Quick-Toggle Shield renders within a single frame as the shade slides down, falling back to
 * a bounded BFS walk only when [allowDeepFallback] is true and no standard container ID matched.
 */
class AccessibilityShadeInspector {
    /**
     * Snapshots relevant nodes from the active SystemUI window, or returns an empty list if no
     * SystemUI window is currently active.
     */
    fun captureSystemUiNodes(
        service: AccessibilityService,
        allowDeepFallback: Boolean = false,
    ): List<ShadeNodeSnapshot> {
        val root = findSystemUiRoot(service) ?: return emptyList()
        val pkg = root.packageName?.toString() ?: SYSTEM_UI_PACKAGE
        val fastSnapshots = queryKnownSystemUiIds(root, pkg)
        val result =
            if (fastSnapshots.isNotEmpty() || !allowDeepFallback) {
                recycleIfNeeded(root)
                fastSnapshots
            } else {
                walkBoundedBfs(root)
            }
        return result
    }

    /**
     * Returns `(widthPx, heightPx, statusBarHeightPx)` for the current service display.
     */
    fun measureDisplay(service: AccessibilityService): Triple<Int, Int, Int> {
        val dm = service.resources.displayMetrics
        val statusBarHeight =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                wm
                    ?.currentWindowMetrics
                    ?.windowInsets
                    ?.getInsets(WindowInsets.Type.statusBars())
                    ?.top ?: 0
            } else {
                (DEFAULT_STATUS_BAR_DP * dm.density).toInt()
            }
        return Triple(dm.widthPixels, dm.heightPixels, statusBarHeight)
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
            val matches =
                runCatching {
                    root.findAccessibilityNodeInfosByViewId(
                        "$pkg:id/$idName",
                    )
                }.getOrNull().orEmpty()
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

    private fun findSystemUiRoot(service: AccessibilityService): AccessibilityNodeInfo? {
        val windows = runCatching { service.windows }.getOrNull().orEmpty()
        var bestRoot: AccessibilityNodeInfo? = null
        var matchedSystemWindow = false
        for (window in windows) {
            val isOverlay = window.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY
            val root = if (!matchedSystemWindow && !isOverlay) window.root else null
            if (root != null) {
                if (isSystemUiPackage(root.packageName?.toString())) {
                    bestRoot?.let(::recycleIfNeeded)
                    bestRoot = root
                    matchedSystemWindow = window.type == AccessibilityWindowInfo.TYPE_SYSTEM
                } else {
                    recycleIfNeeded(root)
                }
            }
        }
        return bestRoot ?: findSystemUiFromActiveWindow(service)
    }

    private fun findSystemUiFromActiveWindow(service: AccessibilityService): AccessibilityNodeInfo? {
        val activeRoot = service.rootInActiveWindow
        val matches = activeRoot != null && isSystemUiPackage(activeRoot.packageName?.toString())
        if (activeRoot != null && !matches) {
            recycleIfNeeded(activeRoot)
        }
        return if (matches) activeRoot else null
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
                "qs_footer",
                "qs_bottom",
                "qs_brightness",
                "brightness_slider",
                "qs_detail",
                "control_center",
            )
    }
}
