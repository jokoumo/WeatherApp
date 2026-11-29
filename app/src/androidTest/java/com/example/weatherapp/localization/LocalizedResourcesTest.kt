package com.example.weatherapp.localization

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.weatherapp.R
import com.example.weatherapp.domain.model.AppLanguage
import com.example.weatherapp.testing.testContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Completeness of the two resource languages.
 *
 * The default resources are English and `values-de/` is German, so every text the application can
 * show has to exist twice: a missing German text would silently fall back to English in the middle
 * of an otherwise German screen, which is exactly the failure a partial translation produces. These
 * tests read the whole `R.string` and `R.array` inventory through the two localized contexts, so a
 * new string cannot pass unnoticed - it has to be present in both languages, and it has to actually
 * be translated unless it is on the short list of texts that are the same in both.
 */
@RunWith(AndroidJUnit4::class)
class LocalizedResourcesTest {

    private val german get() = testContext(AppLanguage.GERMAN)
    private val english get() = testContext(AppLanguage.ENGLISH)

    /**
     * Texts that read identically in both languages: the application name, names and licences that
     * are proper nouns, a handful of words that are spelled the same in German and English, and one
     * content description that only combines placeholders. Anything else that turns out identical is
     * an untranslated string and makes the test fail.
     */
    private val identicalInBothLanguages = setOf(
        "app_name",
        "detail_wind",
        "day_card_details_hint",
        "content_description_day_period",
        "language_german",
        "language_english",
        "about_version_label",
        "about_build_label",
        "licence_open_meteo_name",
        "licence_geonames_name",
        "licence_libraries_name",
        "licence_protobuf_name",
        "widget_tile_today_range",
    )

    /** Every field of an `R` inner class: name to resource id. */
    private fun inventory(inner: Class<*>): List<Pair<String, Int>> =
        inner.fields
            .filter { field -> field.type == Int::class.javaPrimitiveType }
            .map { field -> field.name to field.getInt(null) }
            .sortedBy { (name, _) -> name }

    @Test
    fun everyStringExistsWithTextInGermanAndInEnglish() {
        val names = inventory(R.string::class.java)
        assertTrue("the string inventory is not empty", names.size > 100)

        val missing = mutableListOf<String>()
        names.forEach { (name, id) ->
            if (german.getString(id).isBlank()) missing += "german/$name"
            if (english.getString(id).isBlank()) missing += "english/$name"
        }

        assertTrue("strings without text: $missing", missing.isEmpty())
    }

    /**
     * A string that is word-for-word the same in both languages is untranslated, unless it is a name
     * or a word both languages share - which is what the documented list is for.
     */
    @Test
    fun everyStringIsTranslatedUnlessItIsDocumentedAsShared() {
        val identical = inventory(R.string::class.java)
            .filter { (name, id) ->
                val text = german.getString(id)
                text == english.getString(id) && !name.startsWith("widget_preview_")
            }
            .map { (name, _) -> name }

        val untranslated = identical.filter { it !in identicalInBothLanguages }
        assertTrue("strings without a translation: $untranslated", untranslated.isEmpty())
        assertTrue(
            "the documented shared texts are still shared: $identicalInBothLanguages",
            identical.toSet().containsAll(identicalInBothLanguages),
        )
    }

    /**
     * The names of the widget previews are sample content shown by the widget picker, and they
     * deliberately look like real widget content: an English picker reads "Nov 28" and "1.2 mm", a
     * German one "28.11." and "1,2 mm". Pure numbers may stay identical, the words and formats may
     * not - otherwise a German user browsing the picker would see English samples.
     */
    @Test
    fun theWidgetPreviewSamplesShowTheFormatOfTheirLanguage() {
        val previews = inventory(R.string::class.java).filter { (name, _) -> name.startsWith("widget_preview_") }
        assertTrue("there are preview samples to check", previews.size > 20)

        val localizable = listOf(
            R.string.widget_preview_partly_cloudy,
            R.string.widget_preview_rain,
            R.string.widget_preview_overcast,
            R.string.widget_preview_updated,
            R.string.widget_preview_morning_time,
            R.string.widget_preview_evening_precipitation,
            R.string.widget_preview_today_date,
            R.string.widget_preview_tomorrow_date,
            R.string.widget_preview_day_after_date,
        )
        val identical = localizable.filter { id -> german.getString(id) == english.getString(id) }
        assertTrue("preview samples that were not localized: $identical", identical.isEmpty())

        assertEquals("Nov 28", english.getString(R.string.widget_preview_today_date))
        assertEquals("28.11.", german.getString(R.string.widget_preview_today_date))
        assertEquals("65 % · 1.2 mm", english.getString(R.string.widget_preview_evening_precipitation))
        assertEquals("65 % · 1,2 mm", german.getString(R.string.widget_preview_evening_precipitation))
    }

    /** Every string array exists in both languages with the same number of items. */
    @Test
    fun everyStringArrayHasTheSameItemsInBothLanguages() {
        inventory(R.array::class.java).forEach { (name, id) ->
            val germanItems = german.resources.getStringArray(id)
            val englishItems = english.resources.getStringArray(id)
            assertEquals("$name: same number of items in both languages", englishItems.size, germanItems.size)
            assertTrue(
                "$name: no empty item",
                germanItems.none { it.isBlank() } && englishItems.none { it.isBlank() },
            )
        }
    }

    /**
     * The localized contexts the tests read their strings from really do resolve the language they
     * claim, which is the mechanism the app itself uses for its screens and widgets.
     */
    @Test
    fun theLocalizedContextsResolveTheirOwnLanguage() {
        assertEquals("de", german.resources.configuration.locales[0].language)
        assertEquals("en", english.resources.configuration.locales[0].language)
    }

    /** The application is called WetterPlus in both languages: the name is never translated. */
    @Test
    fun theApplicationNameIsWetterPlusInBothLanguages() {
        assertEquals("WetterPlus", german.getString(R.string.app_name))
        assertEquals("WetterPlus", english.getString(R.string.app_name))
    }

    /**
     * The two language names are shown in their own language, so the list is readable in any
     * language the app currently speaks.
     */
    @Test
    fun theLanguageNamesAreNativeNamesInBothLanguages() {
        listOf(AppLanguage.GERMAN, AppLanguage.ENGLISH).forEach { language ->
            val context = testContext(language)
            assertEquals("Deutsch", context.getString(R.string.language_german))
            assertEquals("English", context.getString(R.string.language_english))
        }
    }
}
