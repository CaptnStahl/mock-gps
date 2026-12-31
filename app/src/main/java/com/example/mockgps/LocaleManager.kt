package com.example.mockgps

import android.content.Context
import android.content.res.Configuration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Handles the in-app language preference (system / DE / EN).
 *
 * The default follows the system language; the user can override it with the
 * DE/EN switch in the UI. All UI and notification texts are read through
 * [localizedContext] so the change applies immediately without a restart.
 */
object LocaleManager {

    const val LANGUAGE_SYSTEM = "system"
    const val LANGUAGE_GERMAN = "de"
    const val LANGUAGE_ENGLISH = "en"

    private const val PREFS_NAME = "mock_gps_prefs"
    private const val KEY_LANGUAGE = "language"

    private val _language = MutableStateFlow(LANGUAGE_SYSTEM)
    val language: StateFlow<String> = _language.asStateFlow()

    fun initialize(context: Context) {
        val stored = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, LANGUAGE_SYSTEM)
            .orEmpty()
        _language.value = if (stored == LANGUAGE_SYSTEM) LANGUAGE_SYSTEM else stored
    }

    fun setLanguage(context: Context, language: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, language)
            .apply()
        _language.value = language
    }

    /** Toggles between German and English (based on the currently effective language). */
    fun toggle(context: Context) {
        val current = effectiveLanguage(context)
        val next = if (current == LANGUAGE_GERMAN) LANGUAGE_ENGLISH else LANGUAGE_GERMAN
        setLanguage(context, next)
    }

    /** Resolves "system" to the actual language tag currently in effect. */
    fun effectiveLanguage(context: Context): String {
        val stored = _language.value
        if (stored != LANGUAGE_SYSTEM) return stored

        val systemLanguage = runCatching {
            context.resources.configuration.locales[0].language
        }.getOrDefault(Locale.getDefault().language)

        return if (systemLanguage == LANGUAGE_GERMAN) LANGUAGE_GERMAN else LANGUAGE_ENGLISH
    }

    fun resolveLocale(language: String): Locale = when (language) {
        LANGUAGE_GERMAN -> Locale.GERMAN
        LANGUAGE_ENGLISH -> Locale.ENGLISH
        else -> Locale.getDefault()
    }

    /**
     * Returns a context whose resources use the selected language.
     * Falls back to the original context when the system language should be used.
     */
    fun localizedContext(context: Context): Context {
        val language = _language.value
        if (language == LANGUAGE_SYSTEM) return context

        val locale = resolveLocale(language)
        val config = Configuration(context.resources.configuration)
        @Suppress("DEPRECATION")
        config.locale = locale
        config.setLayoutDirection(locale)
        return context.createConfigurationContext(config)
    }
}
