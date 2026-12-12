package com.example.lockedsecure.feature.powerblocker.data

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeModeStore
import com.example.lockedsecure.feature.powerblocker.domain.QuickSettingsShieldCalculator
import com.example.lockedsecure.feature.powerblocker.domain.ScreenRect
import com.example.lockedsecure.feature.powerblocker.domain.ShadeNodeSnapshot
import com.example.lockedsecure.feature.powerblocker.domain.ShieldLayoutResult
import kotlin.math.roundToInt

class AccessibilityShadeInspector {
    private val learnedQsIds = LinkedHashSet<String>()

    fun captureSystemUiNodes(service: AccessibilityService, allowDeepFallback: Boolean = true): List<ShadeNodeSnapshot> {
        val roots = findSystemUiRoots(service)
        if (roots.isEmpty()) return emptyList()
        val safetyNodes = ArrayList<ShadeNodeSnapshot>(4)
        val qsNodes = ArrayList<ShadeNodeSnapshot>(16)
        for (root in roots) {
            val pkg = root.packageName?.toString() ?: "com.android.systemui"
            safetyNodes.addAll(queryIds(root, pkg, SAFETY_IDS))
            qsNodes.addAll(queryIds(root, pkg, if (learnedQsIds.isEmpty()) QS_IDS else QS_IDS + learnedQsIds))
        }
        val minTileBottom = (24f * service.resources.displayMetrics.density).toInt()
        val bfsNodes = if (qsNodes.none { it.bounds.bottom > minTileBottom } && safetyNodes.isEmpty() && allowDeepFallback) {
            val snaps = ArrayList<ShadeNodeSnapshot>(64)
            for (root in roots) snaps.addAll(walkBoundedBfs(root))
            learnDiscoveredIds(snaps)
            snaps
        } else {
            roots.forEach(::recycleNode)
            emptyList()
        }
        return safetyNodes + qsNodes + bfsNodes
    }

    fun measureDisplay(service: AccessibilityService): Triple<Int, Int, Int> {
        val dm = service.resources.displayMetrics
        val minSb = (24f * dm.density).toInt().coerceAtLeast(1)
        val maxSb = (64f * dm.density).toInt()
        val bounds = Rect()
        var sysBar = 0
        for (w in runCatching { service.windows }.getOrNull().orEmpty()) {
            if (w.type == AccessibilityWindowInfo.TYPE_SYSTEM) {
                w.getBoundsInScreen(bounds)
                if (bounds.top == 0 && bounds.height() in minSb..maxSb) sysBar = maxOf(sysBar, bounds.height())
            }
        }
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            val b = wm.maximumWindowMetrics.bounds
            val insetTop = wm.currentWindowMetrics.windowInsets.getInsets(WindowInsets.Type.statusBars()).top
            Triple(b.width(), b.height(), maxOf(insetTop, sysBar, minSb))
        } else {
            val rm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm?.defaultDisplay?.getRealMetrics(rm)
            Triple(if (rm.widthPixels > 0) rm.widthPixels else dm.widthPixels, if (rm.heightPixels > 0) rm.heightPixels else dm.heightPixels, maxOf(sysBar, minSb))
        }
    }

    fun isSystemUiPackage(pkg: String?): Boolean = pkg != null && (pkg == "com.android.systemui" || pkg.endsWith(".systemui"))

    private fun queryIds(root: AccessibilityNodeInfo, pkg: String, ids: List<String>): List<ShadeNodeSnapshot> {
        val snaps = ArrayList<ShadeNodeSnapshot>(16)
        val rect = Rect()
        for (id in ids) {
            val fullId = if (id.contains(":id/")) id else "$pkg:id/$id"
            for (n in runCatching { root.findAccessibilityNodeInfosByViewId(fullId) }.getOrNull().orEmpty()) {
                n.getBoundsInScreen(rect)
                if (n.isVisibleToUser && rect.width() > 0 && rect.height() > 0) snaps.add(toSnap(n, rect, n.isClickable))
                recycleNode(n)
            }
        }
        return snaps
    }

    private fun walkBoundedBfs(root: AccessibilityNodeInfo): List<ShadeNodeSnapshot> {
        val snaps = ArrayList<ShadeNodeSnapshot>(64)
        val q = ArrayDeque<Pair<AccessibilityNodeInfo, Boolean>>()
        val rect = Rect()
        var budget = 360
        q.add(root to false)
        while (q.isNotEmpty() && budget > 0) {
            val (n, parentClick) = q.removeFirst()
            budget--
            n.getBoundsInScreen(rect)
            val click = n.isClickable || parentClick
            snaps.add(toSnap(n, rect, click))
            val local = n.viewIdResourceName.orEmpty().substringAfter(":id/", "").lowercase()
            if (local.isEmpty() || PRUNED_IDS.none { local.contains(it) }) {
                for (i in 0 until minOf(n.childCount, (budget - q.size).coerceAtLeast(0))) {
                    n.getChild(i)?.let { q.addLast(it to click) }
                }
            }
            recycleNode(n)
        }
        while (q.isNotEmpty()) recycleNode(q.removeFirst().first)
        return snaps
    }

    private fun learnDiscoveredIds(snaps: List<ShadeNodeSnapshot>) {
        if (learnedQsIds.size >= 8) return
        for (s in snaps) {
            val full = s.viewId ?: continue
            val local = full.substringAfter(":id/", "").lowercase()
            if (local.isNotEmpty() && !QS_IDS.contains(local) && LEARN_TOKENS.any { local.contains(it) } && learnedQsIds.size < 8) {
                learnedQsIds.add(full)
            }
        }
    }

    private fun findSystemUiRoots(service: AccessibilityService): List<AccessibilityNodeInfo> {
        val scored = ArrayList<Pair<Int, AccessibilityNodeInfo>>(4)
        val bounds = Rect()
        for (w in runCatching { service.windows }.getOrNull().orEmpty()) {
            val root = if (w.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) w.root else null
            if (root != null) {
                if (isSystemUiPackage(root.packageName?.toString())) {
                    w.getBoundsInScreen(bounds)
                    scored.add(bounds.height() to root)
                } else {
                    recycleNode(root)
                }
            }
        }
        if (scored.isEmpty()) {
            service.rootInActiveWindow?.let { r ->
                if (isSystemUiPackage(r.packageName?.toString())) scored.add(1 to r) else recycleNode(r)
            }
        }
        scored.sortByDescending { it.first }
        return scored.map { it.second }
    }

    private fun toSnap(n: AccessibilityNodeInfo, r: Rect, click: Boolean) = ShadeNodeSnapshot(
        n.viewIdResourceName,
        n.className?.toString(),
        n.contentDescription?.toString(),
        n.text?.toString(),
        ScreenRect(r.left, r.top, r.right, r.bottom),
        n.isVisibleToUser,
        click,
    )

    private fun recycleNode(n: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            @Suppress("DEPRECATION")
            n.recycle()
        }
    }

    private companion object {
        val PRUNED_IDS = listOf("notification_stack_scroller", "expandable_notification_row", "keyguard_clock", "keyguard_bottom_area", "keyguard_indication")
        val LEARN_TOKENS = listOf("qs_tile", "quick_qs", "qs_panel", "tile_view", "control_center", "brightness")
        val SAFETY_IDS = listOf("keyguard_bouncer", "keyguard_pin_view", "keyguard_password_view", "keyguard_pattern_view", "pinEntry", "lockPatternView")
        val QS_IDS = listOf("quick_qs_panel", "quick_settings_panel", "tile_page", "qs_panel", "qs_container", "qs_pager", "qs_footer", "qs_bottom", "qs_brightness", "brightness_slider", "toggle_slider", "qs_tile", "tile_view", "quick_tile", "qs_detail", "control_center", "miui_qs", "oplus_qs", "color_qs", "xos_qs")
    }
}

class ShadeGuardConfig(
    val shadeModeStore: LockScreenShadeModeStore,
    val shieldCalculator: QuickSettingsShieldCalculator,
    val shadeInspector: AccessibilityShadeInspector,
    val isLockedAndIdle: () -> Boolean,
)

class LockScreenShadeGuard(
    private val service: AccessibilityService,
    private val config: ShadeGuardConfig,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val confirmHideRunnable = Runnable {
        hideConfirmScheduled = false
        refine(fromHideConfirm = true)
    }
    private val settleRefineRunnable = Runnable { refine(fromSettle = true) }
    private val activeProbeRunnable: Runnable = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            if (!isActive() || now > probeDeadlineMs || now < pullSettleUntilMs) {
                clearTimers(true)
                return
            }
            refine()
            if (probeActive && SystemClock.uptimeMillis() <= probeDeadlineMs) {
                mainHandler.postDelayed(this, 75L)
            } else {
                clearTimers(true)
            }
        }
    }

    private val statusBarGuard = StatusBarGuardOverlay(service, ::handleStatusBarPullDown)
    private val touchWakeOverlay = TouchWakeOverlay(service, ::startActiveGestureProbe)
    private val shieldOverlay = QuickSettingsShieldOverlay(
        service,
        ShieldOverlayCallbacks(::dismissShade, ::handleStatusBarPullDown, ::startActiveGestureProbe),
    )

    private var cachedDisplay: Triple<Int, Int, Int>? = null
    private var preferQsAction = false
    private var canFallbackToQs = false
    private var pullSettleUntilMs = 0L
    private var lastMutationInspectMs = -65L
    private var lastDismissMs = -300L
    private var hideConfirmScheduled = false
    private var probeDeadlineMs = 0L
    private var probeActive = false

    private fun isActive(mode: LockScreenShadeMode = config.shadeModeStore.readMode()) = mode != LockScreenShadeMode.ALLOW_SHADE && config.isLockedAndIdle()

    private fun display() = cachedDisplay ?: config.shadeInspector.measureDisplay(service).also { cachedDisplay = it }

    private fun armedBandRect(d: Triple<Int, Int, Int>): ScreenRect {
        val band = (160f * service.resources.displayMetrics.density).roundToInt()
        return ScreenRect(0, d.third, d.first, (d.third + band).coerceAtMost((d.second * 0.24f).toInt()))
    }

    fun syncArmedState() {
        val mode = config.shadeModeStore.readMode()
        if (!isActive(mode)) {
            detachAll()
            return
        }
        val d = display()
        statusBarGuard.attach(d.first, d.third)
        touchWakeOverlay.attach()
        if (mode == LockScreenShadeMode.BLOCK_SHADE || !shieldOverlay.isShowing) {
            shieldOverlay.arm(armedBandRect(d))
            clearTimers(false)
        }
    }

    fun startActiveGestureProbe() {
        if (!isActive()) {
            detachAll()
            return
        }
        val now = SystemClock.uptimeMillis()
        if (now < pullSettleUntilMs || shieldOverlay.isShowing) return
        probeDeadlineMs = now + 950L
        if (!probeActive) {
            probeActive = true
            mainHandler.removeCallbacks(activeProbeRunnable)
            mainHandler.post(activeProbeRunnable)
        }
    }

    fun onShadeMutationEvent(type: Int, packageName: String?) {
        if (!isActive()) {
            detachAll()
            return
        }
        val now = SystemClock.uptimeMillis()
        val isSysUi = packageName == null || config.shadeInspector.isSystemUiPackage(packageName)
        val isContentOrScroll = type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED || type == AccessibilityEvent.TYPE_VIEW_SCROLLED
        val skip = now < pullSettleUntilMs ||
            when {
                type == AccessibilityEvent.TYPE_WINDOWS_CHANGED -> now - shieldOverlay.lastMutationUptimeMs < 100L
                isContentOrScroll -> !isSysUi || now - lastMutationInspectMs < 65L
                else -> false
            }
        if (skip) return
        if (isContentOrScroll) {
            lastMutationInspectMs = now
            if (!shieldOverlay.isShowing) probeDeadlineMs = now + 950L
        }
        refine()
    }

    fun refine(fromHideConfirm: Boolean = false, fromSettle: Boolean = false) {
        val mode = config.shadeModeStore.readMode()
        if (!isActive(mode)) {
            detachAll()
            return
        }
        val d = display()
        val nodes = config.shadeInspector.captureSystemUiNodes(service, allowDeepFallback = true)
        when (val res = config.shieldCalculator.calculate(d.first, d.second, d.third, nodes)) {
            is ShieldLayoutResult.Show -> {
                clearTimers(true)
                canFallbackToQs = false
                pullSettleUntilMs = 0L
                if (mode != LockScreenShadeMode.BLOCK_SHADE) {
                    config.shadeModeStore.writeCachedShieldRect("${d.first}x${d.second}", res.rect)
                    shieldOverlay.show(res.rect)
                } else if (SystemClock.uptimeMillis() - lastDismissMs >= 300L) {
                    dismissShade()
                }
            }
            ShieldLayoutResult.ForceDetach -> detachAll(keepWakeSensor = true)
            ShieldLayoutResult.Hide -> {
                if (fromSettle && canFallbackToQs && mode == LockScreenShadeMode.SHIELD_TOGGLES) {
                    canFallbackToQs = false
                    preferQsAction = true
                    pullSettleUntilMs = SystemClock.uptimeMillis() + 580L
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
                    mainHandler.removeCallbacks(settleRefineRunnable)
                    mainHandler.postDelayed(settleRefineRunnable, 500L)
                } else if (!shieldOverlay.isShowing || fromHideConfirm || fromSettle) {
                    clearTimers(false)
                    pullSettleUntilMs = 0L
                    shieldOverlay.arm(armedBandRect(d))
                } else if (!hideConfirmScheduled) {
                    hideConfirmScheduled = true
                    mainHandler.postDelayed(confirmHideRunnable, 180L)
                }
            }
        }
    }

    fun dismissShade() {
        clearTimers(true)
        canFallbackToQs = false
        pullSettleUntilMs = 0L
        if (isActive()) shieldOverlay.arm(armedBandRect(display())) else shieldOverlay.detach()
        lastDismissMs = SystemClock.uptimeMillis()
        val ok = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        if (!ok) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
    }

    fun detachAll(keepWakeSensor: Boolean = false) {
        clearTimers(true)
        canFallbackToQs = false
        pullSettleUntilMs = 0L
        shieldOverlay.detach()
        if (!keepWakeSensor) {
            cachedDisplay = null
            touchWakeOverlay.detach()
            statusBarGuard.detach()
        }
    }

    private fun handleStatusBarPullDown() {
        val mode = config.shadeModeStore.readMode()
        if (!isActive(mode)) {
            detachAll()
            return
        }
        if (mode != LockScreenShadeMode.SHIELD_TOGGLES) return
        val d = display()
        val rect = config.shadeModeStore.readCachedShieldRect("${d.first}x${d.second}")
            ?: ScreenRect(0, d.third, d.first, (d.second * 0.42f).toInt())
        clearTimers(true)
        shieldOverlay.show(rect)
        canFallbackToQs = !preferQsAction
        val delay = if (preferQsAction) 500L else 220L
        pullSettleUntilMs = SystemClock.uptimeMillis() + delay + 80L
        service.performGlobalAction(if (preferQsAction) AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS else AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
        mainHandler.postDelayed(settleRefineRunnable, delay)
    }

    private fun clearTimers(stopProbe: Boolean) {
        mainHandler.removeCallbacks(settleRefineRunnable)
        if (hideConfirmScheduled) {
            hideConfirmScheduled = false
            mainHandler.removeCallbacks(confirmHideRunnable)
        }
        if (stopProbe && probeActive) {
            probeActive = false
            mainHandler.removeCallbacks(activeProbeRunnable)
        }
    }
}
