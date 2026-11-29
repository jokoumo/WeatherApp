package com.example.weatherapp.ui

import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.weatherapp.R
import com.example.weatherapp.data.remote.ForecastMapper
import com.example.weatherapp.data.repository.LocationRepository
import com.example.weatherapp.data.repository.WeatherRepository
import com.example.weatherapp.domain.WeatherFormatter
import com.example.weatherapp.domain.model.AppLanguage
import com.example.weatherapp.domain.model.LocationSettings
import com.example.weatherapp.domain.model.SavedLocation
import com.example.weatherapp.testing.EmptyGeocodingApi
import com.example.weatherapp.testing.FakeForecastApi
import com.example.weatherapp.testing.FixedSystemLocaleSync
import com.example.weatherapp.testing.InMemoryLanguageStore
import com.example.weatherapp.testing.InMemorySettingsStore
import com.example.weatherapp.testing.InMemoryThemeStore
import com.example.weatherapp.testing.NoForecastCache
import com.example.weatherapp.testing.englishString
import com.example.weatherapp.testing.germanString
import com.example.weatherapp.ui.localization.AppLanguageScope
import com.example.weatherapp.ui.settings.AppearanceViewModel
import com.example.weatherapp.ui.settings.LanguageViewModel
import com.example.weatherapp.ui.theme.WeatherAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/**
 * Switching the language while the application is running.
 *
 * This is the requirement in one place: the choice takes effect immediately for the whole app, the
 * user stays on the screen they were on, the choice is stored, the framework is told about it, the
 * widgets are redrawn - and no weather request is sent because of it. The language of the
 * composition comes from the view model, exactly as in the activity, so the test drives the same
 * chain the application uses.
 */
@RunWith(AndroidJUnit4::class)
class LanguageSwitchTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val hamburg = SavedLocation(
        id = "2911298",
        name = "Hamburg",
        latitude = 53.55,
        longitude = 9.99,
        admin1 = "Freie und Hansestadt Hamburg",
        country = "Deutschland",
        timeZoneId = "Europe/Berlin",
    )

    private lateinit var forecastApi: FakeForecastApi
    private lateinit var languageStore: InMemoryLanguageStore
    private lateinit var systemLocaleSync: FixedSystemLocaleSync
    private lateinit var mainViewModel: MainViewModel
    private lateinit var appearanceViewModel: AppearanceViewModel
    private lateinit var languageViewModel: LanguageViewModel

    /** Every language the widgets were redrawn in, in order. */
    private val redrawnIn = mutableListOf<AppLanguage>()

    @Before
    fun setUp() {
        forecastApi = FakeForecastApi()
        languageStore = InMemoryLanguageStore(AppLanguage.GERMAN)
        systemLocaleSync = FixedSystemLocaleSync(
            storedInSystem = AppLanguage.GERMAN,
            processLanguage = AppLanguage.GERMAN,
        )
        mainViewModel = MainViewModel(
            locationRepository = LocationRepository(
                settingsStore = InMemorySettingsStore(
                    LocationSettings(homeLocation = hamburg, selectedLocationId = hamburg.id),
                ),
                geocodingApi = EmptyGeocodingApi(),
            ),
            weatherRepository = WeatherRepository(forecastApi, NoForecastCache(), ForecastMapper()),
        )
        appearanceViewModel = AppearanceViewModel(InMemoryThemeStore())
        languageViewModel = LanguageViewModel(
            languageStore = languageStore,
            systemLocaleSync = systemLocaleSync,
            languageApplied = { redrawnIn += it },
        )
    }

    private fun renderRoot() {
        composeRule.setContent {
            val language by languageViewModel.language.collectAsStateWithLifecycle()
            AppLanguageScope(language) {
                WeatherAppTheme {
                    WeatherRoot(
                        viewModel = mainViewModel,
                        appearanceViewModel = appearanceViewModel,
                        languageViewModel = languageViewModel,
                    )
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 10_000) {
            mainViewModel.uiState.value.weather.sections.detailedDays.size == 2
        }
        composeRule.waitForIdle()
    }

    /** The current date as the application sees it, so the test never guesses a date. */
    private fun today() = mainViewModel.uiState.value.weather.today
        ?: error("the dashboard has no current date")

    private fun openSettings() {
        composeRule.onNodeWithContentDescription(germanString(R.string.action_settings)).performClick()
        composeRule.waitForIdle()
    }

    private fun openLanguage() {
        openSettings()
        composeRule.onNodeWithText(germanString(R.string.settings_language_title)).performClick()
        composeRule.waitForIdle()
    }

    private fun switchToEnglish() {
        composeRule.onNodeWithText("English").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun aGermanInstallationSpeaksGermanEverywhere() {
        renderRoot()

        composeRule.onNodeWithText(germanString(R.string.app_name)).assertIsDisplayed()
        composeRule.onNodeWithText(
            WeatherFormatter.weekdayAndDate(Locale.GERMAN, today().plusDays(1)),
        ).performScrollTo()
        openSettings()
        composeRule.onNodeWithText(germanString(R.string.settings_language_title)).assertIsDisplayed()
    }

    /**
     * The language page switches while it is being looked at: its own title, its own explanation and
     * the settings entry behind it all change without a restart and without leaving the screen.
     */
    @Test
    fun switchingToEnglishTakesEffectImmediatelyWithoutLeavingThePage() {
        renderRoot()
        openLanguage()

        val germanTitle = germanString(R.string.language_screen_title)
        val englishTitle = englishString(R.string.language_screen_title)
        composeRule.onNodeWithText(germanTitle).assertIsDisplayed()
        composeRule.onNodeWithText("Deutsch").assertIsDisplayed()

        switchToEnglish()

        composeRule.onNodeWithText(englishTitle).assertIsDisplayed()
        composeRule.onNodeWithText(germanTitle).assertDoesNotExist()
        composeRule.onNodeWithText(englishString(R.string.language_intro)).assertIsDisplayed()
        // The names of the languages stay native names, so the list is still readable.
        composeRule.onNodeWithText("Deutsch").assertIsDisplayed()
        composeRule.onNodeWithText("English").assertIsDisplayed()
    }

    /** The choice is stored, mirrored to the framework and redraws the widgets - without a request. */
    @Test
    fun aLanguageChoiceIsStoredMirroredAndRedrawsWithoutAWeatherRequest() {
        renderRoot()
        val requestsAfterLoad = forecastApi.callCount
        assertTrue("the dashboard loaded weather", forecastApi.callCount > 0)
        openLanguage()

        switchToEnglish()

        assertEquals(listOf(AppLanguage.ENGLISH), languageStore.savedLanguages)
        assertEquals(
            "the framework was told the new language",
            AppLanguage.ENGLISH,
            systemLocaleSync.applied.last(),
        )
        assertEquals(listOf(AppLanguage.ENGLISH), redrawnIn)
        assertEquals(
            "switching the language asked the weather service again",
            requestsAfterLoad,
            forecastApi.callCount,
        )
    }

    /**
     * Back from the language page lands on the settings page, and that page is now English too: the
     * navigation did not move, only the language changed.
     */
    @Test
    fun theNavigationStaysWhereItWasAndFollowsTheNewLanguage() {
        renderRoot()
        openLanguage()
        switchToEnglish()

        composeRule.onNodeWithContentDescription(englishString(R.string.action_back)).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(englishString(R.string.settings_screen_title)).assertIsDisplayed()
        composeRule.onNodeWithText(englishString(R.string.settings_language_title)).assertIsDisplayed()
        composeRule.onNodeWithText(germanString(R.string.settings_privacy_title)).assertDoesNotExist()
        composeRule.onNodeWithText(englishString(R.string.settings_privacy_title)).assertIsDisplayed()
    }

    /** Every date on the dashboard follows the language, because the formatters are told which one. */
    @Test
    fun theDatesOnTheDashboardChangeWithTheLanguage() {
        renderRoot()
        val today = today()
        val germanDate = WeatherFormatter.weekdayAndDate(Locale.GERMAN, today.plusDays(1))
        val englishDate = WeatherFormatter.weekdayAndDate(Locale.ENGLISH, today.plusDays(1))
        composeRule.onNodeWithText(germanDate).performScrollTo()

        openLanguage()
        switchToEnglish()

        // The dashboard is not on screen here, so the same check runs after going back to it.
        composeRule.onNodeWithContentDescription(englishString(R.string.action_back)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(englishString(R.string.action_back)).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(englishDate).performScrollTo()
        composeRule.onNodeWithText(germanDate).assertDoesNotExist()
    }

    /** The other direction works the same way, so the choice can be undone at any time. */
    @Test
    fun switchingBackToGermanRestoresTheGermanTexts() {
        renderRoot()
        openLanguage()
        switchToEnglish()
        composeRule.onNodeWithText(englishString(R.string.language_screen_title)).assertIsDisplayed()

        composeRule.onNodeWithText("Deutsch").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(germanString(R.string.language_screen_title)).assertIsDisplayed()
        assertEquals(
            listOf(AppLanguage.ENGLISH, AppLanguage.GERMAN),
            languageStore.savedLanguages,
        )
    }
}
