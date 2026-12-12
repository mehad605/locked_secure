package com.example.lockedsecure.feature.dashboard.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Space
import android.widget.TextView
import com.example.lockedsecure.R
import com.example.lockedsecure.feature.dashboard.domain.GuardSettings
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode
import com.example.lockedsecure.feature.volumefloor.domain.VolumeFloorPolicy

/**
 * HCI-grounded Lock-Screen Guards card combining:
 * 1. Notification Tray Guard (3-way segmented control + live plain-English explanation)
 * 2. Volume Floor Guard (toggle + live % badge + progressive-disclosure SeekBar for 10%–100%)
 */
internal class ShadeModeCard(
    private val context: Context,
    private val onSelectMode: (LockScreenShadeMode) -> Unit,
    private val onToggleVolumeFloor: (Boolean) -> Unit,
    private val onChangeVolumeFloorPercent: (Int) -> Unit,
) {
    private val allowPill = buildSegmentPill(R.string.shade_mode_allow_shade, LockScreenShadeMode.ALLOW_SHADE)
    private val shieldPill = buildSegmentPill(R.string.shade_mode_shield_toggles, LockScreenShadeMode.SHIELD_TOGGLES)
    private val blockPill = buildSegmentPill(R.string.shade_mode_block_shade, LockScreenShadeMode.BLOCK_SHADE)
    private val shadeDescriptionView = GuardCardComponents.buildCaptionText(context)

    private val volumeBadgeView = GuardCardComponents.buildPercentBadge(context)
    private val volumeDescriptionView = GuardCardComponents.buildCaptionText(context)
    private val volumeFloorPill = GuardCardComponents.buildTogglePill(context) { onToggleVolumeFloor(!volumeEnabled) }
    private val volumeSlider = buildVolumeSeekBar()
    private val sliderRow = buildSliderRow()

    private var volumeEnabled: Boolean = true
    private var volumePercent: Int = VolumeFloorPolicy.DEFAULT_FLOOR_PERCENT
    private var updatingSliderProgrammatically: Boolean = false

    val rootView: LinearLayout = buildCardContainer()

    fun render(settings: GuardSettings) {
        GuardCardComponents.bindPillStyle(context, allowPill, settings.shadeMode == LockScreenShadeMode.ALLOW_SHADE)
        GuardCardComponents.bindPillStyle(context, shieldPill, settings.shadeMode == LockScreenShadeMode.SHIELD_TOGGLES)
        GuardCardComponents.bindPillStyle(context, blockPill, settings.shadeMode == LockScreenShadeMode.BLOCK_SHADE)
        shadeDescriptionView.setText(
            when (settings.shadeMode) {
                LockScreenShadeMode.SHIELD_TOGGLES -> R.string.shade_mode_desc_shield
                LockScreenShadeMode.BLOCK_SHADE -> R.string.shade_mode_desc_block
                LockScreenShadeMode.ALLOW_SHADE -> R.string.shade_mode_desc_allow
            },
        )
        renderVolumeControls(settings.volumeFloorEnabled, settings.volumeFloorPercent)
    }

    private fun renderVolumeControls(
        enabled: Boolean,
        percent: Int,
    ) {
        volumeEnabled = enabled
        volumePercent = VolumeFloorPolicy.sanitizePercent(percent)
        volumeFloorPill.setText(if (enabled) R.string.state_on else R.string.state_off)
        GuardCardComponents.bindPillStyle(context, volumeFloorPill, enabled)
        volumeBadgeView.visibility = if (enabled) View.VISIBLE else View.GONE
        volumeBadgeView.text = context.getString(R.string.volume_floor_percent_format, volumePercent)
        volumeDescriptionView.text =
            if (enabled) {
                context.getString(R.string.volume_floor_desc_on, volumePercent)
            } else {
                context.getString(R.string.volume_floor_desc_off)
            }
        sliderRow.visibility = if (enabled) View.VISIBLE else View.GONE
        updatingSliderProgrammatically = true
        volumeSlider.progress = percentToProgress(volumePercent)
        updatingSliderProgrammatically = false
    }

    private fun buildCardContainer(): LinearLayout {
        val pad = DashboardTheme.dp(context, 18f)
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = DashboardComponents.matchWidthParams()
            background =
                DashboardTheme.roundedRect(context, DashboardTheme.CARD_BACKGROUND, 22f, 1f, DashboardTheme.CARD_BORDER)
            setPadding(pad, pad, pad, pad)
            addView(GuardCardComponents.buildSectionTitle(context, R.string.shade_mode_section_title))
            addView(DashboardComponents.fixedSpacer(context, 12f))
            addView(GuardCardComponents.buildRowTitle(context, R.string.tray_guard_title))
            addView(DashboardComponents.fixedSpacer(context, 8f))
            addView(buildSegmentRow())
            addView(DashboardComponents.fixedSpacer(context, 8f))
            addView(shadeDescriptionView)
            addView(DashboardComponents.fixedSpacer(context, 16f))
            addView(GuardCardComponents.buildDivider(context))
            addView(DashboardComponents.fixedSpacer(context, 16f))
            addView(buildVolumeHeaderRow())
            addView(DashboardComponents.fixedSpacer(context, 6f))
            addView(volumeDescriptionView)
            addView(sliderRow)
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

    private fun buildVolumeHeaderRow(): LinearLayout {
        val titleCluster =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(GuardCardComponents.buildRowTitle(context, R.string.volume_floor_title))
                addView(
                    Space(context).apply {
                        layoutParams =
                            LinearLayout.LayoutParams(DashboardTheme.dp(context, 8f), 1)
                    },
                )
                addView(volumeBadgeView)
            }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = DashboardComponents.matchWidthParams()
            addView(titleCluster)
            addView(
                Space(context).apply { layoutParams = LinearLayout.LayoutParams(DashboardTheme.dp(context, 10f), 1) },
            )
            addView(volumeFloorPill)
        }
    }

    private fun buildSliderRow(): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = DashboardComponents.matchWidthParams()
            setPadding(0, DashboardTheme.dp(context, 10f), 0, 0)
            addView(GuardCardComponents.buildBoundLabel(context, R.string.volume_floor_min_label))
            addView(volumeSlider)
            addView(GuardCardComponents.buildBoundLabel(context, R.string.volume_floor_max_label))
        }

    private fun buildVolumeSeekBar(): SeekBar =
        SeekBar(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, DashboardTheme.dp(context, 40f), 1f)
            max = SLIDER_STEPS
            progressTintList = ColorStateList.valueOf(DashboardTheme.ACCENT_ACTIVE)
            thumbTintList = ColorStateList.valueOf(DashboardTheme.ACCENT_ACTIVE)
            progressBackgroundTintList = ColorStateList.valueOf(DashboardTheme.CARD_BORDER)
            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        seekBar: SeekBar?,
                        progress: Int,
                        fromUser: Boolean,
                    ) {
                        if (updatingSliderProgrammatically) return
                        val nextPercent = progressToPercent(progress)
                        volumePercent = nextPercent
                        volumeBadgeView.text = context.getString(R.string.volume_floor_percent_format, nextPercent)
                        volumeDescriptionView.text = context.getString(R.string.volume_floor_desc_on, nextPercent)
                        if (fromUser) onChangeVolumeFloorPercent(nextPercent)
                    }

                    override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit

                    override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
                },
            )
        }

    private fun buildSegmentPill(
        labelRes: Int,
        mode: LockScreenShadeMode,
    ): TextView =
        TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, DashboardTheme.dp(context, 42f), 1f)
            gravity = Gravity.CENTER
            setText(labelRes)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            maxLines = 1
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            isClickable = true
            isFocusable = true
            setOnClickListener { onSelectMode(mode) }
        }

    private companion object {
        const val SLIDER_STEPS =
            (VolumeFloorPolicy.MAX_FLOOR_PERCENT - VolumeFloorPolicy.MIN_FLOOR_PERCENT) / VolumeFloorPolicy.STEP_PERCENT
    }
}

private fun percentToProgress(percent: Int): Int =
    ((percent - VolumeFloorPolicy.MIN_FLOOR_PERCENT) / VolumeFloorPolicy.STEP_PERCENT).coerceAtLeast(0)

private fun progressToPercent(progress: Int): Int =
    VolumeFloorPolicy.sanitizePercent(
        VolumeFloorPolicy.MIN_FLOOR_PERCENT + progress * VolumeFloorPolicy.STEP_PERCENT,
    )
