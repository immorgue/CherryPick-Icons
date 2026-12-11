package com.cosmod.launcherglass.ui

import android.app.LocaleConfig
import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.cosmod.launcherglass.R
import org.xmlpull.v1.XmlPullParser
import java.util.Locale

internal object UiLanguage {
    private const val LEGACY_KEY = "ui_language"

    fun selected(context: Context): Locale? =
        if (Build.VERSION.SDK_INT >= 33) context.getSystemService(LocaleManager::class.java).applicationLocales[0]
        else AppCompatDelegate.getApplicationLocales()[0]

    fun supported(context: Context): List<Locale> {
        if (Build.VERSION.SDK_INT >= 33) {
            LocaleConfig(context).supportedLocales?.let { locales ->
                return List(locales.size()) { locales[it] }
            }
        }
        // API 31–32 read the same list that Android exposes in per-app settings on API 33+.
        return context.resources.getXml(R.xml.locales_config).use { parser ->
            buildList {
                while (parser.next() != XmlPullParser.END_DOCUMENT) {
                    if (parser.eventType == XmlPullParser.START_TAG && parser.name == "locale") {
                        parser.getAttributeValue("http://schemas.android.com/apk/res/android", "name")
                            ?.let(Locale::forLanguageTag)?.let(::add)
                    }
                }
            }
        }
    }

    fun displayName(locale: Locale): String =
        locale.getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }

    fun choose(context: Context, locale: Locale?) {
        val tags = locale?.toLanguageTag().orEmpty()
        if (Build.VERSION.SDK_INT >= 33) {
            context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tags)
        } else {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tags))
        }
    }

    fun migrateLegacyChoice(context: Context) {
        val prefs = context.getSharedPreferences(SettingsProvider.PREFS_NAME, Context.MODE_PRIVATE)
        val legacy = prefs.getString(LEGACY_KEY, null) ?: return
        if (selected(context) == null && (legacy == "ru" || legacy == "en")) choose(context, Locale.forLanguageTag(legacy))
        prefs.edit().remove(LEGACY_KEY).apply()
    }
}
