package com.cosmod.launcherglass.ui.kbe

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.cosmod.launcherglass.ui.MainActivity
import com.google.android.material.color.MaterialColors
import com.google.android.material.R as M
import io.github.suqi8.coui.kmp.theme.Colors
import io.github.suqi8.coui.kmp.theme.darkColorScheme
import io.github.suqi8.coui.kmp.theme.lightColorScheme

internal enum class SettingsPalette(val key: String) {
    CHERRYPICK("cherrypick"), SYSTEM("system"), COUI("coui");

    companion object {
        fun fromKey(key: String?): SettingsPalette = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

@Composable
internal fun rememberSettingsColorScheme(dark: Boolean = isSystemInDarkTheme()): Colors {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val palette = settingsActivity(context)?.settingsPaletteChoice ?: SettingsPalette.SYSTEM
    return remember(context, configuration, dark, palette) { settingsColorScheme(context, dark, palette) }
}

internal fun settingsColorScheme(context: Context, dark: Boolean, palette: SettingsPalette): Colors {
    val accent: Color
    val fill: Color
    val canvas: Color
    val card: Color
    when (palette) {
        SettingsPalette.CHERRYPICK -> {
            accent = if (dark) Color(0xfff2a5b9) else Color(0xff922744)
            fill = if (dark) Color(0xff963653) else Color(0xff922744)
            canvas = if (dark) Color(0xff1d1619) else Color(0xfff6eee3)
            card = if (dark) Color(0xff2c2025) else Color(0xfffffbf7)
        }
        SettingsPalette.SYSTEM -> {
            accent = Color(context.getColor(if (dark) android.R.color.system_accent1_300
                else android.R.color.system_accent1_600))
            fill = Color(context.getColor(android.R.color.system_accent1_700))
            val neutral = Color(context.getColor(if (dark) android.R.color.system_neutral1_900
                else android.R.color.system_neutral1_50))
            canvas = lerp(neutral, accent, if (dark) .035f else .025f)
            card = lerp(if (dark) Color(0xff262626) else Color.White, accent, if (dark) .075f else .02f)
        }
        SettingsPalette.COUI -> {
            fill = if (dark) Color(0xff1a8cff) else Color(0xff0080ff)
            accent = if (dark) fill else Color(0xff0067cd)
            canvas = if (dark) Color.Black else Color(0xfff0f1f3)
            card = if (dark) Color(0xff1c1c1e) else Color.White
        }
    }
    val elevated = lerp(card, accent, if (dark) .11f else .06f)
    val softAccent = accent.copy(alpha = if (dark) .22f else .12f)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = fill,
        onPrimary = Color.White,
        secondary = softAccent,
        link = accent,
        disable = accent.copy(alpha = .30f),
        containerTheme = fill,
        containerThemeHalftone = softAccent,
        textColorHighlight = softAccent,
        focus = softAccent,
        focusOutline = accent.copy(alpha = .46f),
        tips = accent,
        additional = accent,
        assist = accent,
        background = canvas,
        backgroundElevatedWithCard = canvas,
        backgroundElevated = card,
        surface = card,
        surfaceContainerHighest = card,
        card = card,
        cardPressed = elevated,
        backgroundTop = elevated,
        surfaceTop = elevated,
        bar = card,
        bottomBar = card,
        primaryText = accent,
        labelTheme = accent,
        primaryTextOnPopup = accent,
        backgroundWithCard = canvas,
        surfaceWithCard = canvas,
        cardBackground = card,
        labelPrimary = if (dark) Color(0xe6ffffff) else Color(0xe6000000),
        labelSecondary = if (dark) Color(0x8affffff) else Color(0x8a000000),
        divider = if (dark) Color(0x33ffffff) else Color(0x1f000000),
        secondaryButton = if (dark) Color(0xff333333) else Color(0xfff0f0f0),
        sliderBackground = if (dark) Color(0xff333333) else Color(0xffd6d6d6),
    )
}

private fun settingsActivity(context: Context): MainActivity? {
    var owner = context
    while (owner is ContextWrapper && owner !is MainActivity && owner.baseContext !== owner) owner = owner.baseContext
    return owner as? MainActivity
}

internal fun settingsViewColor(context: Context, attribute: Int, fallback: Int = android.graphics.Color.GRAY): Int {
    val scheme = settingsActivity(context)?.settingsPalette ?: return MaterialColors.getColor(context, attribute, fallback)
    val color = when (attribute) {
        M.attr.colorPrimary, M.attr.colorSecondary, M.attr.colorTertiary,
        M.attr.colorOnPrimaryContainer, M.attr.colorOnSecondaryContainer, M.attr.colorOnTertiaryContainer -> scheme.labelTheme
        M.attr.colorOnPrimary, M.attr.colorOnSecondary, M.attr.colorOnTertiary -> scheme.onPrimary
        M.attr.colorPrimaryContainer, M.attr.colorSecondaryContainer, M.attr.colorTertiaryContainer ->
            lerp(scheme.card, scheme.labelTheme, if (scheme.isDark) .22f else .12f)
        M.attr.colorSurface -> scheme.backgroundWithCard
        M.attr.colorSurfaceContainerLow, M.attr.colorSurfaceContainer -> scheme.card
        M.attr.colorSurfaceVariant, M.attr.colorSurfaceContainerHigh, M.attr.colorSurfaceContainerHighest -> scheme.surfaceTop
        M.attr.colorOnBackground, M.attr.colorOnSurface -> scheme.labelPrimary
        M.attr.colorOnSurfaceVariant -> scheme.labelSecondary
        M.attr.colorOutline, M.attr.colorOutlineVariant -> scheme.divider
        else -> return MaterialColors.getColor(context, attribute, fallback)
    }
    return color.toArgb()
}
