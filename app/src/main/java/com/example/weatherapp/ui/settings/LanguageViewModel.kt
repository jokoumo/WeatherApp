package com.example.weatherapp.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.weatherapp.data.local.LanguageStore
import com.example.weatherapp.data.local.SystemLocaleSync
import com.example.weatherapp.domain.model.AppLanguage
import kotlinx.coroutines.Job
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
 * [language] is the effective language for this process. [LanguageStore] saves it for future
 * sessions, and [SystemLocaleSync] publishes it to Android.
 */
class LanguageViewModel(
    private val languageStore: LanguageStore,
    private val systemLocaleSync: SystemLocaleSync,
    /** Called after a new language became effective, so the widgets can redraw themselves from cache. */
    private val languageApplied: suspend (AppLanguage) -> Unit = {},
) : ViewModel() {

    /** The language this process resolved its resources in before the app had any say. */
    private val processLanguage = systemLocaleSync.currentProcessLanguage()
    private var observedSystemLanguage = systemLocaleSync.storedInSystem()

    private val _language = MutableStateFlow(processLanguage)
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val _persistenceFailed = MutableStateFlow(false)
    val persistenceFailed: StateFlow<Boolean> = _persistenceFailed.asStateFlow()

    private val writes = Mutex()
    private var selectionRevision = 0L
    private var persistedLanguage: AppLanguage? = null
    private var widgetRedraw: Job? = null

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
            persistedLanguage = stored
            val redraw = resolved != _language.value || stored != resolved
            _language.value = resolved
            publishSystemLanguage(resolved)
            if (redraw) redrawWidgets(resolved)
            persist(resolved, revision = 0L)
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
        select(language, publishToSystem = true)
    }

    /** Reconciles an explicit Android per-app language change while this process is alive. */
    fun onSystemLanguageChanged() {
        val chosen = systemLocaleSync.storedInSystem()
        if (chosen == observedSystemLanguage) return
        observedSystemLanguage = chosen
        if (chosen != null && chosen != language.value) select(chosen, publishToSystem = false)
    }

    private fun select(language: AppLanguage, publishToSystem: Boolean) {
        val changed = language != _language.value
        val revision = ++selectionRevision
        _language.value = language
        _persistenceFailed.value = false
        if (publishToSystem) publishSystemLanguage(language)
        if (changed) redrawWidgets(language)
        viewModelScope.launch { persist(language, revision) }
    }

    private fun publishSystemLanguage(language: AppLanguage) {
        systemLocaleSync.apply(language)
        observedSystemLanguage = systemLocaleSync.storedInSystem()
    }

    private fun redrawWidgets(language: AppLanguage) {
        widgetRedraw?.cancel()
        widgetRedraw = viewModelScope.launch { languageApplied(language) }
    }

    private suspend fun persist(language: AppLanguage, revision: Long) = writes.withLock {
        if (revision != selectionRevision) return@withLock
        val saved = persistedLanguage == language || languageStore.save(language)
        if (saved) persistedLanguage = language
        if (revision == selectionRevision) {
            _persistenceFailed.value = !saved
        }
    }
}
