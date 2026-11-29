package com.example.weatherapp.data.local

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.weatherapp.domain.model.AppLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * Persistent application language.
 *
 * This is the durable record of the language the user chose. The running process shares the
 * effective language through its language model and publishes it to Android via [SystemLocaleSync].
 * The value stays separate from [ThemeStore] and
 * [SettingsStore] on purpose: writing a language must never rewrite the saved locations, and the
 * location code never has to think about languages. All three stores share one DataStore file and
 * each of them only touches its own key.
 *
 * The language is stored here and not only in the framework because the app needs to tell three
 * situations apart, which an empty framework value cannot: "never chosen yet" (initialize from the
 * system), "chosen by the user inside the app", and "chosen for this app in the system settings".
 * It also keeps the preference inside the app's own backup, next to the locations and the
 * appearance.
 */
interface LanguageStore {
    /** `null` means "no language has ever been initialized" - the first start and the 1.2.2 upgrade. */
    val language: Flow<AppLanguage?>

    /**
     * Writes [language]. Returns `false` when the value could not be stored, so the caller can keep
     * the choice for the running session and say that it is not permanent instead of failing
     * silently.
     */
    suspend fun save(language: AppLanguage): Boolean
}

class DataStoreLanguageStore(
    private val dataStore: DataStore<Preferences>,
) : LanguageStore {

    override val language: Flow<AppLanguage?> = dataStore.data
        .catch { throwable ->
            // A broken preferences file must not break the UI: it simply means "no language yet".
            if (throwable !is IOException) throw throwable
            Log.w(TAG, "Language preference could not be read", throwable)
            emit(emptyPreferences())
        }
        .map { preferences -> decodeLanguage(preferences[KEY_LANGUAGE]) }

    override suspend fun save(language: AppLanguage): Boolean = try {
        dataStore.edit { preferences -> preferences[KEY_LANGUAGE] = language.languageTag }
        true
    } catch (ioException: IOException) {
        Log.w(TAG, "Language preference could not be stored", ioException)
        false
    }

    private companion object {
        const val TAG = "DataStoreLanguageStore"
        val KEY_LANGUAGE = stringPreferencesKey("app_language")
    }
}

/**
 * Reads a stored language. Kept outside the store so that the fallback rules of a corrupted or
 * missing preference can be tested without any DataStore.
 */
internal fun decodeLanguage(storedValue: String?): AppLanguage? = AppLanguage.fromStoredValue(storedValue)
