package com.lyricnotify.app.data

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import java.util.Locale

object LocaleHelper {

    fun localizedContext(
        base: Context,
        language: AppLanguage = LyricPreferences.settings.value.language,
    ): Context {
        val locale = when (language) {
            AppLanguage.SYSTEM -> return base
            AppLanguage.PT -> Locale.forLanguageTag("pt-BR")
            AppLanguage.EN -> Locale.ENGLISH
        }
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }
}
