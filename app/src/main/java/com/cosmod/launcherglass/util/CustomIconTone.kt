package com.cosmod.launcherglass.util

import android.graphics.Color
import android.os.Bundle

internal object CustomIconTone {
    const val ENABLED = "custom_icon_logo_color"
    const val HUE = "fg_color_hue"
    const val SATURATION = "fg_color_saturation"
    const val BRIGHTNESS = "fg_color_brightness"
    const val CLEAR_BRIGHTNESS = "clear_fg_brightness"
    const val BACKDROP_BRIGHTNESS = "clear_backdrop_brightness"
    val glyphKeys = listOf(HUE, SATURATION, BRIGHTNESS, CLEAR_BRIGHTNESS)

    fun glyphBrightnessKey(clear: Boolean): String = if (clear) CLEAR_BRIGHTNESS else BRIGHTNESS

    fun apply(palette: IconPalette, enabled: Boolean, number: (String) -> Int): IconPalette {
        if (!palette.custom) return palette
        val clear = palette.clear
        val base = if (clear && palette.autoLook<0) palette.copy(clearBackdropBrightness = number(BACKDROP_BRIGHTNESS).coerceIn(0, 100)) else palette
        if (!enabled) return base
        val hue = if (clear) 0 else number(HUE).coerceIn(0, 360)
        val saturation = if (clear) 0 else number(SATURATION).coerceIn(0, 100)
        val brightness = number(glyphBrightnessKey(clear)).coerceIn(0, 100)
        return base.copy(foreground = Color.HSVToColor(floatArrayOf(hue.toFloat(), saturation / 100f,
            brightness / 100f)), whiteGlyph = false)
    }

    fun apply(palette: IconPalette, settings: Bundle): IconPalette =
        apply(palette, settings.getBoolean(if(palette.autoLook>=0)AutoIconStyle.LOGO_COLOR else ENABLED)) { key ->
            settings.getInt(key, if (key == HUE || key == SATURATION) 0 else 100)
        }

    fun backdropScale(brightness: Int): Float = .12f + .88f * brightness.coerceIn(0, 100) / 100f
}
