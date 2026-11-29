package com.ounben.amaradio.utils

import android.content.Context
import android.content.res.Configuration
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

object LocaleUtils {
    private const val TAG = "LocaleUtils"

    fun applyLocale(languageCode: String) {
        try {
            val appLocales = if (languageCode == "system") {
                val systemLocales = android.content.res.Resources.getSystem().configuration.locales
                val systemLocale = if (!systemLocales.isEmpty) systemLocales[0] else Locale.getDefault()
                Locale.setDefault(systemLocale)
                LocaleListCompat.getEmptyLocaleList()
            } else {
                val tag = languageCode.replace("-r", "-")
                val locale = Locale.forLanguageTag(tag)
                Locale.setDefault(locale)
                LocaleListCompat.forLanguageTags(tag)
            }
            AppCompatDelegate.setApplicationLocales(appLocales)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to apply locale '$languageCode'", t)
        }
    }

    fun wrapContext(context: Context, languageCode: String): Context {
        if (languageCode == "system" || languageCode.isBlank()) return context

        return try {
            val tag = languageCode.replace("-r", "-")
            val locale = Locale.forLanguageTag(tag)
            Locale.setDefault(locale)
            val config = Configuration(context.resources.configuration)
            config.setLocale(locale)
            context.createConfigurationContext(config)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to wrap context for locale '$languageCode'", t)
            context
        }
    }

    fun getLatinHintLocales(): androidx.compose.ui.text.intl.LocaleList? {
        return try {
            val currentLocale = Locale.getDefault()
            val latinLangs = setOf(
                "en", "de", "fr", "es", "it", "pt", "nl", "sv", "nb", "da", "fi", "pl",
                "cs", "sk", "hu", "ro", "tr", "id", "ms", "vi", "sq", "hr", "sr", "sl", "et", "lv", "lt"
            )

            if (latinLangs.contains(currentLocale.language)) {
                null // Keep current (Western/Latin)
            } else {
                // Suggest English for non-Latin scripts (Arabic, Chinese, Russian, etc.)
                androidx.compose.ui.text.intl.LocaleList(androidx.compose.ui.text.intl.Locale("en"))
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to determine Latin hint locales", t)
            null
        }
    }
}
