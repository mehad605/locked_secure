package com.example.lockedsecure.feature.powerblocker.domain

/**
 * Immutable screen-space rectangle in pixels (pure Kotlin, decoupled from `android.graphics.Rect`).
 */
data class ScreenRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val isNonEmpty: Boolean get() = width > 0 && height > 0
}

/**
 * Lightweight, platform-agnostic snapshot of a single SystemUI accessibility node.
 */
data class ShadeNodeSnapshot(
    val viewId: String?,
    val className: String?,
    val contentDescription: String?,
    val text: String?,
    val bounds: ScreenRect,
    val isVisibleToUser: Boolean,
    val isClickable: Boolean = false,
)

/**
 * Result of computing where the Quick-Toggle Shield overlay should be placed on screen.
 */
sealed class ShieldLayoutResult {
    /** Unlock bouncer, biometric prompt, or emergency/in-call UI is active; detach all overlays. */
    data object ForceDetach : ShieldLayoutResult()

    /** Shade is closed on the bare lock screen; keep the shield hidden. */
    data object Hide : ShieldLayoutResult()

    /** Display or update the translucent touch-blocking shield strictly over [rect]. */
    data class Show(
        val rect: ScreenRect,
    ) : ShieldLayoutResult()
}

/**
 * Computes the auto-fit [ShieldLayoutResult] for a SystemUI shade hierarchy snapshot.
 */
fun interface QuickSettingsShieldCalculator {
    /** Evaluates [nodes] within the screen dimensions and returns the required shield layout. */
    fun calculate(
        screenWidth: Int,
        screenHeight: Int,
        statusBarHeight: Int,
        nodes: List<ShadeNodeSnapshot>,
    ): ShieldLayoutResult
}

/**
 * Cross-OEM Quick Settings region calculator supporting AOSP, Realme UI / ColorOS, MIUI,
 * Infinix XOS, and Samsung One UI.
 *
 * Keeps the notification tray open and hugs only the interactive Quick Settings toggle region
 * so notifications and clock headers stay visible while taps on toggles are blocked until unlocked.
 */
internal class DefaultQuickSettingsShieldCalculator : QuickSettingsShieldCalculator {
    override fun calculate(
        screenWidth: Int,
        screenHeight: Int,
        statusBarHeight: Int,
        nodes: List<ShadeNodeSnapshot>,
    ): ShieldLayoutResult {
        if (nodes.any { isVisibleUnlockOrCallNode(it, screenHeight) }) {
            return ShieldLayoutResult.ForceDetach
        }
        val qsBounds =
            if (screenWidth <= 0 || screenHeight <= 0 || nodes.isEmpty()) {
                emptyList()
            } else {
                collectQuickSettingsBounds(nodes, screenWidth, screenHeight, statusBarHeight)
            }
        return resolveLayout(screenWidth, screenHeight, statusBarHeight, qsBounds)
    }

    private fun resolveLayout(
        screenWidth: Int,
        screenHeight: Int,
        statusBarHeight: Int,
        qsBounds: List<ScreenRect>,
    ): ShieldLayoutResult {
        val minTop = qsBounds.minOfOrNull { it.top } ?: 0
        val maxBottom = qsBounds.maxOfOrNull { it.bottom } ?: 0
        val top = (minTop - TOP_CUSHION_PX).coerceAtLeast(statusBarHeight)
        val maxAllowedBottom = (screenHeight * MAX_SHIELD_BOTTOM_RATIO).toInt()
        val bottom = (maxBottom + BOTTOM_CUSHION_PX).coerceAtMost(maxAllowedBottom)
        return if (maxBottom <= statusBarHeight + STATUS_BAR_MARGIN_PX || bottom <= top) {
            ShieldLayoutResult.Hide
        } else {
            ShieldLayoutResult.Show(ScreenRect(0, top, screenWidth, bottom))
        }
    }

    private fun collectQuickSettingsBounds(
        nodes: List<ShadeNodeSnapshot>,
        screenWidth: Int,
        screenHeight: Int,
        statusBarHeight: Int,
    ): List<ScreenRect> {
        val fullScreenThreshold = (screenHeight * FULL_WRAPPER_RATIO).toInt()
        val minTileBottom = maxOf(statusBarHeight + STATUS_BAR_MARGIN_PX, 1)
        return nodes.mapNotNull { node ->
            val bounds = node.bounds
            val onScreen =
                node.isVisibleToUser &&
                    bounds.isNonEmpty &&
                    bounds.bottom > minTileBottom &&
                    bounds.top < screenHeight
            if (!onScreen || isExcludedNode(node)) return@mapNotNull null

            val isQs = isQuickSettingsNode(node, screenWidth, screenHeight, statusBarHeight)
            val isFullScreenNonControlCenter =
                bounds.height >= fullScreenThreshold && !isControlCenterNode(node)
            if (isQs && !isFullScreenNonControlCenter) bounds else null
        }
    }

    private fun isVisibleUnlockOrCallNode(
        node: ShadeNodeSnapshot,
        screenHeight: Int,
    ): Boolean {
        val visibleOnScreen =
            node.isVisibleToUser &&
                node.bounds.isNonEmpty &&
                node.bounds.bottom > 0 &&
                node.bounds.top < screenHeight
        val id = localViewId(node.viewId)
        val cls = node.className.orEmpty().lowercase()
        return visibleOnScreen &&
            ShieldNodeTokens.UNLOCK_OR_CALL.any { token -> id.contains(token) || cls.contains(token) }
    }

    private fun isExcludedNode(node: ShadeNodeSnapshot): Boolean {
        val id = localViewId(node.viewId)
        return ShieldNodeTokens.EXCLUDED_IDS.any { token ->
            if (token.length <= SHORT_EXACT_ID_MAX) id == token else id.contains(token)
        }
    }

    private fun isControlCenterNode(node: ShadeNodeSnapshot): Boolean {
        val id = localViewId(node.viewId)
        val cls = node.className.orEmpty().lowercase()
        return id.contains("control_center") || cls.contains("controlcenter") || id.contains("qs_detail")
    }

    private fun isQuickSettingsNode(
        node: ShadeNodeSnapshot,
        screenWidth: Int,
        screenHeight: Int,
        statusBarHeight: Int,
    ): Boolean {
        val id = localViewId(node.viewId)
        val cls = node.className.orEmpty().lowercase()
        val matchesIdOrClass =
            ShieldNodeTokens.QS_IDS.any { token -> id.contains(token) } ||
                ShieldNodeTokens.QS_CLASSES.any { token -> cls.contains(token) }
        return matchesIdOrClass || isSensitiveTileControl(node, cls, screenWidth, screenHeight, statusBarHeight)
    }

    private fun isSensitiveTileControl(
        node: ShadeNodeSnapshot,
        lowerClass: String,
        screenWidth: Int,
        screenHeight: Int,
        statusBarHeight: Int,
    ): Boolean {
        val interactive =
            node.isClickable ||
                ShieldNodeTokens.TILE_CONTROL_CLASSES.any { token -> lowerClass.contains(token) }
        val compact =
            node.bounds.top >= statusBarHeight &&
                node.bounds.height <= screenHeight / TILE_MAX_HEIGHT_DIVISOR &&
                node.bounds.width <= screenWidth / TILE_MAX_WIDTH_DIVISOR
        if (!interactive || !compact) return false
        val label = "${node.contentDescription.orEmpty()} ${node.text.orEmpty()}".trim().lowercase()
        return label.length in 1..MAX_TILE_LABEL_LENGTH &&
            ShieldNodeTokens.SENSITIVE_TILE_LABELS.any { token -> label.contains(token) }
    }

    private fun localViewId(viewId: String?): String {
        val raw = viewId.orEmpty()
        return raw.substringAfter(":id/", raw).lowercase()
    }

    private companion object {
        const val MAX_SHIELD_BOTTOM_RATIO = 0.92f
        const val FULL_WRAPPER_RATIO = 0.90f
        const val STATUS_BAR_MARGIN_PX = 12
        const val TOP_CUSHION_PX = 8
        const val BOTTOM_CUSHION_PX = 12
        const val TILE_MAX_HEIGHT_DIVISOR = 4
        const val TILE_MAX_WIDTH_DIVISOR = 2
        const val MAX_TILE_LABEL_LENGTH = 40
        const val SHORT_EXACT_ID_MAX = 5
    }
}
