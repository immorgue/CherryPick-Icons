package com.cosmod.launcherglass.util

import android.graphics.Color
import android.os.Bundle
import com.cosmod.launcherglass.ui.SettingsProvider

internal object LogoColor {
    const val ENABLED = "developer_logo_color_enabled"
    const val HUE = "developer_logo_hue"
    const val SATURATION = "developer_logo_saturation"
    const val BRIGHTNESS = "developer_logo_brightness"
    val controls = listOf(HUE, SATURATION, BRIGHTNESS)

    fun read(settings: Bundle): Int? {
        if (!settings.getBoolean(SettingsProvider.KEY_DEVELOPER_MODE) || !settings.getBoolean(ENABLED)) return null
        return Color.HSVToColor(floatArrayOf(
            settings.getInt(HUE).coerceIn(0, 360).toFloat(),
            settings.getInt(SATURATION).coerceIn(0, 100) / 100f,
            settings.getInt(BRIGHTNESS, 100).coerceIn(0, 100) / 100f
        ))
    }
}
