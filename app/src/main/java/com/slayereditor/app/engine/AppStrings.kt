package com.slayereditor.app.engine

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import java.util.Locale

/**
 * Resolves string resources in the app's chosen language ("system", "pt-rBR", ...),
 * not the Application context's locale, which does not follow the in-app
 * language switch on older Android versions.
 */
class AppStrings(private val context: Context, private val appLanguage: () -> String) {
    private var cachedLanguage: String? = null
    private var cachedContext: Context = context

    fun get(@StringRes id: Int, vararg args: Any): String = localizedContext().getString(id, *args)

    fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String =
        localizedContext().resources.getQuantityString(id, count, *args)

    // Language splits are disabled in app/build.gradle (bundle.language.enableSplit),
    // so every language ships with the app; this lint version doesn't see that.
    @android.annotation.SuppressLint("AppBundleLocaleChanges")
    @Synchronized
    private fun localizedContext(): Context {
        val lang = appLanguage()
        if (lang != cachedLanguage) {
            cachedContext = if (lang == "system") context else {
                val config = Configuration(context.resources.configuration)
                config.setLocale(Locale.forLanguageTag(lang.replace("-r", "-")))
                context.createConfigurationContext(config)
            }
            cachedLanguage = lang
        }
        return cachedContext
    }
}
