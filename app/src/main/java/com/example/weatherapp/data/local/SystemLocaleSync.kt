package com.example.weatherapp.data.local

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import android.util.Log
import com.example.weatherapp.domain.model.AppLanguage

/**
 * The application's side of Android's per-app language infrastructure.
 *
 * Android 13 stores one locale list per app. The framework reads it when a process starts, offers
 * it in the system's "Language" screen for this application, and resolves the app's resources in
 * it - which is how the widget picker of the launcher, the `initialLayout` of a widget and a cold
 * start of the app all land in the right language without the app doing anything.
 *
 * [LanguageStore] stays the authority and this class only *mirrors* it:
 *
 * - [currentProcessLanguage] reads what this process already resolves its resources in. It is a
 *   plain configuration read, so it is available synchronously before the very first frame.
 * - [storedInSystem] reads the choice Android holds for this app, which is how a language picked in
 *   the system settings becomes known to the app.
 * - [apply] writes the mirror. It is deliberately called only when the effective language changed,
 *   never on a read, so the framework update cannot trigger another DataStore write and another
 *   framework update.
 *
 * No AppCompat is involved: the app targets Android 13 and up, where [LocaleManager] is a public
 * platform API, and `AppCompatDelegate.setApplicationLocales` would add a support library whose
 * only extra job is pre-13 compatibility.
 */
interface SystemLocaleSync {

    /**
     * The language Android currently keeps for this app, or `null` when the app follows the system
     * language because no app-specific choice was ever stored.
     */
    fun storedInSystem(): AppLanguage?

    /**
     * The language this process resolves its resources in - the primary locale of its configuration.
     * On a first start that is the device language; after the framework learned an app-specific
     * locale it is that locale. Either way it is the right starting point for the first frame, and
     * it is the reference a change is measured against.
     */
    fun currentProcessLanguage(): AppLanguage

    /**
     * Tells Android which language the app uses. A failure is logged and ignored: the app keeps
     * working in the language it resolved on its own, and the caller reports that the choice is not
     * permanent when the preference could not be stored either.
     */
    fun apply(language: AppLanguage)
}

class LocaleManagerSystemLocaleSync(
    private val context: Context,
) : SystemLocaleSync {

    private val localeManager: LocaleManager?
        get() = context.getSystemService(LocaleManager::class.java)

    override fun storedInSystem(): AppLanguage? = try {
        localeManager?.applicationLocales
            ?.takeUnless(LocaleList::isEmpty)
            ?.get(0)
            ?.let(AppLanguage::forLocale)
    } catch (failure: RuntimeException) {
        Log.w(TAG, "Could not read the per-app language from the system", failure)
        null
    }

    override fun currentProcessLanguage(): AppLanguage =
        AppLanguage.initialForSystemLocale(context.resources.configuration.locales.get(0))

    override fun apply(language: AppLanguage) {
        val manager = localeManager ?: return
        try {
            val stored = manager.applicationLocales.takeUnless(LocaleList::isEmpty)?.get(0)
            // The system may speak the very language in another spelling - a choice of "English
            // (United States)" is the language of this app - and then nothing is written. A decision
            // taken outside the application survives, and the mirror stays quiet.
            if (stored != null && AppLanguage.forLocale(stored) == language) return
            manager.setApplicationLocales(LocaleList.forLanguageTags(language.languageTag))
        } catch (failure: RuntimeException) {
            Log.w(TAG, "Could not publish the per-app language to the system", failure)
        }
    }

    private companion object {
        const val TAG = "LocaleManagerLocaleSync"
    }
}
