package com.cosmod.launcherglass.xposed

import com.cosmod.launcherglass.ui.SettingsDefaults
import com.cosmod.launcherglass.util.AutoIconStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetContentRulesTest {
    @Test fun widgetLensKeepsConfiguredRefractionAcrossWidgetKinds() {
        val optics = KyantOptics(50, 350, 0)
        val custom = KyantOptics(140, 450, 80, 100, 130)
        val icon = GlassStyle(true, 0, 0, 4, 33, null, kyant = optics, finish = GlassFinish())
        assertEquals(false, icon.widgetRefraction)
        for (kind in WidgetKind.entries) {
            val widget = WidgetGlassSettings.style(icon, kind, AutoIconStyle.TINTED, 40, 0, 0)
            assertEquals(true, widget.widgetRefraction)
            assertEquals(optics, widget.kyant)
            assertEquals(custom, WidgetGlassSettings.style(icon, kind, AutoIconStyle.TINTED, 40, 0, 0,
                kyantOverride=custom).kyant)
            val frosted=icon.copy(liquid=false,kyant=optics.forMode(com.cosmod.launcherglass.ui.SettingsProvider.BLUR_STYLE_FROSTED))
            assertEquals(frosted.kyant,WidgetGlassSettings.style(frosted,kind,AutoIconStyle.TINTED,40,0,0,
                kyantOverride=custom).kyant)
        }
        for (shortEdge in listOf(220f, 492f)) {
            val band = optics.band(shortEdge, widget = true)
            assertTrue(band in 0f..shortEdge*.10f)
            assertTrue(optics.amount(shortEdge, widget = true) in band*.39f..band*.52f)
            assertTrue(custom.copy(width=300).band(shortEdge,widget=true)<=shortEdge*.15f)
            assertEquals(0f, optics.copy(distortion = 0).amount(shortEdge, widget = true), 0f)
        }
    }

    @Test fun matchingWidgetPlatesIsOptionalAndUsesTheIconOpacity() {
        val icon = GlassStyle(false, 0, 0, 0, 33, null, finish = GlassFinish())
        for (look in listOf(-1, AutoIconStyle.CLEAR, AutoIconStyle.TINTED)) {
            for (kind in listOf(WidgetKind.PHOTO, WidgetKind.CLOCK, WidgetKind.WEATHER)) {
                assertEquals(33, WidgetGlassSettings.style(icon, kind, look, 71, 0, 0, true).opacity)
            }
        }
        assertEquals(0, WidgetGlassSettings.style(icon, WidgetKind.PHOTO, -1, 71, 0, 0).opacity)
        assertEquals(71, WidgetGlassSettings.style(icon, WidgetKind.CLOCK, -1, 71, 0, 0).opacity)
    }

    @Test fun clearAndTintedWidgetsFollowTheSelectedIconPlateAtDefaultOpacity() {
        for (kind in listOf(WidgetKind.CLOCK, WidgetKind.WEATHER)) {
            val center = SettingsDefaults.integer(requireNotNull(kind.opacityKey))
            for (look in listOf(AutoIconStyle.CLEAR, AutoIconStyle.TINTED)) {
                for (dark in listOf(false, true)) {
                    val icon = AutoIconStyle.opacity(look, dark)
                    assertEquals(icon, WidgetGlassSettings.opacity(icon, kind, look, center))
                    assertEquals(0, WidgetGlassSettings.opacity(icon, kind, look, 0))
                    assertEquals(100, WidgetGlassSettings.opacity(icon, kind, look, 100))
                }
            }
            assertEquals(37, WidgetGlassSettings.opacity(70, kind, -1, 37))
        }
    }

    @Test fun weatherClocksAndForecastsUseSeparateSettings() {
        assertEquals(WidgetKind.CLOCK, WidgetKind.fromName("Weather clock"))
        assertEquals(WidgetKind.WEATHER, WidgetKind.fromName("Current weather"))
        assertEquals(WidgetKind.WEATHER, WidgetKind.fromName("Прогноз погоды"))
        assertEquals(WidgetKind.WEATHER, WidgetKind.fromName("天气"))
        assertEquals(WidgetKind.OTHER, WidgetKind.fromName("Gallery"))
    }

    @Test fun typicalClockAndWeatherKeepTheirContent() {
        assertEquals(WidgetMaterial.GLASS, WidgetContentRules.material(false, false, true, false, false))
        assertEquals(WidgetMaterial.GLASS, WidgetContentRules.material(false, true, true, false, false))
    }

    @Test fun fullBleedPhotosWorkWithoutProviderOverrides() {
        assertEquals(WidgetMaterial.PHOTO, WidgetContentRules.material(false, true, false, false, true))
        assertEquals(WidgetMaterial.PHOTO, WidgetContentRules.material(true, false, true, false, false))
    }

    @Test fun leavesUnreplaceableBackgroundsAndSeparateSurfacesNative() {
        assertEquals(WidgetMaterial.NATIVE, WidgetContentRules.material(false, false, true, false, true))
        assertEquals(WidgetMaterial.NATIVE, WidgetContentRules.material(false, true, false, true, false))
    }

    @Test fun removesUniformDialBackingAndKeepsTicks() {
        val backing = 0xff282828.toInt()
        val tick = 0xffababab.toInt()
        val mixed = IntArray(80) { if (it < 64) backing else tick }
        assertEquals(backing, WidgetBitmapBackdrop.dominantColor(mixed))
        assertEquals(0, WidgetBitmapBackdrop.foreground(backing, backing))
        val detail = WidgetBitmapBackdrop.foreground(tick, backing)
        assertEquals(155, detail ushr 24)
        assertEquals(0xffffff, detail and 0xffffff)
        assertEquals(null, WidgetBitmapBackdrop.dominantColor(mixed.copyOfRange(54, 80)))
    }
}
