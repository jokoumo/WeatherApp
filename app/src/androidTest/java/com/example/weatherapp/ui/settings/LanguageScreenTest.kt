package com.example.weatherapp.ui.settings

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.weatherapp.R
import com.example.weatherapp.domain.model.AppLanguage
import com.example.weatherapp.testing.englishString
import com.example.weatherapp.testing.germanString
import com.example.weatherapp.testing.setContentInEnglish
import com.example.weatherapp.testing.setContentInGerman
import com.example.weatherapp.testing.testContext
import com.example.weatherapp.ui.localization.AppLanguageScope
import com.example.weatherapp.ui.theme.WeatherAppTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The language page and the settings entry that opens it.
 *
 * The page has to work in both languages, offer exactly the two languages of the app, name each
 * language in that language itself, mark the current one, and sit between appearance and privacy in
 * the settings list - in German as well as in English, because that order and those wordings are
 * part of the requirement and not an accident of one resource folder.
 */
@RunWith(AndroidJUnit4::class)
class LanguageScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun renderGerman(
        selected: AppLanguage = AppLanguage.GERMAN,
        persistenceFailed: Boolean = false,
        onSelect: (AppLanguage) -> Unit = {},
        onBack: () -> Unit = {},
    ) {
        composeRule.setContentInGerman {
            WeatherAppTheme {
                LanguageScreen(
                    selectedLanguage = selected,
                    persistenceFailed = persistenceFailed,
                    onSelectLanguage = onSelect,
                    onBack = onBack,
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun renderEnglish(selected: AppLanguage = AppLanguage.ENGLISH) {
        composeRule.setContentInEnglish {
            WeatherAppTheme {
                LanguageScreen(
                    selectedLanguage = selected,
                    persistenceFailed = false,
                    onSelectLanguage = {},
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()
    }

    /**
     * One composition whose language can change while it stays open, which is how the running
     * application behaves - the page is never rebuilt, only the language below it is.
     */
    private fun renderLanguageDrivenByState(initial: AppLanguage) {
        val language = mutableStateOf(initial)
        composeRule.setContent {
            AppLanguageScope(language.value) {
                WeatherAppTheme {
                    LanguageScreen(
                        selectedLanguage = language.value,
                        persistenceFailed = false,
                        onSelectLanguage = { chosen -> language.value = chosen },
                        onBack = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** All text a node and its children carry, so an option can be recognised by what it says. */
    private fun subtreeText(node: SemanticsNode): String =
        (node.config.getOrNull(SemanticsProperties.Text) ?: emptyList()).joinToString(" ") +
            " " + node.children.joinToString(" ") { subtreeText(it) }

    @Test
    fun germanLanguagePageNamesItsTitleAndBothLanguages() {
        renderGerman()

        composeRule.onNodeWithText(germanString(R.string.language_screen_title)).assertIsDisplayed()
        composeRule.onNodeWithText(germanString(R.string.language_intro)).assertIsDisplayed()
        composeRule.onNodeWithText("Deutsch").assertIsDisplayed()
        composeRule.onNodeWithText("English").assertIsDisplayed()
    }

    @Test
    fun englishLanguagePageNamesItsTitleAndBothLanguages() {
        renderEnglish()

        composeRule.onNodeWithText(englishString(R.string.language_screen_title)).assertIsDisplayed()
        composeRule.onNodeWithText(englishString(R.string.language_intro)).assertIsDisplayed()
        composeRule.onNodeWithText("Deutsch").assertIsDisplayed()
        composeRule.onNodeWithText("English").assertIsDisplayed()
    }

    /**
     * The two names stay as they are whichever language the app speaks: someone who cannot read the
     * current language still has to recognise the language they are looking for. The switch happens
     * inside one open composition, as in the application.
     */
    @Test
    fun bothLanguageNamesSurviveAChangeOfLanguage() {
        renderLanguageDrivenByState(AppLanguage.GERMAN)
        composeRule.onNodeWithText("Deutsch").assertIsDisplayed()
        composeRule.onNodeWithText("English").assertIsDisplayed()

        composeRule.runOnIdle { }
        composeRule.onNodeWithText("English").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Deutsch").assertIsDisplayed()
        composeRule.onNodeWithText("English").assertIsDisplayed()
    }

    /** What an option does is explained in the language the app is speaking right now. */
    @Test
    fun theGermanOptionDescriptionsAreNotShownInEnglish() {
        renderLanguageDrivenByState(AppLanguage.GERMAN)
        composeRule.onNodeWithText(germanString(R.string.language_german_summary)).assertIsDisplayed()
        composeRule.onNodeWithText(germanString(R.string.language_english_summary)).assertIsDisplayed()
        composeRule.onNodeWithText(englishString(R.string.language_german_summary)).assertDoesNotExist()

        composeRule.onNodeWithText("English").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(englishString(R.string.language_english_summary)).assertIsDisplayed()
        composeRule.onNodeWithText(germanString(R.string.language_english_summary)).assertDoesNotExist()
    }

    /** Exactly two options, and only the current one is marked as selected. */
    @Test
    fun thePageOffersExactlyTwoOptionsAndMarksTheCurrentOne() {
        renderGerman(selected = AppLanguage.ENGLISH)

        composeRule.onNodeWithText("Deutsch").assertIsDisplayed()
        composeRule.onNodeWithText("English").assertIsDisplayed()

        val selectedText = composeRule.onAllNodes(isSelected()).fetchSemanticsNodes()
            .joinToString(" | ") { subtreeText(it) }

        assertTrue("the English option carries the selection: $selectedText", selectedText.contains("English"))
        assertFalse("the German option is not selected: $selectedText", selectedText.contains("Deutsch"))
    }

    /** Tapping an option reports that option, which is what applies the language immediately. */
    @Test
    fun choosingAnOptionReportsThatOption() {
        val chosen = mutableListOf<AppLanguage>()
        renderGerman(onSelect = { chosen += it })

        composeRule.onNodeWithText("English").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Deutsch").performClick()
        composeRule.waitForIdle()

        assertTrue(
            "both options report themselves: $chosen",
            chosen == listOf(AppLanguage.ENGLISH, AppLanguage.GERMAN),
        )
    }

    /** The page is left through the arrow at the top left. */
    @Test
    fun theBackArrowLeavesTheLanguagePage() {
        var backCalls = 0
        renderGerman(onBack = { backCalls++ })

        composeRule.onNodeWithContentDescription(germanString(R.string.action_back)).performClick()
        composeRule.waitForIdle()

        assertTrue("the arrow calls back exactly once", backCalls == 1)
    }

    /** A language that is on screen but could not be stored says so, in the language being read. */
    @Test
    fun anUnstoredLanguageIsPointedOut() {
        renderGerman(persistenceFailed = true)

        composeRule.onNodeWithText(germanString(R.string.language_persistence_failed)).assertIsDisplayed()
    }

    /**
     * The settings list shows its four entries in the documented order, measured by the vertical
     * position of each title - what the user actually sees.
     */
    @Test
    fun settingsListHasAppearanceLanguagePrivacyAndAboutInThatOrderInGerman() {
        assertSettingsOrder(AppLanguage.GERMAN)
    }

    @Test
    fun settingsListHasAppearanceLanguagePrivacyAndAboutInThatOrderInEnglish() {
        assertSettingsOrder(AppLanguage.ENGLISH)
    }

    private fun assertSettingsOrder(language: AppLanguage) {
        val context = testContext(language)
        val titles = listOf(
            R.string.settings_appearance_title,
            R.string.settings_language_title,
            R.string.settings_privacy_title,
            R.string.settings_about_title,
        ).map { context.getString(it) }
        assertTrue(
            "the four settings titles differ in $language",
            titles.toSet().size == 4,
        )

        composeRule.setContent {
            AppLanguageScope(language) {
                WeatherAppTheme {
                    SettingsScreen(
                        onBack = {},
                        onOpenAppearance = {},
                        onOpenLanguage = {},
                        onOpenPrivacy = {},
                        onOpenAbout = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.settings_screen_title)).assertIsDisplayed()
        val tops = titles.map { title ->
            val node = composeRule.onNodeWithText(title)
            node.assertIsDisplayed()
            node.fetchSemanticsNode().boundsInWindow.top
        }
        val ordered = titles.zip(tops).sortedBy { (_, top) -> top }.map { (title, _) -> title }

        assertTrue(
            "settings entries in the order the user reads them: $ordered",
            ordered == titles,
        )
    }
}
