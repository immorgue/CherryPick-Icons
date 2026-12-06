package com.cosmod.launcherglass.ui

import android.content.Context
import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.Color
import kotlin.math.roundToInt

/** The catalog slider over a color-picker gradient. */
internal class ColorBand(context: Context, val component: Int, compact: Boolean = false,
    insetDp: Float = 20f, forceDark: Boolean = false, heightDp: Int = if (compact) 48 else 56
) : CouiSlider(context, heightDp = heightDp,
    insetDp = (insetDp - 8f).coerceAtLeast(4f), forceDark = forceDark) {
    var monochrome = false
        set(value) {
            if (field == value) return
            field = value
            updateGradient()
        }
    var onChange: ((Int, Boolean) -> Unit)? = null
    private var hue = 30
    private var saturation = 25
    private var brightness = 30

    init {
        valueTo = if (component == 0) 360f else 100f
        stepSize = 1f
        onValueChanged = { onChange?.invoke(it.roundToInt(), false) }
        onFinish = { onChange?.invoke(it.roundToInt(), true) }
        setColor(hue, saturation, brightness)
    }

    fun setColor(hue: Int, saturation: Int, brightness: Int) {
        val h=hue.coerceIn(0,360)
        val s=saturation.coerceIn(0,100)
        val b=brightness.coerceIn(0,100)
        val changed=gradient==null || when(component) {
            0 -> false
            1 -> h != this.hue || b != this.brightness
            else -> h != this.hue || s != this.saturation
        }
        this.hue=h
        this.saturation=s
        this.brightness=b
        value = when (component) { 0 -> this.hue; 1 -> this.saturation; else -> this.brightness }.toFloat()
        if(changed)updateGradient()
    }

    private fun updateGradient() {
        fun color(h: Float, s: Float, v: Float) = AndroidColor.HSVToColor(floatArrayOf(h, s, v))
        val colors = when (component) {
            0 -> List(7) { color(it * 60f, 1f, 1f) }
            1 -> listOf(color(hue.toFloat(), 0f, brightness / 100f), color(hue.toFloat(), 1f, brightness / 100f))
            else -> listOf(AndroidColor.BLACK, color(hue.toFloat(), saturation / 100f, 1f))
        }
        gradient = colors.map {
            if (!monochrome) Color(it)
            else {
                val gray = (.213f * AndroidColor.red(it) + .715f * AndroidColor.green(it) +
                    .072f * AndroidColor.blue(it)).roundToInt()
                Color(AndroidColor.rgb(gray, gray, gray))
            }
        }
    }
}
