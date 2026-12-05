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
)

/**
 * Result of computing where the Quick-Toggle Shield overlay should be placed on screen.
 */
sealed class ShieldLayoutResult {
    /** No Quick Settings toggles are exposed (or unlock/call UI is active); hide the shield. */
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
        val blockedByPrecondition =
            screenWidth <= 0 ||
                screenHeight <= 0 ||
                nodes.isEmpty() ||
                nodes.any { isVisibleUnlockOrCallNode(it, screenHeight) }
        val qsBounds =
            if (blockedByPrecondition) {
                emptyList()
            } else {
                collectQuickSettingsBounds(nodes, screenHeight, statusBarHeight)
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
        val minRequiredBottom = statusBarHeight + (screenHeight * MIN_SHADE_HEIGHT_RATIO).toInt()
        val top = (minTop - TOP_CUSHION_PX).coerceAtLeast(statusBarHeight)
        val maxAllowedBottom = (screenHeight * MAX_SHIELD_BOTTOM_RATIO).toInt()
        val bottom = (maxBottom + BOTTOM_CUSHION_PX).coerceAtMost(maxAllowedBottom)
        return if (maxBottom <= minRequiredBottom || bottom <= top) {
            ShieldLayoutResult.Hide
        } else {
            ShieldLayoutResult.Show(ScreenRect(0, top, screenWidth, bottom))
        }
    }

    private fun collectQuickSettingsBounds(
        nodes: List<ShadeNodeSnapshot>,
        screenHeight: Int,
        statusBarHeight: Int,
    ): List<ScreenRect> {
        val fullScreenThreshold = (screenHeight * FULL_WRAPPER_RATIO).toInt()
        return nodes.mapNotNull { node ->
            val bounds = node.bounds
            val onScreen =
                node.isVisibleToUser &&
                    bounds.isNonEmpty &&
                    bounds.bottom > maxOf(statusBarHeight, 1) &&
                    bounds.top < screenHeight
            if (!onScreen || isExcludedNode(node)) return@mapNotNull null

            val isQs = isQuickSettingsNode(node, screenHeight)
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
        return visibleOnScreen && UNLOCK_OR_CALL_TOKENS.any { token -> id.contains(token) || cls.contains(token) }
    }

    private fun isExcludedNode(node: ShadeNodeSnapshot): Boolean {
        val id = localViewId(node.viewId)
        return EXCLUDED_ID_TOKENS.any { token -> id.contains(token) }
    }

    private fun isControlCenterNode(node: ShadeNodeSnapshot): Boolean {
        val id = localViewId(node.viewId)
        val cls = node.className.orEmpty().lowercase()
        return id.contains("control_center") || cls.contains("controlcenter") || id.contains("qs_detail")
    }

    private fun isQuickSettingsNode(
        node: ShadeNodeSnapshot,
        screenHeight: Int,
    ): Boolean {
        val id = localViewId(node.viewId)
        val cls = node.className.orEmpty().lowercase()
        val matchesIdOrClass =
            QS_ID_TOKENS.any { token -> id.contains(token) } ||
                QS_CLASS_TOKENS.any { token -> cls.contains(token) }
        val compactTile = node.bounds.height <= screenHeight / TILE_MAX_DIVISOR
        val label = "${node.contentDescription.orEmpty()} ${node.text.orEmpty()}".lowercase()
        return matchesIdOrClass || (compactTile && SENSITIVE_TILE_LABELS.any { token -> label.contains(token) })
    }

    private fun localViewId(viewId: String?): String {
        val raw = viewId.orEmpty()
        return raw.substringAfter(":id/", raw).lowercase()
    }

    private companion object {
        const val MIN_SHADE_HEIGHT_RATIO = 0.06f
        const val MAX_SHIELD_BOTTOM_RATIO = 0.92f
        const val FULL_WRAPPER_RATIO = 0.90f
        const val TOP_CUSHION_PX = 8
        const val BOTTOM_CUSHION_PX = 12
        const val TILE_MAX_DIVISOR = 3

        val UNLOCK_OR_CALL_TOKENS =
            listOf(
                "keyguard_bouncer",
                "bouncer",
                "pinentry",
                "passwordentry",
                "lockpatternview",
                "keyguard_pin",
                "keyguard_password",
                "keyguard_pattern",
                "simpin",
                "biometric",
                "emergency_call",
                "incall",
            )

        val EXCLUDED_ID_TOKENS =
            listOf(
                "qs_frame",
                "quick_settings_container",
                "expanded_qs_scroll_view",
                "qs_expand",
                "qs_signal_cluster",
                "wifi_combo",
                "mobile_combo",
                "status_icons",
                "notification_stack_scroller",
                "notification_panel",
                "notification_shade",
                "keyguard_bottom_area",
                "keyguard_indication",
                "keyguard_clock",
                "scrim",
                "backdrop",
            )

        val QS_ID_TOKENS =
            listOf(
                "quick_qs_panel",
                "quick_settings_panel",
                "quick_settings_background",
                "qs_container",
                "qs_panel",
                "qs_pager",
                "tile_page",
                "qs_footer",
                "qs_bottom",
                "qs_detail",
                "qs_brightness",
                "brightness_slider",
                "toggle_slider",
                "qs_tile",
                "tile_view",
                "tile_label",
                "control_center",
                "miui_qs",
                "oplus_qs",
                "color_qs",
                "xos_qs",
                "quick_tile",
            )

        val QS_CLASS_TOKENS =
            listOf(
                "qstile",
                "qspanel",
                "quickqspanel",
                "controlcenter",
            )

        val SENSITIVE_TILE_LABELS =
            listOf(
                "wi-fi",
                "wifi",
                "mobile data",
                "airplane",
                "aeroplane",
                "bluetooth",
                "location",
                "sound",
                "vibrate",
                "silent",
                "mute",
                "ring",
                "hotspot",
                "do not disturb",
            )
    }
}
