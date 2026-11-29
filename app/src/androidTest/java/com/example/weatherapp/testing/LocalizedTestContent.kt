package com.example.weatherapp.testing

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.weatherapp.domain.model.AppLanguage
import com.example.weatherapp.ui.localization.AppLanguageScope
import com.example.weatherapp.ui.localization.localized

/**
 * Language handling for the instrumented tests.
 *
 * Every UI test has to say which language it describes: the default resources of the app are
 * English and only `values-de/` is German, so the language of the device the test happens to run on
 * decides nothing. Content is localized per test through [AppLanguageScope] and strings are read
 * from a localized copy of the app context, which keeps one test from influencing another and
 * avoids changing the locale of the whole process.
 */

/** Context of the app under test, resolved in [language]. */
fun testContext(language: AppLanguage): Context =
    InstrumentationRegistry.getInstrumentation().targetContext.localized(language)

/** A string as an installation in [language] shows it to the user. */
fun testString(language: AppLanguage, resource: Int): String = testContext(language).getString(resource)

/** The German text of [resource], which is what most existing UI tests assert. */
fun germanString(resource: Int): String = testString(AppLanguage.GERMAN, resource)

/** The English text of [resource], the default resource language. */
fun englishString(resource: Int): String = testString(AppLanguage.ENGLISH, resource)

/** Renders [content] in German: the language the dashboard, settings and widget tests describe. */
fun ComposeContentTestRule.setContentInGerman(content: @Composable () -> Unit) {
    setContent { AppLanguageScope(AppLanguage.GERMAN, content) }
}

/** Renders [content] in English, the language an installation without a German device starts in. */
fun ComposeContentTestRule.setContentInEnglish(content: @Composable () -> Unit) {
    setContent { AppLanguageScope(AppLanguage.ENGLISH, content) }
}
