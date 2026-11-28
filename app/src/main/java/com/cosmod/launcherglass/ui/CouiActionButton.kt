package com.cosmod.launcherglass.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.cosmod.launcherglass.R
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.R as M
import kotlin.math.roundToInt

internal class CouiActionButton(context: Context, emphasis: Emphasis = Emphasis.SECONDARY) :
    MaterialButton(context) {
    enum class Emphasis { PRIMARY, SECONDARY, DESTRUCTIVE }

    init {
        fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
        val accent = ContextCompat.getColor(context, R.color.ui_control_accent)
        val surface = MaterialColors.getColor(this, M.attr.colorSurfaceContainerHigh)
        val ink = when (emphasis) {
            Emphasis.PRIMARY -> Color.WHITE
            Emphasis.SECONDARY -> MaterialColors.getColor(this, M.attr.colorOnSurface)
            Emphasis.DESTRUCTIVE -> ContextCompat.getColor(context, R.color.coui_destructive)
        }
        val fill = if (emphasis == Emphasis.PRIMARY) accent else surface
        isAllCaps = false
        textSize = 16f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        includeFontPadding = false
        insetTop = 0
        insetBottom = 0
        strokeWidth = 0
        minimumHeight = dp(CouiGeometry.CONTROL_HEIGHT_DP)
        minHeight = minimumHeight
        cornerRadius = dp(999)
        setPaddingRelative(dp(16), dp(8), dp(16), dp(8))
        setTextColor(stateColors(
            disabled = ColorUtils.setAlphaComponent(ink, 100),
            checked = MaterialColors.getColor(this, M.attr.colorOnSurface),
            normal = ink
        ))
        backgroundTintList = stateColors(
            disabled = ColorUtils.setAlphaComponent(fill, 115),
            checked = ColorUtils.blendARGB(surface, MaterialColors.getColor(this, M.attr.colorOnSurface), .15f),
            normal = fill
        )
        iconTint = textColors
        rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, 32))
    }

    private fun stateColors(disabled: Int, checked: Int, normal: Int) = ColorStateList(
        arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_checked), intArrayOf()),
        intArrayOf(disabled, checked, normal)
    )
}
