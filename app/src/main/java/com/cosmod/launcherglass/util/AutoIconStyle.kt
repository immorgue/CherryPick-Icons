package com.cosmod.launcherglass.util

/** Automatic appearance settings. */
object AutoIconStyle {
    const val ENGINE = "auto_icons_enabled"
    const val LOOK = "auto_icons_look"
    const val THEME = "auto_icons_theme"
    const val DEFAULT_THEME = "auto_icons_default_theme"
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
    const val OPACITY = "auto_icons_opacity"
    const val PLATE_SATURATION = "auto_icons_plate_saturation"
    const val BACKDROP_VIBRANCY = "auto_icons_backdrop_vibrancy"
    const val DISPERSION = "auto_icons_dispersion"
    const val LENS_VIBRANCY = "auto_icons_lens_vibrancy"
    const val TRANSPARENCY = "auto_icons_transparency"
    const val CLEAR_COLOR_BRIGHTNESS = "auto_icons_clear_color_brightness"
    const val CLEAR_PLATE_BRIGHTNESS = "auto_icons_clear_plate_brightness"
    const val LOGO_COLOR = "auto_icons_logo_color"
    const val DETAILS = "auto_icons_details"
    const val ICON_SNOW = "icon_weather_snow"
    const val CHRISTMAS_BLUR = "christmas_blur"
    const val CHRISTMAS_BLUR_RADIUS = "christmas_blur_radius"
    const val CHRISTMAS_BLUR_LIGHTENING = "christmas_blur_lightening"
    const val CHRISTMAS_FROST = "christmas_frost"
    const val CHRISTMAS_CRACKS = "christmas_cracks"
    const val CHRISTMAS_CRACK_TRANSPARENCY = "christmas_crack_transparency"
    const val CHRISTMAS_RIM = "christmas_rim"
    const val CHRISTMAS_REFRACTION = "christmas_refraction"
    const val CHRISTMAS_FROST_AMOUNT = "christmas_frost_amount"
    const val CHRISTMAS_RIM_AMOUNT = "christmas_rim_amount"
    const val BLOOM_STRENGTH = "glass_bloom_intensity"
    const val BLOOM_SPREAD = "glass_bloom_spread"
    const val BLOOM_LAYER = "glass_bloom_layer"
    const val BLOOM_WALLPAPER = 0
    const val BLOOM_SHADER = 1
    const val BLOOM_BOTH = 2
    const val CHRISTMAS_HUE = "christmas_hue"
    const val CHRISTMAS_SATURATION = "christmas_saturation"
    const val CHRISTMAS_BRIGHTNESS = "christmas_brightness"
    const val CHRISTMAS_SEED = "christmas_seed"
    const val BACKGROUND = "auto_icons_background_blur"
    const val BLUR = "auto_icons_blur_enabled"
    const val TONE = "auto_icons_blur_tone"
    const val LOCATIONS = "auto_icons_blur_locations"
    const val DRAWER = "auto_icons_drawer_blur"
    const val DRAWER_STYLING = "auto_icons_drawer_styling"
    const val FOLDER_ICONS = "auto_icons_folder_icon_blur"
    const val DEFAULT = 0
    const val DARK = 1
    const val CLEAR = 2
    const val TINTED = 3
    const val OFF = 4
    const val FROSTED = 0
    const val LIQUID = 1
    const val COLOR_ONLY = 2
    const val CHRISTMAS = 3
    const val DEFAULT_ENGINE = 1
    const val DEFAULT_LOOK = TINTED
    internal const val DEFAULT_EDGE_HIGHLIGHT = 24
    val defaults = mapOf(ENGINE to DEFAULT_ENGINE, LOOK to DEFAULT_LOOK, THEME to 0, DEFAULT_THEME to 0, SOURCE to 0,
        HUE to 220, SATURATION to 55, BRIGHTNESS to 86, MATERIAL to LIQUID,
        BLUR_RADIUS to 10, REFRACTION to 350, EDGE_WIDTH to 55, EDGE_HIGHLIGHT to DEFAULT_EDGE_HIGHLIGHT,
        BLUR_LIGHTENING to 50, OPACITY to -1, PLATE_SATURATION to 100, BACKDROP_VIBRANCY to 100,
        DISPERSION to 15, LENS_VIBRANCY to 100, TRANSPARENCY to 15,
        CLEAR_PLATE_BRIGHTNESS to 100, CLEAR_COLOR_BRIGHTNESS to -1,
        CHRISTMAS_FROST to 29, CHRISTMAS_CRACKS to 100, CHRISTMAS_CRACK_TRANSPARENCY to 59, CHRISTMAS_RIM to 21, CHRISTMAS_REFRACTION to 99,
        CHRISTMAS_FROST_AMOUNT to 90, CHRISTMAS_RIM_AMOUNT to 77, CHRISTMAS_HUE to 199,
        CHRISTMAS_SATURATION to 32, CHRISTMAS_BRIGHTNESS to 96, CHRISTMAS_SEED to 0,
        CHRISTMAS_BLUR_RADIUS to 2, CHRISTMAS_BLUR_LIGHTENING to 57, BLOOM_STRENGTH to 0, BLOOM_SPREAD to 50, BLOOM_LAYER to BLOOM_BOTH)
    val switches = mapOf(BACKGROUND to true, BLUR to true, TONE to true, LOCATIONS to true,
        DRAWER to true, DRAWER_STYLING to true, FOLDER_ICONS to true, LOGO_COLOR to false, CHRISTMAS_BLUR to true, ICON_SNOW to false)
    fun range(key: String): IntRange = when (key) {
        ENGINE, SOURCE -> 0..1
        LOOK -> DEFAULT..OFF
        THEME, DEFAULT_THEME -> 0..2
        MATERIAL -> 0..CHRISTMAS
        BLOOM_LAYER -> BLOOM_WALLPAPER..BLOOM_BOTH
        HUE, CHRISTMAS_HUE -> 0..360
        CHRISTMAS_SEED -> 0..Int.MAX_VALUE
        SATURATION, BRIGHTNESS, BLUR_LIGHTENING, CLEAR_PLATE_BRIGHTNESS, TRANSPARENCY,
        CHRISTMAS_FROST, CHRISTMAS_CRACKS, CHRISTMAS_CRACK_TRANSPARENCY, CHRISTMAS_RIM, CHRISTMAS_REFRACTION,
        CHRISTMAS_FROST_AMOUNT, CHRISTMAS_RIM_AMOUNT, CHRISTMAS_SATURATION, CHRISTMAS_BRIGHTNESS, CHRISTMAS_BLUR_LIGHTENING, BLOOM_STRENGTH, BLOOM_SPREAD -> 0..100
        OPACITY, CLEAR_COLOR_BRIGHTNESS -> -1..100
        PLATE_SATURATION, BACKDROP_VIBRANCY -> 0..200
        BLUR_RADIUS, CHRISTMAS_BLUR_RADIUS -> 0..50
        EDGE_HIGHLIGHT, EDGE_WIDTH, DISPERSION -> 0..300
        LENS_VIBRANCY -> 0..400
        REFRACTION -> 0..450
        else -> error("Unknown automatic appearance setting: $key")
    }
    fun value(settings: android.os.Bundle, key: String): Int =
        settings.getInt(key, defaults.getValue(key)).coerceIn(range(key))
    fun enabled(settings: android.os.Bundle, key: String): Boolean =
        settings.getBoolean(key,switches.getValue(key))
    internal fun effectiveBloom(strength: Int,spread: Int): Int = if(spread>0)strength else 0
    internal fun bloomStrength(settings: android.os.Bundle): Int =
        effectiveBloom(value(settings,BLOOM_STRENGTH),value(settings,BLOOM_SPREAD))
    internal fun christmasBlurLightening(settings: android.os.Bundle): Int =
        if(enabled(settings,TONE))value(settings,CHRISTMAS_BLUR_LIGHTENING)else 50
    fun blurRadius(settings: android.os.Bundle): Int =
        if(enabled(settings,BLUR))value(settings,BLUR_RADIUS) else 0
    fun blurBrightness(settings: android.os.Bundle): Int =
        if(enabled(settings,TONE))value(settings,BLUR_LIGHTENING) else 50
    internal fun plateSaturation(settings: android.os.Bundle): Int =
        if(enabled(settings,TONE))value(settings,PLATE_SATURATION) else 100
    internal fun backdropVibrancy(settings: android.os.Bundle): Int =
        if(enabled(settings,TONE))value(settings,BACKDROP_VIBRANCY) else 100
    internal fun opacity(settings: android.os.Bundle, look: Int, dark: Boolean): Int =
        value(settings,OPACITY).takeIf { enabled(settings,TONE) && it>=0 } ?: opacity(look,dark)
    internal fun visibleLook(look:Int):Int = when(look) {
        DARK -> DEFAULT
        OFF -> OFF
        else -> look.coerceIn(DEFAULT,TINTED)
    }
    internal fun themeKey(look:Int):String = when(visibleLook(look)) {
        DEFAULT,OFF -> DEFAULT_THEME
        else -> THEME
    }
    internal fun defaultDark(theme:Int,nativeDark:Boolean):Boolean =
        IconColorTheme.isDark(theme,nativeDark)
    internal fun materialMode(material:Int,hasLens:Boolean) = when {
        material==COLOR_ONLY -> MaterialMode.COLOR
        material==CHRISTMAS && hasLens -> MaterialMode.CHRISTMAS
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
