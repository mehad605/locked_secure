package com.example.lockedsecure.feature.dashboard.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import com.example.lockedsecure.R
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode

/**
 * Self-contained matte-dark lock-screen guards card housing the 3-mode notification tray selector
 * and the optional 70% / pre-lock volume-floor toggle in one compact card.
 */
internal class ShadeModeCard(
    private val context: Context,
    private val onSelectMode: (LockScreenShadeMode) -> Unit,
    private val onToggleVolumeFloor: (Boolean) -> Unit = {},
) {
    private val allowPill = buildSegmentPill(R.string.shade_mode_allow_shade, LockScreenShadeMode.ALLOW_SHADE)
    private val shieldPill = buildSegmentPill(R.string.shade_mode_shield_toggles, LockScreenShadeMode.SHIELD_TOGGLES)
    private val blockPill = buildSegmentPill(R.string.shade_mode_block_shade, LockScreenShadeMode.BLOCK_SHADE)
    private val descriptionView = buildDescriptionText()
    private val volumeFloorPill = buildVolumeTogglePill()
    private var volumeFloorEnabled: Boolean = true

    val rootView: LinearLayout = buildCardContainer()

    fun render(mode: LockScreenShadeMode) {
        bindPill(allowPill, mode == LockScreenShadeMode.ALLOW_SHADE)
        bindPill(shieldPill, mode == LockScreenShadeMode.SHIELD_TOGGLES)
        bindPill(blockPill, mode == LockScreenShadeMode.BLOCK_SHADE)
        val descRes =
            when (mode) {
                LockScreenShadeMode.SHIELD_TOGGLES -> R.string.shade_mode_desc_shield
                LockScreenShadeMode.BLOCK_SHADE -> R.string.shade_mode_desc_block
                LockScreenShadeMode.ALLOW_SHADE -> R.string.shade_mode_desc_allow
            }
        descriptionView.setText(descRes)
    }

    fun renderVolumeFloor(enabled: Boolean) {
        volumeFloorEnabled = enabled
        volumeFloorPill.setText(if (enabled) R.string.state_on else R.string.state_off)
        bindPill(volumeFloorPill, enabled)
    }

    private fun buildCardContainer(): LinearLayout {
        val pad = DashboardTheme.dp(context, 16f)
        val divider =
            View(context).apply {
                layoutParams =
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, DashboardTheme.dp(context, 1f))
                setBackgroundColor(DashboardTheme.CARD_BORDER)
            }
        val title =
            TextView(context).apply {
                setText(R.string.shade_mode_section_title)
                setTextColor(DashboardTheme.TEXT_MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                letterSpacing = 0.16f
            }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = DashboardComponents.matchWidthParams()
            background =
                DashboardTheme.roundedRect(context, DashboardTheme.CARD_BACKGROUND, 22f, 1f, DashboardTheme.CARD_BORDER)
            setPadding(pad, pad, pad, pad)
            addView(title)
            addView(DashboardComponents.fixedSpacer(context, 10f))
            addView(buildSegmentRow())
            addView(DashboardComponents.fixedSpacer(context, 8f))
            addView(descriptionView)
            addView(DashboardComponents.fixedSpacer(context, 12f))
            addView(divider)
            addView(DashboardComponents.fixedSpacer(context, 12f))
            addView(buildVolumeFloorRow())
        }
    }

    private fun buildSegmentRow(): LinearLayout {
        val gap = DashboardTheme.dp(context, 6f)
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = DashboardComponents.matchWidthParams()
            addView(allowPill)
            addView(Space(context).apply { layoutParams = LinearLayout.LayoutParams(gap, 1) })
            addView(shieldPill)
            addView(Space(context).apply { layoutParams = LinearLayout.LayoutParams(gap, 1) })
            addView(blockPill)
        }
    }

    private fun buildVolumeFloorRow(): LinearLayout {
        val labels =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(
                    TextView(context).apply {
                        setText(R.string.volume_floor_title)
                        setTextColor(DashboardTheme.TEXT_PRIMARY)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    },
                )
                addView(
                    TextView(context).apply {
                        setText(R.string.volume_floor_subtitle)
                        setTextColor(DashboardTheme.TEXT_SECONDARY)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                    },
                )
            }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = DashboardComponents.matchWidthParams()
            addView(labels)
            addView(
                Space(context).apply { layoutParams = LinearLayout.LayoutParams(DashboardTheme.dp(context, 10f), 1) },
            )
            addView(volumeFloorPill)
        }
    }

    private fun buildSegmentPill(
        labelRes: Int,
        mode: LockScreenShadeMode,
    ): TextView =
        TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, DashboardTheme.dp(context, 38f), 1f)
            gravity = Gravity.CENTER
            setText(labelRes)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            maxLines = 1
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            isClickable = true
            isFocusable = true
            setOnClickListener { onSelectMode(mode) }
        }

    private fun buildVolumeTogglePill(): TextView =
        TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(DashboardTheme.dp(context, 58f), DashboardTheme.dp(context, 34f))
            gravity = Gravity.CENTER
            setText(R.string.state_on)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            maxLines = 1
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            isClickable = true
            isFocusable = true
            setOnClickListener { onToggleVolumeFloor(!volumeFloorEnabled) }
        }

    private fun buildDescriptionText(): TextView =
        TextView(context).apply {
            layoutParams = DashboardComponents.matchWidthParams()
            setTextColor(DashboardTheme.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }

    private fun bindPill(
        pill: TextView,
        isSelected: Boolean,
    ) {
        pill.isSelected = isSelected
        pill.setTextColor(if (isSelected) DashboardTheme.ACCENT_ACTIVE else DashboardTheme.TEXT_SECONDARY)
        val fill =
            if (isSelected) {
                DashboardTheme.withAlpha(DashboardTheme.ACCENT_ACTIVE, 0.14f)
            } else {
                DashboardTheme.BACKGROUND
            }
        val borderColor =
            if (isSelected) {
                DashboardTheme.withAlpha(DashboardTheme.ACCENT_ACTIVE, 0.35f)
            } else {
                Color.TRANSPARENT
            }
        pill.background =
            DashboardTheme.ripple(
                DashboardTheme.roundedRect(
                    context = context,
                    fillColor = fill,
                    cornerRadiusDp = 12f,
                    borderWidthDp = if (isSelected) 1f else 0f,
                    borderColor = borderColor,
                ),
            )
    }
}
