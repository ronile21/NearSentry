package com.nearsentry.sentry

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * 0.1.0.43 - notifications, the alarm and "is it you?" screens, the widget and the tile are drawn by Android and not by
 * Flutter, so they follow the owner's language choice here. "system" follows the phone; anything else is one of
 * [FeatureHub.LANGUAGES]. A missing translation falls back to English through the normal resource rules.
 */
object NativeText {
    fun context(base: Context): Context {
        val code = SentryRepository(base.applicationContext).blob(FeatureHub.LANGUAGE_KEY)
        if (code == null || code == "system" || code !in FeatureHub.LANGUAGES) return base
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(code))
        return base.createConfigurationContext(configuration)
    }

    fun get(base: Context, id: Int, vararg args: Any): String = context(base).getString(id, *args)
}
