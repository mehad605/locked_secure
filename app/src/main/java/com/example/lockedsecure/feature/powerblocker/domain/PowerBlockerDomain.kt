package com.example.lockedsecure.feature.powerblocker.domain

data class PowerMenuEvent(
    val isWindowStateChanged: Boolean,
    val packageName: String?,
    val className: String?,
    val eventText: String? = null,
)

enum class PowerMenuDecision { BLOCK_AND_DISMISS, DISMISS_QUICK_SETTINGS, SHIELD_QUICK_SETTINGS, ALLOW }

enum class LockScreenShadeMode(val storageKey: String) {
    ALLOW_SHADE("allow_shade"),
    SHIELD_TOGGLES("shield_toggles"),
    BLOCK_SHADE("block_shade"),
    ;

    companion object {
        fun fromStorageKey(key: String?): LockScreenShadeMode = entries.firstOrNull { it.storageKey == key } ?: ALLOW_SHADE
    }
}

fun interface LockStateProvider {
    fun isDeviceLocked(): Boolean
}
fun interface PowerMenuDetector {
    fun isPowerMenu(event: PowerMenuEvent): Boolean
}
fun interface QuickSettingsDetector {
    fun isQuickSettings(event: PowerMenuEvent): Boolean
}
interface PowerMenuActionPolicy {
    fun evaluate(event: PowerMenuEvent): PowerMenuDecision
}

interface LockScreenShadeModeStore {
    fun readMode(): LockScreenShadeMode
    fun writeMode(mode: LockScreenShadeMode)
    fun readCachedShieldRect(displayKey: String): ScreenRect? = null
    fun writeCachedShieldRect(displayKey: String, rect: ScreenRect) = Unit
}

object BootStartupPolicy {
    fun isActiveForBoot(startOnBootEnabled: Boolean, currentBootCount: Int, authorizedBootCount: Int): Boolean = startOnBootEnabled || authorizedBootCount == currentBootCount
}

interface BootStartupStore {
    fun isStartOnBootEnabled(): Boolean
    fun setStartOnBootEnabled(enabled: Boolean)
    fun authorizeCurrentBoot() = Unit
    fun isActiveForCurrentBoot(): Boolean = isStartOnBootEnabled()
}

data class ScreenRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val isNonEmpty: Boolean get() = width > 0 && height > 0
}

data class ShadeNodeSnapshot(
    val viewId: String?,
    val className: String?,
    val contentDescription: String?,
    val text: String?,
    val bounds: ScreenRect,
    val isVisibleToUser: Boolean,
    val isClickable: Boolean = false,
)

sealed class ShieldLayoutResult {
    data object ForceDetach : ShieldLayoutResult()
    data object Hide : ShieldLayoutResult()
    data class Show(val rect: ScreenRect) : ShieldLayoutResult()
}

fun interface QuickSettingsShieldCalculator {
    fun calculate(screenWidth: Int, screenHeight: Int, statusBarHeight: Int, nodes: List<ShadeNodeSnapshot>): ShieldLayoutResult
}

internal class DefaultPowerMenuDetector : PowerMenuDetector {
    override fun isPowerMenu(event: PowerMenuEvent): Boolean {
        val cls = event.className?.takeIf { event.isWindowStateChanged } ?: return false
        return cls.contains("GlobalActions", true) ||
            (event.packageName == "com.android.systemui" && cls.contains("dialog", true) && cls.contains("global", true))
    }
}

internal class DefaultQuickSettingsDetector : QuickSettingsDetector {
    override fun isQuickSettings(event: PowerMenuEvent): Boolean {
        val cls = event.className.orEmpty()
        if (!event.isWindowStateChanged || UNLOCK.any { cls.contains(it, true) }) return false
        val pkg = event.packageName
        val isSysUi = pkg != null && (pkg == "com.android.systemui" || pkg.endsWith(".systemui"))
        return QS_CLS.any { cls.contains(it, true) } ||
            (isSysUi && event.eventText != null && QS_TXT.any { event.eventText.contains(it, true) })
    }
    private companion object {
        val UNLOCK = listOf("keyguard", "bouncer", "biometric", "incall")
        val QS_CLS = listOf("QuickSettings", "QSPanel", "QSDetail", "ControlCenter")
        val QS_TXT = listOf("quick settings", "control center")
    }
}

internal class DefaultPowerMenuActionPolicy(
    private val detector: PowerMenuDetector,
    private val lockStateProvider: LockStateProvider,
    private val quickSettingsDetector: QuickSettingsDetector = DefaultQuickSettingsDetector(),
    private val shadeModeProvider: () -> LockScreenShadeMode = { LockScreenShadeMode.ALLOW_SHADE },
) : PowerMenuActionPolicy {
    override fun evaluate(event: PowerMenuEvent): PowerMenuDecision {
        val candidate = when {
            detector.isPowerMenu(event) -> PowerMenuDecision.BLOCK_AND_DISMISS
            quickSettingsDetector.isQuickSettings(event) -> when (shadeModeProvider()) {
                LockScreenShadeMode.SHIELD_TOGGLES -> PowerMenuDecision.SHIELD_QUICK_SETTINGS
                LockScreenShadeMode.BLOCK_SHADE -> PowerMenuDecision.DISMISS_QUICK_SETTINGS
                LockScreenShadeMode.ALLOW_SHADE -> PowerMenuDecision.ALLOW
            }
            else -> PowerMenuDecision.ALLOW
        }
        return if (candidate != PowerMenuDecision.ALLOW && lockStateProvider.isDeviceLocked()) candidate else PowerMenuDecision.ALLOW
    }
}

internal class DefaultQuickSettingsShieldCalculator : QuickSettingsShieldCalculator {
    override fun calculate(screenWidth: Int, screenHeight: Int, statusBarHeight: Int, nodes: List<ShadeNodeSnapshot>): ShieldLayoutResult {
        if (nodes.any { n ->
                n.isVisibleToUser &&
                    n.bounds.isNonEmpty &&
                    n.bounds.bottom > 0 &&
                    n.bounds.top < screenHeight &&
                    (
                        localId(n.viewId).let { id -> UNLOCK_OR_CALL.any { id.contains(it) } } ||
                            n.className.orEmpty().lowercase().let { c -> UNLOCK_OR_CALL.any { c.contains(it) } }
                        )
            }
        ) {
            return ShieldLayoutResult.ForceDetach
        }

        val fullThreshold = (screenHeight * 0.90f).toInt()
        val minTileBottom = maxOf(statusBarHeight + 12, 1)
        val qsBounds = if (screenWidth <= 0 || screenHeight <= 0 || nodes.isEmpty()) {
            emptyList()
        } else {
            nodes.mapNotNull { n ->
                val b = n.bounds
                if (!n.isVisibleToUser || !b.isNonEmpty || b.bottom <= minTileBottom || b.top >= screenHeight) return@mapNotNull null
                val id = localId(n.viewId)
                if (EXCLUDED_IDS.any { if (it.length <= 5) id == it else id.contains(it) }) return@mapNotNull null
                val cls = n.className.orEmpty().lowercase()
                val isQs = QS_IDS.any { id.contains(it) } ||
                    QS_CLASSES.any { cls.contains(it) } ||
                    isSensitiveTile(n, cls, screenWidth, screenHeight, statusBarHeight)
                val isCc = id.contains("control_center") || cls.contains("controlcenter") || id.contains("qs_detail")
                if (isQs && (b.height < fullThreshold || isCc)) b else null
            }
        }
        val minTop = qsBounds.minOfOrNull { it.top } ?: 0
        val maxBottom = qsBounds.maxOfOrNull { it.bottom } ?: 0
        val top = (minTop - 8).coerceAtLeast(statusBarHeight)
        val bottom = (maxBottom + 12).coerceAtMost((screenHeight * 0.92f).toInt())
        return if (maxBottom <= statusBarHeight + 12 || bottom <= top) {
            ShieldLayoutResult.Hide
        } else {
            ShieldLayoutResult.Show(ScreenRect(0, top, screenWidth, bottom))
        }
    }

    private fun isSensitiveTile(n: ShadeNodeSnapshot, cls: String, sw: Int, sh: Int, sbh: Int): Boolean {
        val interactive = n.isClickable || TILE_CTRL.any { cls.contains(it) }
        if (!interactive || n.bounds.top < sbh || n.bounds.height > sh / 4 || n.bounds.width > sw / 2) return false
        val label = "${n.contentDescription.orEmpty()} ${n.text.orEmpty()}".trim().lowercase()
        return label.length in 1..40 && TILE_LABELS.any { label.contains(it) }
    }

    private fun localId(viewId: String?): String = viewId.orEmpty().let { it.substringAfter(":id/", it).lowercase() }

    private companion object {
        val UNLOCK_OR_CALL = listOf("keyguard_bouncer", "bouncer", "pinentry", "passwordentry", "lockpatternview", "keyguard_pin", "keyguard_password", "keyguard_pattern", "simpin", "biometric", "incall")
        val EXCLUDED_IDS = listOf("qs_frame", "quick_settings_container", "expanded_qs_scroll_view", "qs_expand", "qs_signal_cluster", "wifi_combo", "mobile_combo", "status_icons", "notification_stack_scroller", "notification_panel", "notification_shade", "notification_main_column", "notification_content", "notification_header", "expandable_notification_row", "status_bar_latest_event_content", "app_name_text", "header_text", "big_text", "inbox_text", "title", "text", "keyguard_bottom_area", "keyguard_indication", "keyguard_clock", "keyguard_status_view", "clock_view", "date_view", "owner_info", "carrier_text", "lock_icon", "scrim", "backdrop")
        val QS_IDS = listOf("quick_qs_panel", "quick_settings_panel", "quick_settings_background", "qs_container", "qs_panel", "qs_pager", "tile_page", "qs_footer", "qs_bottom", "qs_detail", "qs_brightness", "brightness_slider", "toggle_slider", "qs_tile", "tile_view", "tile_label", "control_center", "miui_qs", "oplus_qs", "color_qs", "xos_qs", "quick_tile")
        val QS_CLASSES = listOf("qstile", "qspanel", "quickqspanel", "controlcenter")
        val TILE_CTRL = listOf("switch", "button", "toggle")
        val TILE_LABELS = listOf("wi-fi", "wifi", "mobile data", "airplane", "aeroplane", "bluetooth", "location", "gps", "sound", "vibrate", "silent", "mute", "ring", "ringer", "hotspot", "do not disturb", "flashlight", "torch", "auto-rotate", "rotate", "power saving", "battery saver", "dark mode")
    }
}

object PowerBlockerFactory {
    fun createPolicy(
        lockStateProvider: LockStateProvider,
        detector: PowerMenuDetector = DefaultPowerMenuDetector(),
        quickSettingsDetector: QuickSettingsDetector = DefaultQuickSettingsDetector(),
        shadeModeProvider: () -> LockScreenShadeMode = { LockScreenShadeMode.ALLOW_SHADE },
    ): PowerMenuActionPolicy = DefaultPowerMenuActionPolicy(detector, lockStateProvider, quickSettingsDetector, shadeModeProvider)

    fun createShieldCalculator(): QuickSettingsShieldCalculator = DefaultQuickSettingsShieldCalculator()
}
