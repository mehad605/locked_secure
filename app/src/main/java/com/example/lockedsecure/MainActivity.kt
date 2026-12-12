package com.example.lockedsecure

import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsetsController
import android.widget.Toast
import com.example.lockedsecure.app.LockedSecureApp
import com.example.lockedsecure.feature.dashboard.domain.DashboardController
import com.example.lockedsecure.feature.dashboard.domain.NavigationResult
import com.example.lockedsecure.feature.dashboard.domain.SettingsTarget
import com.example.lockedsecure.feature.dashboard.ui.DashboardCallbacks
import com.example.lockedsecure.feature.dashboard.ui.DashboardUi
import com.example.lockedsecure.feature.dashboard.ui.DashboardViewFactory

class MainActivity : Activity() {
    private var controller: DashboardController? = null
    private var dashboardUi: DashboardUi? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val graph = LockedSecureApp.graph(this).also { it.authorizeCurrentBoot() }
        val ctrl = graph.createDashboardController(this)
        val ui =
            DashboardViewFactory.create(
                this,
                DashboardCallbacks(
                    onOpenAccessibility = { handleNav(ctrl.onPowerBlockerAction()) },
                    onOpenAdmin = { handleNav(ctrl.onAdminProtectionAction()) },
                    onSelectShadeMode = {
                        ctrl.onShadeModeSelected(it)
                        dashboardUi?.renderSettings(ctrl.loadGuardSettings())
                    },
                    onToggleVolumeFloor = {
                        ctrl.onVolumeFloorToggled(it)
                        dashboardUi?.renderSettings(ctrl.loadGuardSettings())
                    },
                    onChangeVolumeFloorPercent = { ctrl.onVolumeFloorPercentChanged(it) },
                    onToggleStartOnBoot = {
                        ctrl.onStartOnBootToggled(it)
                        graph.authorizeCurrentBoot()
                        dashboardUi?.renderSettings(ctrl.loadGuardSettings())
                    },
                ),
            )
        controller = ctrl
        dashboardUi = ui
        setContentView(ui.rootView)
        @Suppress("DEPRECATION")
        run {
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor =
                Color.TRANSPARENT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            @Suppress("DEPRECATION")
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.setSystemBarsAppearance(
                0,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            )
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
        ui.render(ctrl.loadStatus())
        ui.renderSettings(ctrl.loadGuardSettings())
    }

    override fun onResume() {
        super.onResume()
        LockedSecureApp.graph(this).authorizeCurrentBoot()
        val ctrl = controller ?: return
        dashboardUi?.render(ctrl.loadStatus())
        dashboardUi?.renderSettings(ctrl.loadGuardSettings())
    }

    override fun onDestroy() {
        controller = null
        dashboardUi = null
        super.onDestroy()
    }

    private fun handleNav(result: NavigationResult) {
        if (result is NavigationResult.Unavailable) {
            Toast
                .makeText(
                    this,
                    if (result.target == SettingsTarget.ACCESSIBILITY) {
                        R.string.toast_accessibility_settings_unavailable
                    } else {
                        R.string.toast_admin_settings_unavailable
                    },
                    Toast.LENGTH_SHORT,
                ).show()
        }
    }
}
