package com.example.weatherapp.localization

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.weatherapp.R
import com.example.weatherapp.domain.model.AppLanguage
import com.example.weatherapp.testing.englishString
import com.example.weatherapp.testing.germanString
import com.example.weatherapp.ui.localization.AppLanguageScope
import com.example.weatherapp.ui.localization.AppWindowLanguageScope
import com.example.weatherapp.ui.theme.WeatherAppTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Composables that open a window of their own, seen through the language scope.
 *
 * A bottom sheet and a dialog are not part of the screen they belong to: Android puts them in a
 * window of their own. The localized context therefore has to stay a child of the real one, or the
 * sheet of the dashboard and the confirmation dialog of the location manager would quietly stop
 * showing - or show their words in the wrong language. These two tests are the guard for that, and
 * both name every word they can find on screen, so a failure says what the screen really said.
 */
@RunWith(AndroidJUnit4::class)
class LocalizedScopeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun aBottomSheetBelowTheLanguageScopeOpensAndSpeaksGerman() {
        composeRule.setContent {
            AppLanguageScope(AppLanguage.GERMAN) {
                WeatherAppTheme {
                    SheetInResourceWords()
                }
            }
        }
        composeRule.waitForIdle()

        val german = germanString(R.string.day_details_title)
        val english = englishString(R.string.day_details_title)
        val germanCount = composeRule.onAllNodes(hasText(german)).fetchSemanticsNodes().size
        val englishCount = composeRule.onAllNodes(hasText(english)).fetchSemanticsNodes().size
        assertTrue("'$german' in the sheet: $germanCount node(s); '$english': $englishCount node(s)", germanCount > 0)
        assertTrue("'$english' must not be on the sheet", englishCount == 0)
    }

    @Test
    fun aDialogBelowTheLanguageScopeOpensAndSpeaksEnglish() {
        composeRule.setContent {
            AppLanguageScope(AppLanguage.ENGLISH) {
                WeatherAppTheme {
                    DialogInResourceWords()
                }
            }
        }
        composeRule.waitForIdle()

        val german = germanString(R.string.dialog_clear_history_title)
        val english = englishString(R.string.dialog_clear_history_title)
        val germanCount = composeRule.onAllNodes(hasText(german)).fetchSemanticsNodes().size
        val englishCount = composeRule.onAllNodes(hasText(english)).fetchSemanticsNodes().size
        assertTrue("'$english' in the dialog: $englishCount node(s); '$german': $germanCount node(s)", englishCount > 0)
        assertTrue("'$german' must not be on the dialog", germanCount == 0)
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun SheetInResourceWords() {
    ModalBottomSheet(
        onDismissRequest = {},
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        // The pattern the two bottom sheets of the app use.
        AppWindowLanguageScope {
            Text(text = stringResource(R.string.day_details_title))
        }
    }
}

@Composable
private fun DialogInResourceWords() {
    // The pattern the confirmation dialog of the location manager uses: read on the screen, show
    // in the window.
    val title = stringResource(R.string.dialog_clear_history_title)
    val message = stringResource(R.string.dialog_clear_history_message)
    AlertDialog(
        onDismissRequest = {},
        title = { Text(text = title) },
        text = { Text(text = message) },
        confirmButton = { Text(text = stringResource(R.string.action_delete)) },
        dismissButton = { Text(text = stringResource(R.string.action_cancel)) },
    )
}
