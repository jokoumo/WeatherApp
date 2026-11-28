package com.example.weatherapp.domain.model

import java.util.Locale

/**
 * The two languages WetterPlus speaks.
 *
 * The enum is the app's own, closed set - a language is a *choice*, not an open-ended locale - and
 * every part of the application resolves its text through it: string resources through the Android
 * resource qualifier [languageTag], dates and numbers through [locale].
 *
 * [GERMAN] is the only language that maps to a non-default resource folder, because the default
 * `values/` folder is English and `values-de/` holds the German texts. That is what makes every
 * unsupported device language fall back to English automatically.
 */
enum class AppLanguage(
    /** BCP 47 subtag used for resources, for `locales_config.xml` and for the stored preference. */
    val languageTag: String,
    /** Locale used for every locale-sensitive formatting: dates, numbers, weekday and month names. */
    val locale: Locale,
) {
    GERMAN("de", Locale.GERMAN),
    ENGLISH("en", Locale.ENGLISH),
    ;

    companion object {

        /**
         * Reads a stored value. Only the language subtag matters, so a stored `de-DE` still means
         * German; anything blank, unknown or damaged reads as `null`, which the caller treats as
         * "never chosen yet" and answers with the initialization rule instead of a crash.
         */
        fun fromStoredValue(value: String?): AppLanguage? {
            val candidate = value?.trim()?.takeWhile { it != '-' && it != '_' } ?: return null
            return entries.firstOrNull { it.languageTag.equals(candidate, ignoreCase = true) }
        }

        /**
         * The language of [locale], judged by its language subtag only.
         *
         * `de-AT`, `de-CH` and a bare `de` are all German; `fr`, `pl` and `ja` are not one of the
         * two supported languages and answer `null` rather than pretending to be a third option.
         * Localized display names are never looked at, so a device that calls its language
         * "Deutsch" and one that calls it "German" are treated exactly the same.
         */
        fun forLocale(locale: Locale?): AppLanguage? = when (locale?.language) {
            null, "" -> null
            GERMAN.languageTag -> GERMAN
            ENGLISH.languageTag -> ENGLISH
            else -> null
        }

        /**
         * The language a first start of the app uses: German when the **primary** preferred language
         * of the device is German, English in every other case - including a device whose secondary
         * language is German, and including a device without any usable language at all.
         */
        fun initialForSystemLocale(primaryLocale: Locale?): AppLanguage =
            forLocale(primaryLocale) ?: ENGLISH
    }
}
