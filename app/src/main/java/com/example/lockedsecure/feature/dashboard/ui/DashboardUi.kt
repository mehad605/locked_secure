package com.example.lockedsecure.feature.dashboard.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Space
import android.widget.TextView
import com.example.lockedsecure.R
import com.example.lockedsecure.feature.dashboard.domain.GuardSettings
import com.example.lockedsecure.feature.dashboard.domain.ProtectionStatus
import com.example.lockedsecure.feature.powerblocker.domain.LockScreenShadeMode
import com.example.lockedsecure.feature.volumefloor.VolumeFloorPolicy
import kotlin.math.roundToInt

interface DashboardUi {
    val rootView: View
    fun render(status: ProtectionStatus)
    fun renderSettings(settings: GuardSettings)
}

data class DashboardCallbacks(
    val onOpenAccessibility: () -> Unit,
    val onOpenAdmin: () -> Unit,
    val onSelectShadeMode: (LockScreenShadeMode) -> Unit = {},
    val onToggleVolumeFloor: (Boolean) -> Unit = {},
    val onChangeVolumeFloorPercent: (Int) -> Unit = {},
    val onToggleStartOnBoot: (Boolean) -> Unit = {},
)

object DashboardViewFactory {
    fun create(context: Context, callbacks: DashboardCallbacks): DashboardUi = NativeDashboardUi(context, callbacks)
}

private const val BG = 0xFF0D0D11.toInt()
private const val CARD_BG = 0xFF17171C.toInt()
private const val CARD_BORDER = 0xFF22222B.toInt()
private const val GREEN = 0xFF10B981.toInt()
private const val RED = 0xFFEF4444.toInt()
private const val TXT1 = 0xFFF4F4F5.toInt()
private const val TXT2 = 0xFFA1A1AA.toInt()
private const val MUTED = 0xFF71717A.toInt()

private fun Context.dp(v: Float) = (v * resources.displayMetrics.density).roundToInt()
private fun alpha(c: Int, f: Float) = Color.argb((255f * f).roundToInt().coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))
private fun Context.rect(fill: Int, r: Float, bw: Float = 0f, bc: Int = Color.TRANSPARENT) = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    setColor(fill)
    cornerRadius = dp(r).toFloat()
    if (bw > 0f) setStroke(dp(bw), bc)
}
private fun circle(fill: Int) = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    setColor(fill)
}
private fun ripple(d: Drawable): Drawable = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), d, null)
private fun matchW() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

private class ShieldView(context: Context) : View(context) {
    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dp(3f).toFloat()
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = RED
    }
    fun setTintColor(c: Int) {
        if (paint.color != c) {
            paint.color = c
            invalidate()
        }
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        path.reset()
        if (w <= 0 || h <= 0) return
        val wf = w.toFloat()
        val hf = h.toFloat()
        path.moveTo(wf * 0.5f, hf * 0.1f)
        path.cubicTo(wf * 0.85f, hf * 0.1f, wf * 0.9f, hf * 0.25f, wf * 0.9f, hf * 0.45f)
        path.cubicTo(wf * 0.9f, hf * 0.72f, wf * 0.5f, hf * 0.92f, wf * 0.5f, hf * 0.92f)
        path.cubicTo(wf * 0.5f, hf * 0.92f, wf * 0.1f, hf * 0.72f, wf * 0.1f, hf * 0.45f)
        path.cubicTo(wf * 0.1f, hf * 0.25f, wf * 0.15f, hf * 0.1f, wf * 0.5f, hf * 0.1f)
        path.close()
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawPath(path, paint)
    }
}

private class NativeDashboardUi(private val ctx: Context, cb: DashboardCallbacks) : DashboardUi {
    private fun sp(h: Float) = Space(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, ctx.dp(h)) }
    private fun hsp(w: Float) = Space(ctx).apply { layoutParams = LinearLayout.LayoutParams(ctx.dp(w), 1) }
    private fun div() = View(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(1f))
        setBackgroundColor(CARD_BORDER)
    }
    private fun tv(res: Int = 0, color: Int = TXT1, sp: Float = 14f, bold: Boolean = false, ls: Float = 0f) = TextView(ctx).apply {
        if (res != 0) setText(res)
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
        if (ls != 0f) letterSpacing = ls
    }
    private fun pill(wDp: Float, hDp: Float, res: Int, sp: Float, onClick: () -> Unit) = TextView(ctx).apply {
        layoutParams = if (wDp == 0f) LinearLayout.LayoutParams(0, ctx.dp(hDp), 1f) else LinearLayout.LayoutParams(ctx.dp(wDp), ctx.dp(hDp))
        gravity = Gravity.CENTER
        setText(res)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        maxLines = 1
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }
    private fun bindPill(p: TextView, sel: Boolean) {
        p.isSelected = sel
        p.setTextColor(if (sel) GREEN else TXT2)
        p.background = ripple(ctx.rect(if (sel) alpha(GREEN, 0.15f) else BG, 12f, 1f, if (sel) alpha(GREEN, 0.38f) else CARD_BORDER))
    }
    private fun card(r: Float, build: LinearLayout.() -> Unit) = LinearLayout(ctx).apply {
        val pad = ctx.dp(18f)
        orientation = LinearLayout.VERTICAL
        layoutParams = matchW()
        background = ctx.rect(CARD_BG, r, 1f, CARD_BORDER)
        setPadding(pad, pad, pad, pad)
        build()
    }
    private fun statusRow(): Triple<LinearLayout, View, TextView> {
        val dot = View(ctx).apply { layoutParams = LinearLayout.LayoutParams(ctx.dp(6f), ctx.dp(6f)) }
        val lbl = tv(sp = 13f).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = matchW()
            addView(dot)
            addView(hsp(8f))
            addView(lbl)
        }
        return Triple(row, dot, lbl)
    }
    private fun actionBtn(onClick: () -> Unit) = Button(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(48f))
        isAllCaps = false
        stateListAnimator = null
        elevation = 0f
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        letterSpacing = 0.02f
        setOnClickListener { onClick() }
    }

    private val shieldIcon = ShieldView(ctx)
    private val shieldHalo = FrameLayout(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(ctx.dp(78f), ctx.dp(78f))
        addView(shieldIcon, FrameLayout.LayoutParams(ctx.dp(38f), ctx.dp(38f), Gravity.CENTER))
    }
    private val shieldHeadline = tv(sp = 20f, bold = true, ls = 0.02f)
    private val powerRow = statusRow()
    private val adminRow = statusRow()
    private val powerBtn = actionBtn(cb.onOpenAccessibility)
    private val adminBtn = actionBtn(cb.onOpenAdmin)

    private val allowPill = pill(0f, 42f, R.string.shade_mode_allow_shade, 11.5f) { cb.onSelectShadeMode(LockScreenShadeMode.ALLOW_SHADE) }
    private val shieldPill = pill(0f, 42f, R.string.shade_mode_shield_toggles, 11.5f) { cb.onSelectShadeMode(LockScreenShadeMode.SHIELD_TOGGLES) }
    private val blockPill = pill(0f, 42f, R.string.shade_mode_block_shade, 11.5f) { cb.onSelectShadeMode(LockScreenShadeMode.BLOCK_SHADE) }
    private val shadeDesc = tv(color = TXT2, sp = 12f).apply { layoutParams = matchW() }

    private var volEnabled = true
    private var volPercent = VolumeFloorPolicy.DEFAULT_FLOOR_PERCENT
    private var updatingSlider = false
    private val volBadge = tv(color = GREEN, sp = 12f, bold = true).apply {
        setPadding(ctx.dp(8f), ctx.dp(2f), ctx.dp(8f), ctx.dp(2f))
        background = ctx.rect(alpha(GREEN, 0.14f), 8f)
    }
    private val volDesc = tv(color = TXT2, sp = 12f).apply { layoutParams = matchW() }
    private val volPill = pill(62f, 36f, R.string.state_on, 12f) { cb.onToggleVolumeFloor(!volEnabled) }
    private val volSlider = SeekBar(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(0, ctx.dp(40f), 1f)
        max = (VolumeFloorPolicy.MAX_FLOOR_PERCENT - VolumeFloorPolicy.MIN_FLOOR_PERCENT) / VolumeFloorPolicy.STEP_PERCENT
        progressTintList = ColorStateList.valueOf(GREEN)
        thumbTintList = ColorStateList.valueOf(GREEN)
        progressBackgroundTintList = ColorStateList.valueOf(CARD_BORDER)
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                if (updatingSlider) return
                volPercent = VolumeFloorPolicy.sanitizePercent(VolumeFloorPolicy.MIN_FLOOR_PERCENT + p * VolumeFloorPolicy.STEP_PERCENT)
                volBadge.text = ctx.getString(R.string.volume_floor_percent_format, volPercent)
                volDesc.text = ctx.getString(R.string.volume_floor_desc_on, volPercent)
                if (fromUser) cb.onChangeVolumeFloorPercent(volPercent)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) = Unit
            override fun onStopTrackingTouch(sb: SeekBar?) = Unit
        })
    }
    private val sliderRow = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = matchW()
        setPadding(0, ctx.dp(10f), 0, 0)
        addView(tv(R.string.volume_floor_min_label, MUTED, 11f))
        addView(volSlider)
        addView(tv(R.string.volume_floor_max_label, MUTED, 11f))
    }

    private var bootEnabled = true
    private val bootPill = pill(62f, 36f, R.string.state_on, 12f) { cb.onToggleStartOnBoot(!bootEnabled) }
    private val bootDesc = tv(color = TXT2, sp = 12f).apply { layoutParams = matchW() }

    override val rootView: View = buildRoot()

    private fun buildRoot(): ScrollView {
        val base = ctx.dp(20f)
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(base, base, base, base)
            addView(
                LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(0, ctx.dp(8f), 0, ctx.dp(4f))
                    addView(tv(R.string.dashboard_title, TXT1, 17f, true, 0.22f).apply { typeface = Typeface.create("sans-serif", Typeface.BOLD) })
                    addView(sp(3f))
                    addView(tv(R.string.dashboard_subtitle, MUTED, 10f, false, 0.20f))
                },
            )
            addView(sp(16f))
            addView(
                card(24f) {
                    addView(
                        LinearLayout(ctx).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            layoutParams = matchW()
                            addView(shieldHalo)
                            addView(hsp(16f))
                            addView(
                                LinearLayout(ctx).apply {
                                    orientation = LinearLayout.VERTICAL
                                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                                    addView(shieldHeadline)
                                    addView(sp(8f))
                                    addView(powerRow.first)
                                    addView(sp(5f))
                                    addView(adminRow.first)
                                },
                            )
                        },
                    )
                    addView(sp(16f))
                    addView(div())
                    addView(sp(14f))
                    addView(powerBtn)
                    addView(sp(10f))
                    addView(adminBtn)
                },
                matchW(),
            )
            addView(sp(14f))
            addView(
                card(22f) {
                    addView(tv(R.string.shade_mode_section_title, MUTED, 10.5f, true, 0.16f))
                    addView(sp(12f))
                    addView(tv(R.string.tray_guard_title, TXT1, 14f, true))
                    addView(sp(8f))
                    addView(
                        LinearLayout(ctx).apply {
                            orientation = LinearLayout.HORIZONTAL
                            layoutParams = matchW()
                            addView(allowPill)
                            addView(hsp(6f))
                            addView(shieldPill)
                            addView(hsp(6f))
                            addView(blockPill)
                        },
                    )
                    addView(sp(8f))
                    addView(shadeDesc)
                    addView(sp(16f))
                    addView(div())
                    addView(sp(16f))
                    addView(
                        LinearLayout(ctx).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            layoutParams = matchW()
                            addView(
                                LinearLayout(ctx).apply {
                                    orientation = LinearLayout.HORIZONTAL
                                    gravity = Gravity.CENTER_VERTICAL
                                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                                    addView(tv(R.string.volume_floor_title, TXT1, 14f, true))
                                    addView(hsp(8f))
                                    addView(volBadge)
                                },
                            )
                            addView(hsp(10f))
                            addView(volPill)
                        },
                    )
                    addView(sp(6f))
                    addView(volDesc)
                    addView(sliderRow)
                },
                matchW(),
            )
            addView(sp(14f))
            addView(
                card(22f) {
                    addView(tv(R.string.startup_section_title, MUTED, 10.5f, true, 0.16f))
                    addView(sp(12f))
                    addView(
                        LinearLayout(ctx).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            layoutParams = matchW()
                            addView(tv(R.string.start_on_boot_title, TXT1, 14f, true).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
                            addView(hsp(10f))
                            addView(bootPill)
                        },
                    )
                    addView(sp(6f))
                    addView(bootDesc)
                },
                matchW(),
            )
            addView(sp(16f))
        }
        return ScrollView(ctx).apply {
            isFillViewport = true
            setBackgroundColor(BG)
            addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            setOnApplyWindowInsetsListener { _, ins ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val b = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    col.setPadding(base + b.left, base + b.top, base + b.right, base + b.bottom)
                } else {
                    @Suppress("DEPRECATION")
                    col.setPadding(base + ins.systemWindowInsetLeft, base + ins.systemWindowInsetTop, base + ins.systemWindowInsetRight, base + ins.systemWindowInsetBottom)
                }
                ins
            }
        }
    }

    override fun render(status: ProtectionStatus) {
        val tint = if (status.isFullyProtected) GREEN else RED
        shieldHalo.background = circle(alpha(tint, 0.10f))
        shieldIcon.setTintColor(tint)
        shieldHeadline.setText(if (status.isFullyProtected) R.string.status_shield_active else R.string.status_shield_offline)
        fun bindRow(r: Triple<LinearLayout, View, TextView>, res: Int, on: Boolean) {
            r.second.background = circle(if (on) GREEN else RED)
            r.third.text = ctx.getString(R.string.status_row_format, ctx.getString(res), ctx.getString(if (on) R.string.state_protected else R.string.state_unprotected))
            r.third.setTextColor(if (on) TXT1 else TXT2)
        }
        fun bindBtn(b: Button, on: Boolean, onRes: Int, offRes: Int) {
            b.setText(if (on) onRes else offRes)
            b.setTextColor(if (on) GREEN else Color.WHITE)
            b.background = ripple(ctx.rect(if (on) alpha(GREEN, 0.12f) else RED, 14f, if (on) 1f else 0f, if (on) alpha(GREEN, 0.32f) else Color.TRANSPARENT))
        }
        bindRow(powerRow, R.string.label_power_blocker, status.isAccessibilityEnabled)
        bindRow(adminRow, R.string.label_uninstall_protection, status.isAdminEnabled)
        bindBtn(powerBtn, status.isAccessibilityEnabled, R.string.btn_blocker_enabled, R.string.btn_enable_power_blocker)
        bindBtn(adminBtn, status.isAdminEnabled, R.string.btn_admin_enabled, R.string.btn_enable_admin_protection)
    }

    override fun renderSettings(settings: GuardSettings) {
        bindPill(allowPill, settings.shadeMode == LockScreenShadeMode.ALLOW_SHADE)
        bindPill(shieldPill, settings.shadeMode == LockScreenShadeMode.SHIELD_TOGGLES)
        bindPill(blockPill, settings.shadeMode == LockScreenShadeMode.BLOCK_SHADE)
        shadeDesc.setText(
            when (settings.shadeMode) {
                LockScreenShadeMode.SHIELD_TOGGLES -> R.string.shade_mode_desc_shield
                LockScreenShadeMode.BLOCK_SHADE -> R.string.shade_mode_desc_block
                LockScreenShadeMode.ALLOW_SHADE -> R.string.shade_mode_desc_allow
            },
        )
        volEnabled = settings.volumeFloorEnabled
        volPercent = VolumeFloorPolicy.sanitizePercent(settings.volumeFloorPercent)
        volPill.setText(if (volEnabled) R.string.state_on else R.string.state_off)
        bindPill(volPill, volEnabled)
        volBadge.visibility = if (volEnabled) View.VISIBLE else View.GONE
        volBadge.text = ctx.getString(R.string.volume_floor_percent_format, volPercent)
        volDesc.text = if (volEnabled) ctx.getString(R.string.volume_floor_desc_on, volPercent) else ctx.getString(R.string.volume_floor_desc_off)
        sliderRow.visibility = if (volEnabled) View.VISIBLE else View.GONE
        updatingSlider = true
        volSlider.progress = ((volPercent - VolumeFloorPolicy.MIN_FLOOR_PERCENT) / VolumeFloorPolicy.STEP_PERCENT).coerceAtLeast(0)
        updatingSlider = false
        bootEnabled = settings.startOnBootEnabled
        bootPill.setText(if (bootEnabled) R.string.state_on else R.string.state_off)
        bindPill(bootPill, bootEnabled)
        bootDesc.setText(if (bootEnabled) R.string.start_on_boot_desc_on else R.string.start_on_boot_desc_off)
    }
}
