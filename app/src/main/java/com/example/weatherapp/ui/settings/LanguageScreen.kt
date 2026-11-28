package com.example.weatherapp.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.weatherapp.R
import com.example.weatherapp.domain.model.AppLanguage
import com.example.weatherapp.ui.components.InfoNote
import com.example.weatherapp.ui.components.SecondaryScreenScaffold

/**
 * Name of a language **in that language itself**: "Deutsch" and "English".
 *
 * The two names are deliberately the same in both resource folders. A list that offered
 * "German/Deutsch" depending on the current language would be unreadable for someone who cannot
 * read the language the app is currently speaking - which is exactly the moment the screen is
 * needed.
 */
@StringRes
fun AppLanguage.labelRes(): Int = when (this) {
    AppLanguage.GERMAN -> R.string.language_german
    AppLanguage.ENGLISH -> R.string.language_english
}

/** What choosing this language does, phrased in the language the app is speaking right now. */
@StringRes
fun AppLanguage.summaryRes(): Int = when (this) {
    AppLanguage.GERMAN -> R.string.language_german_summary
    AppLanguage.ENGLISH -> R.string.language_english_summary
}

/** The options in the order the user sees them. */
val languageOptions: List<AppLanguage> = listOf(AppLanguage.GERMAN, AppLanguage.ENGLISH)

/**
 * Language page with exactly two single-choice options.
 *
 * Selecting an option is applied immediately by the caller, which recomposes the whole app - this
 * screen included - without leaving it, so the effect of every choice is visible right where it is
 * made: this title, every other screen, the date and number formats and the widgets on the home
 * screen change together.
 */
@Composable
fun LanguageScreen(
    selectedLanguage: AppLanguage,
    persistenceFailed: Boolean,
    onSelectLanguage: (AppLanguage) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SecondaryScreenScaffold(
        title = stringResource(R.string.language_screen_title),
        onBack = onBack,
        modifier = modifier,
    ) {
        Text(
            text = stringResource(R.string.language_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            languageOptions.forEach { language ->
                AppLanguageRow(
                    language = language,
                    selected = language == selectedLanguage,
                    onSelect = { onSelectLanguage(language) },
                )
            }
        }
        if (persistenceFailed) {
            InfoNote(text = stringResource(R.string.language_persistence_failed))
        }
    }
}

@Composable
private fun AppLanguageRow(
    language: AppLanguage,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                onClick = onSelect,
                role = Role.RadioButton,
            ),
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = null)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(language.labelRes()),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(language.summaryRes()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
