package com.cosmod.launcherglass.ui

import com.cosmod.launcherglass.util.AutoIconStyle as Auto
import com.cosmod.launcherglass.util.CustomIconTone
import com.cosmod.launcherglass.util.IconColorTheme
import com.cosmod.launcherglass.util.MaterialMode
import com.cosmod.launcherglass.ui.SettingsProvider as Keys

/** Map old appearances from device preferences or presets onto the unified controls. */
internal object UnifiedIconSettings {
    private const val LEGACY_BLOOM = "glass_bloom_enabled"
    private const val LEGACY_CHRISTMAS_BLOOM = "christmas_bloom"
    private const val LEGACY_BLOOM_STRENGTH = "glass_bloom_strength"
    val legacyBloomDefaults = mapOf(LEGACY_BLOOM to false, LEGACY_CHRISTMAS_BLOOM to true, LEGACY_BLOOM_STRENGTH to 100)

    fun migrate(saved:Map<String,Any?>):Map<String,Any> = buildMap {
        if(saved[Auto.ENGINE]==0){
            fun number(key:String)=saved[key] as? Int ?: SettingsDefaults.integer(key)
            fun enabled(key:String)=saved[key] as? Boolean ?: SettingsDefaults.boolean(key)
            val manual=number(Keys.KEY_COLOR_MODE)==1
            val clear=number(Keys.KEY_ICON_APPEARANCE)==0
            val theme=number(Keys.KEY_ICON_COLOR_THEME).coerceIn(0,2)
            val dark=IconColorTheme.isDark(theme,saved[Keys.KEY_NATIVE_ICON_DARK] as? Boolean ?: false)
            val colors=Keys.colorKeys(dark)
            put(Auto.LOOK,when { !manual -> Auto.DEFAULT; clear -> Auto.CLEAR; else -> Auto.TINTED })
            put(Auto.THEME,theme)
            put(Auto.DEFAULT_THEME,theme)
            put(Auto.SOURCE,if(manual && !clear)1 else 0)
            if(manual && !clear){
                put(Auto.HUE,number(colors[0]))
                put(Auto.SATURATION,number(colors[1]))
                put(Auto.BRIGHTNESS,number(colors[2]))
            }
            if(manual && clear)put(Auto.CLEAR_COLOR_BRIGHTNESS,number(Keys.KEY_CLEAR_BRIGHTNESS).coerceIn(0,100))
            if(enabled(Keys.KEY_DEVELOPER_MODE))put(Auto.TRANSPARENCY,number(Keys.KEY_BLUR_TRANSPARENCY).coerceIn(0,100))
            val material=MaterialMode.normalize(number(Keys.KEY_BLUR_STYLE))
            put(Auto.MATERIAL,when(material) {
                MaterialMode.COLOR -> Auto.COLOR_ONLY
                MaterialMode.KYANT -> Auto.LIQUID
                MaterialMode.CHRISTMAS -> Auto.CHRISTMAS
                else -> Auto.FROSTED
            })
            put(Auto.BACKGROUND,enabled(Keys.KEY_BLUR_ENABLED))
            put(Auto.BLUR,enabled(Keys.KEY_BLUR_RADIUS_ENABLED))
            put(Auto.TONE,enabled(Keys.KEY_BLUR_TONE_ENABLED))
            put(Auto.LOCATIONS,enabled(Keys.KEY_BLUR_LOCATIONS_ENABLED))
            put(Auto.DRAWER,enabled(Keys.KEY_DRAWER_BLUR_ENABLED))
            put(Auto.FOLDER_ICONS,enabled(Keys.KEY_FOLDER_ICONS_BLUR_ENABLED))
            put(Auto.LOGO_COLOR,enabled(CustomIconTone.ENABLED))
            put(Auto.DETAILS,true)
            for((target,source) in listOf(
                Auto.BLUR_RADIUS to Keys.KEY_BLUR_RADIUS, Auto.BLUR_LIGHTENING to Keys.KEY_BLUR_LIGHTENING,
                Auto.OPACITY to Keys.KEY_BG_OPACITY, Auto.PLATE_SATURATION to Keys.KEY_BLUR_SATURATION,
                Auto.BACKDROP_VIBRANCY to Keys.KEY_BLUR_VIBRANCY, Auto.EDGE_WIDTH to Keys.KEY_KYANT_WIDTH,
                Auto.REFRACTION to Keys.KEY_KYANT_DISTORTION, Auto.EDGE_HIGHLIGHT to Keys.KEY_KYANT_HIGHLIGHT,
                Auto.DISPERSION to Keys.KEY_KYANT_DISPERSION, Auto.LENS_VIBRANCY to Keys.KEY_KYANT_VIBRANCY,
                Auto.CLEAR_PLATE_BRIGHTNESS to CustomIconTone.BACKDROP_BRIGHTNESS
            )) put(target,number(source).coerceIn(Auto.range(target)))
            put(Auto.ENGINE,Auto.DEFAULT_ENGINE)
        }else if(saved[Auto.LOOK]==Auto.DARK){
            put(Auto.LOOK,Auto.DEFAULT)
            put(Auto.DEFAULT_THEME,IconColorTheme.DARK)
        }
        if(saved[Auto.MATERIAL]==Auto.CHRISTMAS || saved.containsKey(Auto.CHRISTMAS_BLUR)){
            for((target,source) in listOf(Auto.CHRISTMAS_BLUR_RADIUS to Auto.BLUR_RADIUS,
                Auto.CHRISTMAS_BLUR_LIGHTENING to Auto.BLUR_LIGHTENING)){
                if(target !in saved)(saved[source] as? Int)?.let {put(target,it.coerceIn(Auto.range(target)))}
            }
        }
        val christmas=(get(Auto.MATERIAL) ?: saved[Auto.MATERIAL])==Auto.CHRISTMAS
        if(Auto.BLOOM_STRENGTH !in saved && (christmas || legacyBloomDefaults.keys.any(saved::containsKey))){
            val toggle=if(christmas)LEGACY_CHRISTMAS_BLOOM else LEGACY_BLOOM
            val enabled=saved[toggle] as? Boolean ?: christmas
            val strength=saved[LEGACY_BLOOM_STRENGTH] as? Int ?: 100
            put(Auto.BLOOM_STRENGTH,if(enabled)strength.coerceIn(Auto.range(Auto.BLOOM_STRENGTH)) else 0)
        }
    }
}
