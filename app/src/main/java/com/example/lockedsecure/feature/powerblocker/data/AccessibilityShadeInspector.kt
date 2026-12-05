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
 * Extracts a bounded list of [ShadeNodeSnapshot]s strictly from SystemUI windows while locked.
 *
 * Never inspects non-SystemUI application windows, caps traversal at [MAX_NODES] to bound CPU
 * cost, and recycles obtained child nodes on API < 33 to avoid leaks.
 */
class AccessibilityShadeInspector {
    /**
     * Snapshots visible nodes from the active SystemUI shade/system window, or returns an empty
     * list if no SystemUI window is currently active.
     */
    fun captureSystemUiNodes(service: AccessibilityService): List<ShadeNodeSnapshot> {
        val root = findSystemUiRoot(service) ?: return emptyList()
        val snapshots = ArrayList<ShadeNodeSnapshot>(INITIAL_CAPACITY)
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)

        while (queue.isNotEmpty() && snapshots.size < MAX_NODES) {
            val node = queue.removeFirst()
            val rect = Rect()
            node.getBoundsInScreen(rect)
            snapshots.add(toSnapshot(node, rect))
            enqueueChildren(node, queue, snapshots.size)
            recycleIfNeeded(node)
        }
        while (queue.isNotEmpty()) {
            recycleIfNeeded(queue.removeFirst())
        }
        return snapshots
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

    private fun findSystemUiRoot(service: AccessibilityService): AccessibilityNodeInfo? =
        findSystemUiFromWindows(service) ?: findSystemUiFromActiveWindow(service)

    private fun findSystemUiFromWindows(service: AccessibilityService): AccessibilityNodeInfo? {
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
        return bestRoot
    }

    private fun findSystemUiFromActiveWindow(service: AccessibilityService): AccessibilityNodeInfo? {
        val activeRoot = service.rootInActiveWindow
        val matches = activeRoot != null && isSystemUiPackage(activeRoot.packageName?.toString())
        if (activeRoot != null && !matches) {
            recycleIfNeeded(activeRoot)
        }
        return if (matches) activeRoot else null
    }

    private fun enqueueChildren(
        node: AccessibilityNodeInfo,
        queue: ArrayDeque<AccessibilityNodeInfo>,
        capturedCount: Int,
    ) {
        val remaining = MAX_NODES - capturedCount - queue.size
        if (remaining <= 0) return
        val count = minOf(node.childCount, remaining)
        for (index in 0 until count) {
            node.getChild(index)?.let { queue.addLast(it) }
        }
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

    /** Returns true when [packageName] belongs to Android or OEM SystemUI. */
    fun isSystemUiPackage(packageName: String?): Boolean =
        packageName != null &&
            (packageName == SYSTEM_UI_PACKAGE || packageName.endsWith(SYSTEM_UI_SUFFIX))

    private fun recycleIfNeeded(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            @Suppress("DEPRECATION")
            node.recycle()
        }
    }

    private companion object {
        const val MAX_NODES = 250
        const val INITIAL_CAPACITY = 64
        const val DEFAULT_STATUS_BAR_DP = 24f
        const val SYSTEM_UI_PACKAGE = "com.android.systemui"
        const val SYSTEM_UI_SUFFIX = ".systemui"
    }
}
