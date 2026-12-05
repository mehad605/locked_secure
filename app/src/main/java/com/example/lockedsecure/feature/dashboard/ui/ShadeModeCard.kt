package com.example.lockedsecure.feature.dashboard.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import com.example.lockedsecure.R
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode

/**
 * Self-contained matte-dark 3-mode selector card letting the user choose how LockedSecure
 * protects the lock-screen notification shade and Quick Settings toggles.
 */
internal class ShadeModeCard(
    private val context: Context,
    private val onSelectMode: (LockScreenShadeMode) -> Unit,
) {
    private val shieldPill = buildSegmentPill(R.string.shade_mode_shield_toggles, LockScreenShadeMode.SHIELD_TOGGLES)
    private val blockPill = buildSegmentPill(R.string.shade_mode_block_shade, LockScreenShadeMode.BLOCK_SHADE)
    private val allowPill = buildSegmentPill(R.string.shade_mode_allow_shade, LockScreenShadeMode.ALLOW_SHADE)
    private val descriptionView = buildDescriptionText()

    val rootView: LinearLayout = buildCardContainer()

    fun render(mode: LockScreenShadeMode) {
        bindPill(shieldPill, mode == LockScreenShadeMode.SHIELD_TOGGLES)
        bindPill(blockPill, mode == LockScreenShadeMode.BLOCK_SHADE)
        bindPill(allowPill, mode == LockScreenShadeMode.ALLOW_SHADE)
        val descRes =
            when (mode) {
                LockScreenShadeMode.SHIELD_TOGGLES -> R.string.shade_mode_desc_shield
                LockScreenShadeMode.BLOCK_SHADE -> R.string.shade_mode_desc_block
                LockScreenShadeMode.ALLOW_SHADE -> R.string.shade_mode_desc_allow
            }
        descriptionView.setText(descRes)
    }

    private fun buildCardContainer(): LinearLayout {
        val padH = DashboardTheme.dp(context, 16f)
        val padV = DashboardTheme.dp(context, 16f)
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = DashboardComponents.matchWidthParams()
            background =
                DashboardTheme.roundedRect(
                    context = context,
                    fillColor = DashboardTheme.CARD_BACKGROUND,
                    cornerRadiusDp = 22f,
                    borderWidthDp = 1f,
                    borderColor = DashboardTheme.CARD_BORDER,
                )
            setPadding(padH, padV, padH, padV)
            addView(buildTitleText())
            addView(DashboardComponents.fixedSpacer(context, 10f))
            addView(buildSegmentRow())
            addView(DashboardComponents.fixedSpacer(context, 10f))
            addView(descriptionView)
        }
    }

    private fun buildTitleText(): TextView =
        TextView(context).apply {
            setText(R.string.shade_mode_section_title)
            setTextColor(DashboardTheme.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.16f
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

    private fun buildSegmentPill(
        labelRes: Int,
        mode: LockScreenShadeMode,
    ): TextView =
        TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, DashboardTheme.dp(context, 40f), 1f)
            gravity = Gravity.CENTER
            setText(labelRes)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            maxLines = 1
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            isClickable = true
            isFocusable = true
            setOnClickListener { onSelectMode(mode) }
        }

    private fun buildDescriptionText(): TextView =
        TextView(context).apply {
            layoutParams =
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            setTextColor(DashboardTheme.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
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
