package com.example.weatherapp.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

/**
 * Which language the app picks for a device and how a stored preference is read back.
 *
 * The rule under test is the one the app promises its users: the **primary** preferred language of
 * the device decides on the first start, German only when that language is German, English in every
 * other case. Nothing here looks at display names, so the outcome does not depend on the language
 * the test runner itself happens to speak.
 */
class AppLanguageTest {

    @Test
    fun `the app offers exactly two languages`() {
        assertEquals(listOf("de", "en"), AppLanguage.entries.map { AppLanguage -> AppLanguage.languageTag })
        assertEquals(Locale.GERMAN, AppLanguage.GERMAN.locale)
        assertEquals(Locale.ENGLISH, AppLanguage.ENGLISH.locale)
    }

    /** German is German whatever region the device claims, which is why no country subtag matters. */
    @Test
    fun `a german primary system language starts the app in german`() {
        listOf("de", "de-DE", "de-AT", "de-CH", "de-LI", "de-LU", "de-BE").forEach { tag ->
            assertEquals(tag, AppLanguage.GERMAN, AppLanguage.initialForSystemLocale(Locale.forLanguageTag(tag)))
        }
    }

    /**
     * Every other language, including the ones close to German and the ones with no resources at
     * all, starts the app in English. A device that lists German only as a secondary language is in
     * this group on purpose: the primary language is what the user reads first.
     */
    @Test
    fun `any other primary system language starts the app in english`() {
        listOf(
            "en-US", "en-GB", "en-AU", "en-IN", "fr-FR", "fr-CH", "es-ES", "it-IT", "nl-NL",
            "pl-PL", "pt-BR", "ja-JP", "tr-TR", "ru-RU", "uk-UA", "zh-CN",
        ).forEach { tag ->
            assertEquals(tag, AppLanguage.ENGLISH, AppLanguage.initialForSystemLocale(Locale.forLanguageTag(tag)))
        }
    }

    /** A device that reports nothing usable still gets a language instead of a crash. */
    @Test
    fun `a missing system language starts the app in english`() {
        assertEquals(AppLanguage.ENGLISH, AppLanguage.initialForSystemLocale(null))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.initialForSystemLocale(Locale.ROOT))
    }

    @Test
    fun `a locale is judged by its language and not by its region`() {
        assertEquals(AppLanguage.GERMAN, AppLanguage.forLocale(Locale.forLanguageTag("de-CH")))
        assertEquals(AppLanguage.GERMAN, AppLanguage.forLocale(Locale.GERMANY))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.forLocale(Locale.US))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.forLocale(Locale.UK))
        assertNull(AppLanguage.forLocale(Locale.FRENCH))
        assertNull(AppLanguage.forLocale(null))
        assertNull(AppLanguage.forLocale(Locale.ROOT))
    }

    /**
     * A stored value only has to name a language. A region the app never stored, an old value with a
     * country part, different capitalisation and surrounding spaces all read as the same choice, so
     * a preference is never lost because it was written in a slightly different shape.
     */
    @Test
    fun `stored values are read by their language subtag`() {
        listOf("de", "de-DE", "de-AT", "de_CH", "DE", " de ", "de-Latn-DE").forEach { value ->
            assertEquals(value, AppLanguage.GERMAN, AppLanguage.fromStoredValue(value))
        }
        listOf("en", "en-US", "en-GB", "EN", " en ").forEach { value ->
            assertEquals(value, AppLanguage.ENGLISH, AppLanguage.fromStoredValue(value))
        }
    }

    /**
     * Anything that is not one of the two languages reads as "no choice yet", which lets the
     * initialization rule answer instead of showing a language the app cannot speak.
     */
    @Test
    fun `unknown or damaged stored values read as no choice`() {
        listOf(null, "", "   ", "deutsch", "german", "d", "fr", "-", "_", "12").forEach { value ->
            assertNull("$value", AppLanguage.fromStoredValue(value))
        }
    }
}
