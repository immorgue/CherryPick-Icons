package com.cosmod.launcherglass.ui

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.widget.AppCompatCheckBox
import androidx.appcompat.widget.AppCompatEditText
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.content.ContextCompat
import com.cosmod.launcherglass.R
import com.google.android.material.color.MaterialColors
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.util.Locale
import kotlin.math.roundToInt
import com.google.android.material.R as M

/** Interactive component samples with state scoped to each visit. */
internal class CouiGallery(
    private val activity: Activity,
    private val showPopup: (View, List<Pair<Int, String>>, Int, (Int) -> Unit) -> Unit
) {
    private val density = activity.resources.displayMetrics.density
    private val ink = theme(M.attr.colorOnSurface)
    private val muted = theme(M.attr.colorOnSurfaceVariant)
    private val surface = theme(M.attr.colorSurfaceContainer)
    private val raised = theme(M.attr.colorSurfaceContainerHigh)
    private val accent = resource(R.color.ui_control_accent)

    fun addTo(body: LinearLayout) {
        val catalog = column().apply {
            add(settingRow(string(R.string.ui_coui_catalog_title), string(R.string.ui_coui_catalog_hint),
                trailing = chevron().apply { rotation = -90f }) {
                activity.startActivity(Intent(activity, CouiCatalogActivity::class.java))
            })
        }
        body.add(CouiCardView.group(activity, catalog), bottom = 16)
        body.add(text(string(R.string.ui_coui_gallery_hint), 13f, true).apply {
            setPaddingRelative(dp(16), 0, dp(16), dp(12))
        })
        group(body, R.string.ui_coui_gallery_controls) { controls(this) }
        group(body, R.string.ui_coui_gallery_selection) { selection(this) }
        group(body, R.string.ui_coui_gallery_sliders) { sliders(this) }
        group(body, R.string.ui_coui_gallery_surfaces) { surfaces(this) }
        group(body, R.string.ui_coui_gallery_overlays) { overlays(this) }
        group(body, R.string.ui_coui_gallery_tokens) { tokens(this) }
    }

    private fun controls(group: LinearLayout) {
        val title = string(R.string.ui_coui_gallery_switch)
        val toggle = CouiSwitch(activity, accent).apply {
            contentDescription = title
            isChecked = true
            setOnCheckedChangeListener { view, _ -> view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
        }
        val switchSpec = activity.getString(R.string.ui_coui_gallery_switch_spec,
            CouiSwitch.TRACK_WIDTH_DP, CouiSwitch.TRACK_HEIGHT_DP, CouiSwitch.THUMB_DIAMETER_DP, CouiSwitch.MOTION_MS)
        group.add(settingRow(title, switchSpec, toggle) { toggle.performClick() })
        divider(group)
        val checkTitle = string(R.string.ui_coui_gallery_checkbox)
        val check = AppCompatCheckBox(activity).apply {
            contentDescription = checkTitle
            buttonTintList = ColorStateList.valueOf(accent)
            minimumWidth = dp(CouiGeometry.CONTROL_HEIGHT_DP)
            minimumHeight = dp(CouiGeometry.CONTROL_HEIGHT_DP)
        }
        group.add(settingRow(checkTitle, trailing = check) { check.performClick() })
        divider(group)
        val field = AppCompatEditText(activity).apply {
            hint = string(R.string.ui_coui_gallery_input_hint)
            contentDescription = string(R.string.ui_coui_gallery_input_hint)
            textSize = 16f
            setTextColor(ink)
            setHintTextColor(muted)
            setSingleLine()
            minHeight = dp(48)
            setPaddingRelative(dp(14), dp(8), dp(14), dp(8))
            background = roundBackground(raised, dp(14).toFloat())
        }
        group.add(padded().apply { add(field) })
        group.add(padded().apply {
            add(button(R.string.ui_coui_gallery_dialog, primary = true) { showPanel(Panel.DIALOG) })
            add(button(R.string.ui_reset, primary = false) {
                toggle.isChecked = true
                check.isChecked = false
                field.text?.clear()
            }, 8)
            add(text(string(R.string.ui_coui_gallery_button_spec), 13f, true), 8)
        })
    }

    private fun selection(group: LinearLayout) {
        val labels = listOf(R.string.ui_icons_light, R.string.ui_icons_dark, R.string.ui_auto_icons_auto).map(::string)
        val segments = FloatingNavigationPill(activity, labels, null, true, compactHeight = 36) { }
        group.add(padded().apply {
            add(text(string(R.string.ui_coui_gallery_segmented)))
            add(segments, 10)
        })
        divider(group)
        val modes = listOf(R.string.ui_auto_launcher_frosted, R.string.ui_auto_launcher_liquid).map(::string)
        var selected = 0
        val chosen = text(modes[selected], 14f, true)
        group.add(settingRow(string(R.string.ui_coui_gallery_popup),
            activity.getString(R.string.ui_coui_gallery_popup_spec, CouiGeometry.POPUP_RADIUS_DP),
            trailing = line().apply {
                addView(chosen)
                addView(chevron(), LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginStart = dp(4) })
            }) { anchor ->
            showPopup(anchor, modes.mapIndexed { index, title -> index to title }, selected) { index ->
                selected = index
                chosen.text = modes[index]
            }
        })
        divider(group)
        group.add(padded().apply {
            add(text(string(R.string.ui_coui_gallery_choice)))
            val descriptions = listOf(R.string.ui_mode_frosted_hint, R.string.ui_mode_kyant_hint)
            val cards = modes.mapIndexed { index, mode -> ModeChoiceCard(activity, mode, string(descriptions[index])) }
            cards.first().chosen = true
            cards.forEach { item ->
                item.setOnClickListener { pressed ->
                    pressed.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    cards.forEach { it.chosen = it === item }
                }
                add(item, 8)
            }
            add(text(string(R.string.ui_coui_gallery_choice_hint), 13f, true), 8)
        })
    }

    private fun sliders(group: LinearLayout) {
        val progress = LinearProgressIndicator(activity).apply {
            max = 100
            this.progress = 45
            trackThickness = dp(5)
            trackCornerRadius = dp(2)
            trackColor = raised
            setIndicatorColor(accent)
            contentDescription = string(R.string.ui_coui_gallery_progress)
        }
        group.add(slider(R.string.ui_coui_gallery_continuous, 45, 0, 100,
            activity.getString(R.string.ui_coui_gallery_slider_spec, CouiSlider.TRACK_HEIGHT_DP, CouiSlider.THUMB_RADIUS_DP)
        ) { progress.progress = it })
        group.add(padded().apply {
            add(text(string(R.string.ui_coui_gallery_progress), 13f, true))
            add(progress, 10, 8)
        })
        divider(group)
        group.add(slider(R.string.ui_coui_gallery_stepped, 50, 25, 100, string(R.string.ui_coui_gallery_step)) {})
        divider(group)
        val hsv = intArrayOf(210, 82, 95)
        val labels = listOf(R.string.ui_hue, R.string.ui_saturation, R.string.ui_brightness)
        val values = labels.map { text("", 14f, true) }
        val bands = labels.mapIndexed { index, label ->
            ColorBand(activity, index, compact = true, insetDp = 9f).apply { contentDescription = string(label) }
        }
        val swatch = View(activity).apply {
            background = roundBackground(accent, dp(14).toFloat())
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        fun updateBands() {
            (swatch.background as GradientDrawable).setColor(
                Color.HSVToColor(floatArrayOf(hsv[0].toFloat(), hsv[1] / 100f, hsv[2] / 100f)))
            for ((index, band) in bands.withIndex()) {
                band.setColor(hsv[0], hsv[1], hsv[2])
                values[index].text = if (index == 0) "${hsv[index]}°" else "${hsv[index]}%"
            }
        }
        group.add(padded().apply {
            add(swatch, bottom = 10, height = dp(32))
            for ((index, band) in bands.withIndex()) {
                add(valueLine(string(labels[index]), values[index]))
                add(band)
                band.onChange = { next, _ -> hsv[index] = next; updateBands() }
            }
            add(text(string(R.string.ui_coui_gallery_hsv_spec), 13f, true), 4)
        })
        updateBands()
    }

    private fun surfaces(group: LinearLayout) {
        val sample = CouiCardView(activity).apply {
            radius = dp(22).toFloat()
            cardElevation = 0f
            strokeWidth = 0
            setCardBackgroundColor(raised)
            ContinuousOutline.apply(this) { radius }
            addView(text(string(R.string.ui_coui_gallery_shape_sample), 15f).apply {
                gravity = Gravity.CENTER
                minimumHeight = dp(64)
            })
        }
        group.add(padded().apply { add(sample) })
        group.add(slider(R.string.ui_coui_gallery_corner, 22, 1, 32,
            string(R.string.ui_coui_gallery_corner_spec), suffix = " dp"
        ) { radius ->
            sample.radius = dp(radius).toFloat()
            sample.invalidateOutline()
        })
        divider(group)
        val scene = FrameLayout(activity)
        val sampleColors = intArrayOf(0xff446eac.toInt(), 0xff699d98.toInt(), 0xff877294.toInt())
        val backdrop = View(activity).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, sampleColors)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        scene.addView(backdrop, FrameLayout.LayoutParams(-1, -1))
        ContinuousOutline.apply(scene) { dp(18).toFloat() }
        val labels = listOf(R.string.ui_nav_home, R.string.ui_nav_module, R.string.ui_settings).map(::string)
        val icons = listOf(R.drawable.ic_nav_home, R.drawable.ic_nav_module, R.drawable.ic_settings)
        lateinit var pill: CouiFloatingNavigationBar
        pill = CouiFloatingNavigationBar(activity, labels, icons, source = { backdrop }) { pill.select(it) }
        scene.addView(pill, FrameLayout.LayoutParams(-1, dp(CouiFloatingNavigationBar.HEIGHT_DP), Gravity.CENTER).apply {
            marginStart = dp(12)
            marginEnd = dp(12)
        })
        group.add(padded().apply {
            add(text(string(R.string.ui_coui_gallery_navigation)))
            add(scene, 10, height = dp(104))
            add(text(string(R.string.ui_coui_gallery_glass_spec), 13f, true), 10)
        })
    }

    private fun overlays(group: LinearLayout) {
        val demos = listOf(
            R.string.ui_coui_gallery_dialog to Panel.DIALOG,
            R.string.ui_coui_gallery_loading to Panel.LOADING,
            R.string.ui_coui_gallery_sheet to Panel.SHEET
        )
        demos.forEachIndexed { index, (label, panel) ->
            if (index > 0) divider(group)
            group.add(settingRow(string(label), trailing = chevron().apply { rotation = -90f }) {
                showPanel(panel)
            })
        }
    }

    private fun tokens(group: LinearLayout) {
        val colors = listOf(
            R.string.ui_coui_gallery_color_page to resource(R.color.coui_surface),
            R.string.ui_coui_gallery_color_card to surface,
            R.string.ui_coui_gallery_color_raised to raised,
            R.string.ui_coui_gallery_color_primary to resource(R.color.coui_primary),
            R.string.ui_coui_gallery_color_readable to ink,
            R.string.ui_coui_gallery_color_muted to muted,
            R.string.ui_coui_gallery_color_divider to theme(M.attr.colorOutlineVariant),
            R.string.ui_coui_gallery_color_navigation to resource(R.color.coui_navigation),
            R.string.ui_coui_gallery_color_selection to resource(R.color.coui_accent_surface),
            R.string.ui_coui_gallery_color_on_primary to resource(R.color.coui_on_accent),
            R.string.ui_coui_gallery_color_accent to accent
        )
        colors.forEachIndexed { index, (label, color) ->
            if (index > 0) divider(group)
            val value = if (Color.alpha(color) == 255) "#%06X".format(Locale.ROOT, color and 0xffffff)
                else "#%08X".format(Locale.ROOT, color)
            val chip = View(activity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
                background = roundBackground(color, dp(8).toFloat()).apply {
                    setStroke(1, theme(M.attr.colorOutlineVariant))
                }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            group.add(settingRow(string(label), value, chip))
        }
        divider(group)
        group.add(padded().apply {
            add(text(string(R.string.ui_coui_gallery_type), 20f, bold = true))
            add(text(string(R.string.ui_coui_gallery_type_spec), 13f, true), 6)
            add(text(activity.getString(R.string.ui_coui_gallery_spacing_spec, CouiGeometry.PAGE_INSET_DP,
                CouiGeometry.GROUP_INSET_DP, CouiGeometry.CONTROL_HEIGHT_DP), 13f, true), 6)
        })
    }

    private enum class Panel { DIALOG, LOADING, SHEET }

    private fun showPanel(panel: Panel) {
        val title = when (panel) {
            Panel.DIALOG -> R.string.ui_coui_gallery_dialog
            Panel.LOADING -> R.string.ui_coui_gallery_loading
            Panel.SHEET -> R.string.ui_coui_gallery_sheet
        }
        CouiPanel(activity).show(bottom = panel == Panel.SHEET) { dialog ->
            column().apply {
                setPaddingRelative(dp(20), dp(20), dp(20), dp(16))
                add(text(string(title), 20f, bold = true).apply { isAccessibilityHeading = true })
                add(text(string(R.string.ui_coui_gallery_panel_spec), 13f, true), 8)
                if (panel == Panel.LOADING) {
                    val spinner = ProgressBar(activity).apply {
                        indeterminateTintList = ColorStateList.valueOf(accent)
                        contentDescription = string(R.string.ui_coui_gallery_loading)
                    }
                    addView(spinner, LinearLayout.LayoutParams(dp(32), dp(32)).apply {
                        topMargin = dp(16)
                        gravity = Gravity.CENTER_HORIZONTAL
                    })
                }
                add(button(R.string.ui_close, primary = true) { dialog.dismiss() }, 16)
            }
        }
    }

    private fun slider(@StringRes label: Int, initial: Int, step: Int, max: Int, detail: String,
        suffix: String = "%", onChange: (Int) -> Unit): View = padded().apply {
        val amount = text("$initial$suffix", 14f, true)
        val name = string(label)
        add(valueLine(name, amount))
        add(CouiSlider(activity, ink, raised).apply {
            valueFrom = 0f
            valueTo = max.toFloat()
            stepSize = step.toFloat()
            value = initial.toFloat()
            contentDescription = name
            onValueChanged = { next ->
                val value = next.roundToInt()
                amount.text = "$value$suffix"
                onChange(value)
            }
        })
        add(text(detail, 13f, true))
    }

    private fun group(body: LinearLayout, @StringRes label: Int, build: LinearLayout.() -> Unit) {
        body.add(text(string(label), 13f, true, true).apply {
            isAccessibilityHeading = true
            setPaddingRelative(dp(16), dp(4), dp(16), dp(8))
        })
        body.add(CouiCardView.group(activity, column().apply(build)), bottom = 12)
    }

    private fun settingRow(title: String, detail: String? = null, trailing: View? = null,
        action: ((View) -> Unit)? = null) = line().apply {
        minimumHeight = dp(52)
        setPaddingRelative(dp(16), dp(8), dp(16), dp(8))
        val labels = column().apply {
            add(text(title))
            if (detail != null) add(text(detail, 13f, true), 4)
        }
        addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
        if (trailing != null) addView(trailing)
        if (action != null) {
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(raised))
                addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
            }
            isFocusable = true
            setOnClickListener(action)
        }
    }

    private fun valueLine(label: String, value: View) = line().apply {
        addView(text(label), LinearLayout.LayoutParams(0, -2, 1f))
        addView(value)
    }

    private fun chevron() = AppCompatImageView(activity).apply {
        setImageResource(R.drawable.ic_expand_more)
        imageTintList = ColorStateList.valueOf(muted)
        layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun button(@StringRes label: Int, primary: Boolean, action: () -> Unit) =
        CouiActionButton(activity, if (primary) CouiActionButton.Emphasis.PRIMARY else CouiActionButton.Emphasis.SECONDARY).apply {
            setText(label)
            setOnClickListener { view ->
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                action()
            }
        }

    private fun roundBackground(color: Int, radius: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
    }

    private fun divider(group: LinearLayout) = group.addView(View(activity).apply {
        setBackgroundColor(theme(M.attr.colorOutlineVariant))
    }, LinearLayout.LayoutParams(-1, 1).apply { marginStart = dp(16); marginEnd = dp(16) })

    private fun text(value: String, size: Float = 16f, secondary: Boolean = false,
        bold: Boolean = false) = TextView(activity).apply {
        text = value
        textSize = size
        setTextColor(if (secondary) muted else ink)
        includeFontPadding = false
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun padded() = column().apply { setPaddingRelative(dp(16), dp(10), dp(16), dp(10)) }
    private fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private fun line() = CouiPressRow(activity).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun LinearLayout.add(view: View, top: Int = 0, bottom: Int = 0, height: Int = -2) {
        addView(view, LinearLayout.LayoutParams(-1, height).apply { topMargin = dp(top); bottomMargin = dp(bottom) })
    }

    private fun resource(id: Int) = ContextCompat.getColor(activity, id)
    private fun theme(attr: Int) = MaterialColors.getColor(activity, attr, Color.GRAY)
    private fun string(@StringRes id: Int) = activity.getString(id)
    private fun dp(value: Int) = (value * density).roundToInt()
}
