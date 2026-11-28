package com.example.weatherapp.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.weatherapp.data.local.LanguageStore
import com.example.weatherapp.data.local.SystemLocaleSync
import com.example.weatherapp.domain.model.AppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Holds the application language for the whole application.
 *
 * Like [AppearanceViewModel] the container owns one instance, so the language survives activity
 * recreation and every entry point - the screens, the widget configuration and the widgets
 * themselves - reads the same state.
 *
 * **Starting point.** The initial value is read synchronously from the configuration of this
 * process, which Android already resolved through the stored per-app locale. That is what keeps the
 * very first frame in the right language without a blocking DataStore read; the stored value is
 * confirmed a moment later and, in the rare case where the two disagree, applied as a normal state
 * change.
 *
 * **Initialization** happens once per process and follows the documented rule: the primary preferred
 * language of the device decides between German and English, and only when Android already holds an
 * explicit choice for this app does that choice win. The result is persisted, so the rule never runs
 * again for an installation that already has a language - an upgrade from 1.2.2 initializes the one
 * missing key and leaves every other preference alone.
 *
 * **Authority.** [LanguageStore] is the authority, [SystemLocaleSync] is the mirror. The mirror is
 * written when the effective language changes and never while merely reading it, which is what stops
 * a framework update from triggering a write that triggers another framework update.
 */
class LanguageViewModel(
    private val languageStore: LanguageStore,
    private val systemLocaleSync: SystemLocaleSync,
    /** Called after a new language became effective, so the widgets can redraw themselves from cache. */
    private val languageApplied: suspend (AppLanguage) -> Unit = {},
) : ViewModel() {

    /** The language this process resolved its resources in before the app had any say. */
    private val processLanguage = systemLocaleSync.currentProcessLanguage()

    private val _language = MutableStateFlow(processLanguage)
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val _persistenceFailed = MutableStateFlow(false)
    val persistenceFailed: StateFlow<Boolean> = _persistenceFailed.asStateFlow()

    private val writes = Mutex()
    private var selectionRevision = 0L

    init {
        viewModelScope.launch {
            val stored = languageStore.language.first()
            val chosenInSystemSettings = systemLocaleSync.storedInSystem()
            val resolved = when {
                // First start, or an installation that predates the language key.
                stored == null -> chosenInSystemSettings ?: processLanguage
                // The user picked a language for this app in the Android settings: that intentional
                // choice is reconciled into the app instead of being overwritten by the stored one.
                chosenInSystemSettings != null && chosenInSystemSettings != stored -> chosenInSystemSettings
                else -> stored
            }
            if (selectionRevision != 0L) return@launch
            val changedForThisProcess = resolved != _language.value
            _language.value = resolved
            // The authority is written when it does not yet hold the language that is now in
            // effect: on a first start, and when a choice made in the system settings has been
            // reconciled into the app. A start that only confirms the stored value writes nothing.
            if (stored == null || stored != resolved) {
                _persistenceFailed.value = !languageStore.save(resolved)
            }
            // The mirror is offered the language on every start. The implementation itself stays
            // quiet when Android already holds that value, so this repairs a mirror that drifted
            // apart from the authority without ever writing the same value twice.
            systemLocaleSync.apply(resolved)
            // The widgets are redrawn when the language they were last drawn in is not the language
            // that is now in effect: a first start or an upgrade that initialized the preference, an
            // external choice from the system settings that this process picked up on its way, or a
            // change this process itself applied. A plain start that confirms the stored value
            // redraws nothing.
            val preferenceWasMissing = stored == null
            val pickedUpFromSystemSettings = chosenInSystemSettings != null && chosenInSystemSettings != stored
            if (changedForThisProcess || preferenceWasMissing || pickedUpFromSystemSettings) {
                languageApplied(resolved)
            }
        }
    }

    /**
     * Switches the application to [language] right away and persists the choice afterwards.
     *
     * A failing write does not undo anything that is on screen: the language stays applied for the
     * running session and [persistenceFailed] says that it is not permanent, which lets the screen
     * offer a retry instead of failing silently.
     */
    fun setLanguage(language: AppLanguage) {
        val revision = ++selectionRevision
        _language.value = language
        _persistenceFailed.value = false
        // Publish the mirror first: a fresh process, the launcher's widget picker and the widgets
        // themselves must not fall behind the language the user is looking at.
        systemLocaleSync.apply(language)
        viewModelScope.launch {
            writes.withLock {
                val saved = languageStore.save(language)
                languageApplied(language)
                if (revision == selectionRevision) _persistenceFailed.value = !saved
            }
        }
    }
}
