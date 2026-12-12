package com.example.lockedsecure.feature.dashboard.ui

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import com.example.lockedsecure.R

/**
 * Dedicated `STARTUP` card giving users explicit control over whether LockedSecure activates
 * automatically after a reboot (Direct Boot) or stays paused until the app is opened.
 */
internal class StartupCard(
    private val context: Context,
    private val onToggleStartOnBoot: (Boolean) -> Unit,
) {
    private val bootPill = GuardCardComponents.buildTogglePill(context) { onToggleStartOnBoot(!startOnBootEnabled) }
    private val descriptionView = GuardCardComponents.buildCaptionText(context)

    private var startOnBootEnabled: Boolean = true

    val rootView: LinearLayout = buildCardContainer()

    fun render(enabled: Boolean) {
        startOnBootEnabled = enabled
        bootPill.setText(if (enabled) R.string.state_on else R.string.state_off)
        GuardCardComponents.bindPillStyle(context, bootPill, enabled)
        descriptionView.setText(
            if (enabled) R.string.start_on_boot_desc_on else R.string.start_on_boot_desc_off,
        )
    }

    private fun buildCardContainer(): LinearLayout {
        val pad = DashboardTheme.dp(context, 18f)
        val headerRow =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = DashboardComponents.matchWidthParams()
                addView(
                    TextView(context).apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        setText(R.string.start_on_boot_title)
                        setTextColor(DashboardTheme.TEXT_PRIMARY)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    },
                )
                addView(
                    Space(context).apply {
                        layoutParams =
                            LinearLayout.LayoutParams(DashboardTheme.dp(context, 10f), 1)
                    },
                )
                addView(bootPill)
            }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = DashboardComponents.matchWidthParams()
            background =
                DashboardTheme.roundedRect(context, DashboardTheme.CARD_BACKGROUND, 22f, 1f, DashboardTheme.CARD_BORDER)
            setPadding(pad, pad, pad, pad)
            addView(GuardCardComponents.buildSectionTitle(context, R.string.startup_section_title))
            addView(DashboardComponents.fixedSpacer(context, 12f))
            addView(headerRow)
            addView(DashboardComponents.fixedSpacer(context, 6f))
            addView(descriptionView)
        }
    }
}
