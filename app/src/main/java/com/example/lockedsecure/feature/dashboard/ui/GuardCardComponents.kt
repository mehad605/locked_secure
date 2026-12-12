package com.example.lockedsecure.feature.dashboard.ui

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.example.lockedsecure.R

/**
 * Shared pure-Android view primitives used by [ShadeModeCard] and [StartupCard] so card headers,
 * dividers, captions, and pill toggles stay visually consistent across the dashboard.
 */
internal object GuardCardComponents {
    fun buildSectionTitle(
        context: Context,
        textRes: Int,
    ): TextView =
        TextView(context).apply {
            setText(textRes)
            setTextColor(DashboardTheme.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.16f
        }

    fun buildDivider(context: Context): View =
        View(context).apply {
            layoutParams =
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, DashboardTheme.dp(context, 1f))
            setBackgroundColor(DashboardTheme.CARD_BORDER)
        }

    fun buildRowTitle(
        context: Context,
        textRes: Int,
    ): TextView =
        TextView(context).apply {
            setText(textRes)
            setTextColor(DashboardTheme.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }

    fun buildCaptionText(context: Context): TextView =
        TextView(context).apply {
            layoutParams = DashboardComponents.matchWidthParams()
            setTextColor(DashboardTheme.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }

    fun buildBoundLabel(
        context: Context,
        textRes: Int,
    ): TextView =
        TextView(context).apply {
            setText(textRes)
            setTextColor(DashboardTheme.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

    fun buildPercentBadge(context: Context): TextView =
        TextView(context).apply {
            val padH = DashboardTheme.dp(context, 8f)
            val padV = DashboardTheme.dp(context, 2f)
            setTextColor(DashboardTheme.ACCENT_ACTIVE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(padH, padV, padH, padV)
            background =
                DashboardTheme.roundedRect(
                    context = context,
                    fillColor = DashboardTheme.withAlpha(DashboardTheme.ACCENT_ACTIVE, 0.14f),
                    cornerRadiusDp = 8f,
                )
        }

    fun buildTogglePill(
        context: Context,
        onClick: () -> Unit,
    ): TextView =
        TextView(context).apply {
            layoutParams =
                LinearLayout.LayoutParams(DashboardTheme.dp(context, 62f), DashboardTheme.dp(context, 36f))
            gravity = Gravity.CENTER
            setText(R.string.state_on)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    fun bindPillStyle(
        context: Context,
        pill: TextView,
        isSelected: Boolean,
    ) {
        pill.isSelected = isSelected
        pill.setTextColor(if (isSelected) DashboardTheme.ACCENT_ACTIVE else DashboardTheme.TEXT_SECONDARY)
        val fill =
            if (isSelected) {
                DashboardTheme.withAlpha(DashboardTheme.ACCENT_ACTIVE, 0.15f)
            } else {
                DashboardTheme.BACKGROUND
            }
        val borderColor =
            if (isSelected) {
                DashboardTheme.withAlpha(DashboardTheme.ACCENT_ACTIVE, 0.38f)
            } else {
                DashboardTheme.CARD_BORDER
            }
        pill.background =
            DashboardTheme.ripple(
                DashboardTheme.roundedRect(context, fill, 12f, 1f, borderColor),
            )
    }
}
