package com.example.weatherapp.ui.localization

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.example.weatherapp.domain.model.AppLanguage
import java.util.Locale

/**
 * The single place where a language becomes visible.
 *
 * Everything user-visible in WetterPlus is a string resource, and a string resource is only as good
 * as the [Context] that resolves it. So a language is applied in exactly one way: the context a
 * composition resolves its resources in is a context whose configuration carries the selected
 * locale. [LocalContext] is replaced by such a context, which makes `stringResource`,
 * `pluralStringResource`, every `contentDescription` and every Glance text follow the language
 * without one single screen knowing that localization exists.
 *
 * [LocalAppLocale] carries the same decision for the part resources cannot cover: dates, numbers,
 * unit spacing and weekday names, which [com.example.weatherapp.domain.WeatherFormatter] formats
 * off-device and therefore needs as an explicit [Locale]. Keeping both in one provider is what keeps
 * a translated sentence and the number inside it from ever disagreeing.
 */

/**
 * The language the current composition speaks, as a value rather than as a context.
 *
 * A bottom sheet and a dialog live in a window of their own, and the framework hands that window its
 * own context. The language still has to reach the words inside it, and this is how: the value
 * survives into the new window, the context is rebuilt there - see [AppWindowLanguageScope].
 */
val LocalAppLanguage = compositionLocalOf { AppLanguage.ENGLISH }

/**`n * The hour-cycle preference, carried in the locale.`n *`n * CLDR calls this preference "hours"; the language tag writes it as the two-letter transform "hu",`n * which is the only form a locale accepts. "h23" is a clock through zero (14:30), "h12" the clock with`n * ante meridiem and post meridiem (2:30 PM).`n */
private const val HOURS_KEY = "hu"
private const val HOUR_CYCLE_12 = "h12"
private const val HOUR_CYCLE_24 = "h23"
private const val SETTINGS_TWELVE = "12"
private const val SETTINGS_TWENTY_FOUR = "24"

/**
 * The locale the current composition formats with.
 *
 * The default matches the default resource folder, which is English, so a composition without a
 * provider still translates consistently instead of following the global locale of the machine.
 */
val LocalAppLocale = compositionLocalOf { AppLanguage.ENGLISH.locale }

/**
 * The locale the current composition formats with.
 *
 * This is deliberately a read of a composition local and never of `Locale.getDefault()`: a device
 * in French, a test runner in Japanese and a CI machine in German must all produce the WetterPlus
 * output of the language the *user* chose.
 */
@Composable
fun appLocale(): Locale = LocalAppLocale.current

/**
 * The locale of [language], wearing the clock the device asks for.
 *
 * A language brings its own convention - German is written with a 24-hour clock, English with a
 * 12-hour one - but a device can state a clock of its own in the system settings, and that statement
 * has the last word. It travels inside the locale itself (the CLDR `hours` extension), so the
 * formatter keeps receiving one plain [Locale] argument and never reaches for a setting, a context or
 * a global variable of its own.
 */
fun Context.clockAwareLocale(language: AppLanguage): Locale {
    val hourCycle = statedHourCycle() ?: return language.locale
    return Locale.Builder()
        .setLocale(language.locale)
        .setUnicodeLocaleKeyword(HOURS_KEY, hourCycle)
        .build()
}

/**
 * The clock the device explicitly states, or null when it states nothing and the language decides.
 *
 * The system-wide "Use 24-hour format" toggle is what a user touches to get a certain clock, so it has
 * the last word over the convention of the language. A device that never touched it states nothing, and
 * then German keeps its 24-hour clock while English keeps its 12-hour one.
 */
private fun Context.statedHourCycle(): String? =
    when (Settings.System.getString(contentResolver, Settings.System.TIME_12_24)) {
        SETTINGS_TWENTY_FOUR -> HOUR_CYCLE_24
        SETTINGS_TWELVE -> HOUR_CYCLE_12
        else -> null
    }

/**
 * Makes [language] the language of everything composed below - texts, plurals, accessibility
 * descriptions and the locale used for formatting.
 *
 * The provided context is the surrounding context with one thing changed: its resources answer in
 * [language]. Nothing else moves - the theme, the class loader, the package and, what a bottom sheet
 * and a dialog depend on, the window of the surrounding context all stay in reach. Composing below
 * it is how a language change becomes visible immediately, without restarting the application.
 */
@Composable
fun AppLanguageScope(
    language: AppLanguage,
    content: @Composable () -> Unit,
) {
    val surroundingContext = LocalContext.current
    val localizedContext = remember(surroundingContext, language) { surroundingContext.localized(language) }
    CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalAppLanguage provides language,
        LocalAppLocale provides surroundingContext.clockAwareLocale(language),
    ) {
        content()
    }
}

/**
 * Brings the language of the screen into a window of its own.
 *
 * A bottom sheet and a dialog are not drawn on their screen; Android gives them a window, and with
 * it a context that knows nothing about the language. Their content therefore re-applies the language
 * it inherits as a value ([LocalAppLanguage]) to the context of that window, so the words inside a
 * sheet are the words of the screen that opened it.
 */
@Composable
fun AppWindowLanguageScope(content: @Composable () -> Unit) {
    val language = LocalAppLanguage.current
    val windowContext = LocalContext.current
    val localizedContext = remember(windowContext, language) { windowContext.localized(language) }
    CompositionLocalProvider(LocalContext provides localizedContext) {
        content()
    }
}

/**
 * A context that reads its resources in [language].
 *
 * Also the right tool outside Compose: the Glance widgets compose in a context of their own, and a
 * WorkManager worker may run while no screen exists at all - which is why this is an extension on
 * [Context] and not something only a composable can reach.
 *
 * The result deliberately *wraps* the context it is given instead of being a fresh configuration
 * context. Only the resources change; the wrapped context stays reachable, and that is what a dialog
 * or a bottom sheet needs to open its window. A detached `createConfigurationContext` result has no
 * window of its own, and every sheet of this app would silently stop showing.
 */
fun Context.localized(language: AppLanguage): Context {
    val configuration = Configuration(resources.configuration)
    configuration.setLocales(LocaleList.forLanguageTags(language.languageTag))
    return LocalizedContext(this, createConfigurationContext(configuration).resources)
}

/** The resources of one language, and nothing else of a context changes. */
private class LocalizedContext(
    base: Context,
    private val localizedResources: Resources,
) : ContextWrapper(base) {

    override fun getResources(): Resources = localizedResources

    /**
     * A configuration change on top of a localized context keeps the localization: the framework
     * asks this context for such a child, and losing the language here would undo the whole point.
     */
    override fun createConfigurationContext(overrideConfiguration: Configuration): Context {
        val configuration = Configuration(overrideConfiguration)
        configuration.setLocales(resources.configuration.locales)
        val childResources = baseContext.createConfigurationContext(configuration).resources
        return LocalizedContext(baseContext, childResources)
    }
}

/** The language this context resolves its resources in, judged by its primary locale. */
fun Context.resolvedAppLanguage(): AppLanguage =
    AppLanguage.forLocale(resources.configuration.locales.get(0)) ?: AppLanguage.ENGLISH
