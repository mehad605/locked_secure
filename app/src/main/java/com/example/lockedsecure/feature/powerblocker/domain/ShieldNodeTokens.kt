package com.example.lockedsecure.feature.powerblocker.domain

/**
 * Pure Kotlin SystemUI node-classification token tables shared by [DefaultQuickSettingsShieldCalculator].
 */
internal object ShieldNodeTokens {
    // Deliberately omits `emergency_call` because Realme UI / OEM lock screens keep the Emergency
    // button in the accessibility hierarchy while the shade is pulled down.
    val UNLOCK_OR_CALL =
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
            "incall",
        )

    val EXCLUDED_IDS =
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
            "notification_main_column",
            "notification_content",
            "notification_header",
            "expandable_notification_row",
            "status_bar_latest_event_content",
            "app_name_text",
            "header_text",
            "big_text",
            "inbox_text",
            "title",
            "text",
            "keyguard_bottom_area",
            "keyguard_indication",
            "keyguard_clock",
            "keyguard_status_view",
            "clock_view",
            "date_view",
            "owner_info",
            "carrier_text",
            "lock_icon",
            "scrim",
            "backdrop",
        )

    val QS_IDS =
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

    val QS_CLASSES = listOf("qstile", "qspanel", "quickqspanel", "controlcenter")

    val TILE_CONTROL_CLASSES = listOf("switch", "button", "toggle")

    val SENSITIVE_TILE_LABELS =
        listOf(
            "wi-fi",
            "wifi",
            "mobile data",
            "airplane",
            "aeroplane",
            "bluetooth",
            "location",
            "gps",
            "sound",
            "vibrate",
            "silent",
            "mute",
            "ring",
            "ringer",
            "hotspot",
            "do not disturb",
            "flashlight",
            "torch",
            "auto-rotate",
            "rotate",
            "power saving",
            "battery saver",
            "dark mode",
        )
}
