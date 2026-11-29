package com.cosmod.launcherglass.util

/** Automatic appearance settings. */
object AutoIconStyle {
    const val ENGINE = "auto_icons_enabled"
    const val LOOK = "auto_icons_look"
    const val THEME = "auto_icons_theme"
    const val SOURCE = "auto_icons_tint_source"
    const val HUE = "auto_icons_hue"
    const val SATURATION = "auto_icons_saturation"
    const val BRIGHTNESS = "auto_icons_brightness"
    const val MATERIAL = "auto_icons_material"
    const val BLUR_RADIUS = "auto_icons_blur_radius"
    const val REFRACTION = "auto_icons_refraction"
    const val EDGE_WIDTH = "auto_icons_edge_width"
    const val EDGE_HIGHLIGHT = "auto_icons_edge_highlight"
    const val BLUR_LIGHTENING = "auto_icons_blur_lightening"
    const val BACKGROUND = "auto_icons_background_blur"
    const val BLUR = "auto_icons_blur_enabled"
    const val TONE = "auto_icons_blur_tone"
    const val LOCATIONS = "auto_icons_blur_locations"
    const val DRAWER = "auto_icons_drawer_blur"
    const val FOLDER_ICONS = "auto_icons_folder_icon_blur"
    const val DEFAULT = 0
    const val DARK = 1
    const val CLEAR = 2
    const val TINTED = 3
    const val FROSTED = 0
    const val LIQUID = 1
    const val COLOR_ONLY = 2
    const val DEFAULT_ENGINE = 1
    const val DEFAULT_LOOK = TINTED
    internal const val DEFAULT_EDGE_HIGHLIGHT = 24
    val defaults = mapOf(ENGINE to DEFAULT_ENGINE, LOOK to DEFAULT_LOOK, THEME to 0, SOURCE to 0,
        HUE to 220, SATURATION to 55, BRIGHTNESS to 86, MATERIAL to LIQUID,
        BLUR_RADIUS to 10, REFRACTION to 350, EDGE_WIDTH to 55, EDGE_HIGHLIGHT to DEFAULT_EDGE_HIGHLIGHT,
        BLUR_LIGHTENING to 50)
    val switches = mapOf(BACKGROUND to true, BLUR to true, TONE to true, LOCATIONS to true,
        DRAWER to true, FOLDER_ICONS to true)
    fun range(key: String): IntRange = when (key) {
        ENGINE, SOURCE -> 0..1
        LOOK -> 0..3
        THEME, MATERIAL -> 0..2
        HUE -> 0..360
        SATURATION, BRIGHTNESS, EDGE_WIDTH, BLUR_LIGHTENING -> 0..100
        BLUR_RADIUS -> 0..50
        EDGE_HIGHLIGHT -> 0..300
        REFRACTION -> 0..450
        else -> error("Unknown automatic appearance setting: $key")
    }
    fun value(settings: android.os.Bundle, key: String): Int =
        settings.getInt(key, defaults.getValue(key)).coerceIn(range(key))
    fun enabled(settings: android.os.Bundle, key: String): Boolean =
        settings.getBoolean(key,switches.getValue(key))
    fun blurRadius(settings: android.os.Bundle): Int =
        if(enabled(settings,BLUR))value(settings,BLUR_RADIUS) else 0
    fun blurBrightness(settings: android.os.Bundle): Int =
        if(enabled(settings,TONE))value(settings,BLUR_LIGHTENING) else 50
    internal fun materialMode(material:Int,hasLens:Boolean) = when {
        material==COLOR_ONLY -> MaterialMode.COLOR
        material==LIQUID && hasLens -> MaterialMode.KYANT
        else -> MaterialMode.FROSTED
    }
    // Wallpaper-relative automatic appearance, as requested; separate from system UI theme.
    fun dark(theme: Int, wallpaperLuminance: Float) = when (theme) {
        IconColorTheme.LIGHT -> false
        IconColorTheme.DARK -> true
        else -> wallpaperLuminance < .46f
    }
    fun opacity(look: Int, dark: Boolean): Int = when (look) {
        CLEAR -> if (dark) 36 else 20
        TINTED -> if (dark) 66 else 68
        DARK -> 70
        else -> 46
    }
}
