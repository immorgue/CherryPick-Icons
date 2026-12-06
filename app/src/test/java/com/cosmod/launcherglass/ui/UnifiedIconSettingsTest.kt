package com.cosmod.launcherglass.ui

import com.cosmod.launcherglass.ui.SettingsProvider as Keys
import com.cosmod.launcherglass.util.AutoIconStyle as Auto
import com.cosmod.launcherglass.util.IconColorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedIconSettingsTest {
    @Test fun migratesTheActiveCustomAppearanceAndKeepsItsControlsVisible() {
        val saved=mapOf(
            Auto.ENGINE to 0, Keys.KEY_COLOR_MODE to 1, Keys.KEY_ICON_APPEARANCE to 1,
            Keys.KEY_ICON_COLOR_THEME to IconColorTheme.DARK, Keys.KEY_DARK_HUE to 218,
            Keys.KEY_BLUR_STYLE to Keys.BLUR_STYLE_KYANT, Keys.KEY_KYANT_WIDTH to 155,
            Keys.KEY_BG_OPACITY to 27, Keys.KEY_DRAWER_BLUR_ENABLED to false
        )
        val migrated=UnifiedIconSettings.migrate(saved)
        assertEquals(1,migrated[Auto.ENGINE])
        assertEquals(Auto.TINTED,migrated[Auto.LOOK])
        assertEquals(1,migrated[Auto.SOURCE])
        assertEquals(218,migrated[Auto.HUE])
        assertEquals(Auto.LIQUID,migrated[Auto.MATERIAL])
        assertEquals(155,migrated[Auto.EDGE_WIDTH])
        assertEquals(27,migrated[Auto.OPACITY])
        assertEquals(false,migrated[Auto.DRAWER])
        assertEquals(true,migrated[Auto.DETAILS])
        assertTrue(UnifiedIconSettings.migrate(saved+migrated).isEmpty())
    }

    @Test fun oldDarkPresetBecomesDefaultWithItsOwnDarkTheme() {
        val migrated=UnifiedIconSettings.migrate(mapOf(Auto.LOOK to Auto.DARK,Auto.THEME to IconColorTheme.LIGHT))
        assertEquals(mapOf(Auto.LOOK to Auto.DEFAULT,Auto.DEFAULT_THEME to IconColorTheme.DARK),migrated)
        assertEquals(Auto.DEFAULT_THEME,Auto.themeKey(Auto.DEFAULT))
        assertEquals(Auto.THEME,Auto.themeKey(Auto.CLEAR))
        assertFalse(Auto.defaultDark(IconColorTheme.LIGHT,true))
        assertTrue(Auto.defaultDark(IconColorTheme.FOLLOW_SYSTEM,true))
        assertTrue(Auto.defaultDark(IconColorTheme.DARK,false))
    }
    @Test fun christmasKeepsOldBlurChoicesWithoutChangingTheSharedDefaults() {
        val old=mapOf(Auto.MATERIAL to Auto.CHRISTMAS,Auto.BLUR_RADIUS to 4,Auto.BLUR_LIGHTENING to 61)
        val migrated=UnifiedIconSettings.migrate(old)
        assertEquals(mapOf(Auto.CHRISTMAS_BLUR_RADIUS to 4,Auto.CHRISTMAS_BLUR_LIGHTENING to 61,
            Auto.BLOOM_STRENGTH to 100),migrated)
        assertTrue(UnifiedIconSettings.migrate(old+migrated).isEmpty())
        assertTrue(UnifiedIconSettings.migrate(old+(Auto.MATERIAL to Auto.LIQUID)).isEmpty())
        assertEquals(2,Auto.defaults[Auto.CHRISTMAS_BLUR_RADIUS])
        assertEquals(57,Auto.defaults[Auto.CHRISTMAS_BLUR_LIGHTENING])
        assertEquals(0,Auto.defaults[Auto.BLOOM_STRENGTH])
    }

    @Test fun bloomMigratesTheEffectiveStrengthOfTheActiveMaterial() {
        val old=mapOf("glass_bloom_enabled" to true,"christmas_bloom" to false,"glass_bloom_strength" to 64)
        assertEquals(mapOf(Auto.BLOOM_STRENGTH to 64),UnifiedIconSettings.migrate(old))
        assertEquals(mapOf(Auto.BLOOM_STRENGTH to 0),UnifiedIconSettings.migrate(old+(Auto.MATERIAL to Auto.CHRISTMAS)))
        assertTrue(UnifiedIconSettings.migrate(old+(Auto.BLOOM_STRENGTH to 17)).isEmpty())
    }
}
