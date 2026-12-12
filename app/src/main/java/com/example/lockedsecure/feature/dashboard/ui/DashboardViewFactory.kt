package com.example.lockedsecure.feature.dashboard.ui

import android.content.Context
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import com.example.lockedsecure.R
import com.example.lockedsecure.feature.dashboard.domain.GuardSettings
import com.example.lockedsecure.feature.dashboard.domain.ProtectionStatus
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode

/**
 * Callback bundle wired into [DashboardViewFactory.create].
 */
data class DashboardCallbacks(
    val onOpenAccessibility: () -> Unit,
    val onOpenAdmin: () -> Unit,
    val onSelectShadeMode: (LockScreenShadeMode) -> Unit = {},
    val onToggleVolumeFloor: (Boolean) -> Unit = {},
    val onChangeVolumeFloorPercent: (Int) -> Unit = {},
    val onToggleStartOnBoot: (Boolean) -> Unit = {},
)

/**
 * Factory creating the pure Android View implementation of [DashboardUi].
 *
 * Renders an HCI-structured 3-card matte-dark dashboard (Core Protection + Lock-Screen Guards +
 * Startup) with zero Jetpack Compose or AndroidX dependencies.
 */
object DashboardViewFactory {
    /** Builds a [DashboardUi] attached to [context] with [callbacks]. */
    fun create(
        context: Context,
        callbacks: DashboardCallbacks,
    ): DashboardUi = NativeDashboardUi(context, callbacks)
}

private class NativeDashboardUi(
    private val context: Context,
    callbacks: DashboardCallbacks,
) : DashboardUi {
    private val shieldIcon = ShieldView(context)
    private val shieldHalo = DashboardComponents.buildShieldHalo(context, shieldIcon)
    private val shieldHeadline = DashboardComponents.buildHeadlineText(context)
    private val powerRow = DashboardComponents.buildStatusRow(context)
    private val adminRow = DashboardComponents.buildStatusRow(context)
    private val powerButton = DashboardComponents.buildActionButton(context, callbacks.onOpenAccessibility)
    private val adminButton = DashboardComponents.buildActionButton(context, callbacks.onOpenAdmin)
    private val shadeModeCard =
        ShadeModeCard(
            context = context,
            onSelectMode = callbacks.onSelectShadeMode,
            onToggleVolumeFloor = callbacks.onToggleVolumeFloor,
            onChangeVolumeFloorPercent = callbacks.onChangeVolumeFloorPercent,
        )
    private val startupCard = StartupCard(context, callbacks.onToggleStartOnBoot)

    override val rootView: View = buildRootScrollView()

    override fun renderSettings(settings: GuardSettings) {
        shadeModeCard.render(settings)
        startupCard.render(settings.startOnBootEnabled)
    }

    override fun render(status: ProtectionStatus) {
        val tint =
            if (status.isFullyProtected) {
                DashboardTheme.ACCENT_ACTIVE
            } else {
                DashboardTheme.ACCENT_INACTIVE
            }
        shieldHalo.background = DashboardTheme.circle(DashboardTheme.withAlpha(tint, 0.10f))
        shieldIcon.setTintColor(tint)
        shieldHeadline.setText(
            if (status.isFullyProtected) R.string.status_shield_active else R.string.status_shield_offline,
        )
        DashboardComponents.bindStatusRow(
            context,
            powerRow,
            R.string.label_power_blocker,
            status.isAccessibilityEnabled,
        )
        DashboardComponents.bindStatusRow(context, adminRow, R.string.label_uninstall_protection, status.isAdminEnabled)
        DashboardComponents.bindActionButton(
            context = context,
            button = powerButton,
            isActive = status.isAccessibilityEnabled,
            activeTextRes = R.string.btn_blocker_enabled,
            inactiveTextRes = R.string.btn_enable_power_blocker,
        )
        DashboardComponents.bindActionButton(
            context = context,
            button = adminButton,
            isActive = status.isAdminEnabled,
            activeTextRes = R.string.btn_admin_enabled,
            inactiveTextRes = R.string.btn_enable_admin_protection,
        )
    }

    private fun buildRootScrollView(): ScrollView {
        val container = buildMainColumn()
        val scrollView =
            ScrollView(context).apply {
                isFillViewport = true
                setBackgroundColor(DashboardTheme.BACKGROUND)
                addView(
                    container,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
            }
        applySafeDrawingInsets(scrollView, container)
        return scrollView
    }

    private fun buildMainColumn(): LinearLayout {
        val pad = DashboardTheme.dp(context, 20f)
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(pad, pad, pad, pad)
            addView(DashboardComponents.buildHeader(context))
            addView(DashboardComponents.fixedSpacer(context, 16f))
            addView(buildCoreProtectionCard(), DashboardComponents.matchWidthParams())
            addView(DashboardComponents.fixedSpacer(context, 14f))
            addView(shadeModeCard.rootView, DashboardComponents.matchWidthParams())
            addView(DashboardComponents.fixedSpacer(context, 14f))
            addView(startupCard.rootView, DashboardComponents.matchWidthParams())
            addView(DashboardComponents.fixedSpacer(context, 16f))
        }
    }

    private fun buildCoreProtectionCard(): LinearLayout {
        val pad = DashboardTheme.dp(context, 18f)
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background =
                DashboardTheme.roundedRect(context, DashboardTheme.CARD_BACKGROUND, 24f, 1f, DashboardTheme.CARD_BORDER)
            setPadding(pad, pad, pad, pad)
            addView(buildHeroRow())
            addView(DashboardComponents.fixedSpacer(context, 16f))
            addView(GuardCardComponents.buildDivider(context))
            addView(DashboardComponents.fixedSpacer(context, 14f))
            addView(powerButton)
            addView(DashboardComponents.fixedSpacer(context, 10f))
            addView(adminButton)
        }
    }

    private fun buildHeroRow(): LinearLayout {
        val statusTextColumn =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(shieldHeadline)
                addView(DashboardComponents.fixedSpacer(context, 8f))
                addView(powerRow.container)
                addView(DashboardComponents.fixedSpacer(context, 5f))
                addView(adminRow.container)
            }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = DashboardComponents.matchWidthParams()
            addView(shieldHalo)
            addView(
                Space(context).apply {
                    layoutParams = LinearLayout.LayoutParams(DashboardTheme.dp(context, 16f), 1)
                },
            )
            addView(statusTextColumn)
        }
    }

    private fun applySafeDrawingInsets(
        scrollView: ScrollView,
        content: LinearLayout,
    ) {
        val base = DashboardTheme.dp(context, 20f)
        scrollView.setOnApplyWindowInsetsListener { _, insets ->
            val bars = extractSystemBarInsets(insets)
            content.setPadding(base + bars[0], base + bars[1], base + bars[2], base + bars[3])
            insets
        }
    }

    private fun extractSystemBarInsets(insets: WindowInsets): IntArray =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bars =
                insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
                )
            intArrayOf(bars.left, bars.top, bars.right, bars.bottom)
        } else {
            @Suppress("DEPRECATION")
            intArrayOf(
                insets.systemWindowInsetLeft,
                insets.systemWindowInsetTop,
                insets.systemWindowInsetRight,
                insets.systemWindowInsetBottom,
            )
        }
}
