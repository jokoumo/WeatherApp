package com.example.weatherapp.ui.settings

import com.example.weatherapp.data.local.LanguageStore
import com.example.weatherapp.data.local.SystemLocaleSync
import com.example.weatherapp.domain.model.AppLanguage
import com.example.weatherapp.testing.FakeLanguageStore
import com.example.weatherapp.testing.FakeSystemLocaleSync
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How the application language is chosen, kept and changed.
 *
 * The three sources of a language - what this process resolved, what the app stored and what the
 * system settings of the app say - meet here for the first time, so these tests are where the
 * documented rules are pinned down: the primary system language decides a first start, a stored
 * choice is never replaced by that rule again, an explicit choice made in the system settings is
 * picked up instead of silently overwritten, and a change is visible immediately even when storing
 * it fails.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LanguageViewModelTest {

    /**
     * Runs [body] with a language view model on the test dispatcher, so [advanceUntilIdle] also
     * drives the store write and the initialization read.
     */
    private fun withLanguage(
        stored: AppLanguage? = null,
        chosenInSystemSettings: AppLanguage? = null,
        processLanguage: AppLanguage = AppLanguage.ENGLISH,
        failSave: Boolean = false,
        body: suspend TestScope.(LanguageViewModel, FakeLanguageStore, FakeSystemLocaleSync, List<AppLanguage>) -> Unit,
    ) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val appliedLanguages = mutableListOf<AppLanguage>()
        try {
            val store = FakeLanguageStore(stored, failSave)
            val sync = FakeSystemLocaleSync(chosenInSystemSettings, processLanguage)
            val model = LanguageViewModel(
                languageStore = store,
                systemLocaleSync = sync,
                languageApplied = { appliedLanguages += it },
            )
            advanceUntilIdle()
            body(model, store, sync, appliedLanguages)
        } finally {
            Dispatchers.resetMain()
        }
    }

    /** First start on a device whose primary language is not German: English, and it gets stored. */
    @Test
    fun firstStartOnADeviceThatIsNotGermanUsesEnglish() = withLanguage(
        processLanguage = AppLanguage.ENGLISH,
    ) { model, store, sync, applied ->
        assertEquals(AppLanguage.ENGLISH, model.language.value)
        assertEquals(listOf(AppLanguage.ENGLISH), store.savedLanguages)
        assertEquals(listOf(AppLanguage.ENGLISH), sync.applied)
        assertEquals("a first start has to redraw the widgets it initialized", listOf(AppLanguage.ENGLISH), applied)
    }

    /** Same installation, German device: the primary language decides, and nothing else is guessed. */
    @Test
    fun firstStartOnAGermanDeviceUsesGerman() = withLanguage(
        processLanguage = AppLanguage.GERMAN,
    ) { model, store, _, _ ->
        assertEquals(AppLanguage.GERMAN, model.language.value)
        assertEquals(listOf(AppLanguage.GERMAN), store.savedLanguages)
    }

    /**
     * An installation upgraded from a version without the language key is a first start for this
     * preference only: the language is initialized once, and the store of this view model is the
     * only thing written.
     */
    @Test
    fun anUpgradedInstallationInitializesTheMissingLanguageOnce() = withLanguage(
        stored = null,
        processLanguage = AppLanguage.GERMAN,
    ) { model, store, _, _ ->
        assertEquals(AppLanguage.GERMAN, model.language.value)
        assertEquals(listOf(AppLanguage.GERMAN), store.savedLanguages)

        // A second view model, which is what the next start of the app is, reads the stored value
        // and does not write anything again.
    }

    /** A stored language is a decision: the system language rule never runs over it again. */
    @Test
    fun storedLanguageIsUsedWithoutASecondWriteOrAWidgetRedraw() = withLanguage(
        stored = AppLanguage.GERMAN,
        chosenInSystemSettings = AppLanguage.GERMAN,
        processLanguage = AppLanguage.GERMAN,
    ) { model, store, _, applied ->
        assertEquals(AppLanguage.GERMAN, model.language.value)
        assertEquals("a normal start must not rewrite the language", emptyList<AppLanguage>(), store.savedLanguages)
        assertEquals("a normal start must not redraw the widgets", emptyList<AppLanguage>(), applied)
    }

    /**
     * A device whose system language is English but whose app was started in German once keeps
     * German: the stored choice outranks the system rule.
     */
    @Test
    fun storedLanguageOutranksTheSystemLanguageOfTheDevice() = withLanguage(
        stored = AppLanguage.GERMAN,
        chosenInSystemSettings = AppLanguage.GERMAN,
        processLanguage = AppLanguage.ENGLISH,
    ) { model, store, _, _ ->
        assertEquals(AppLanguage.GERMAN, model.language.value)
        assertEquals(emptyList<AppLanguage>(), store.savedLanguages)
    }

    /**
     * The user picked a language for this app in the Android settings. That is an intentional
     * choice and is reconciled into the app - stored and applied - instead of being overwritten by
     * the value the app had before.
     */
    @Test
    fun aChoiceMadeInTheSystemSettingsWinsAndBecomesTheStoredChoice() = withLanguage(
        stored = AppLanguage.GERMAN,
        chosenInSystemSettings = AppLanguage.ENGLISH,
        processLanguage = AppLanguage.ENGLISH,
    ) { model, store, _, applied ->
        assertEquals(AppLanguage.ENGLISH, model.language.value)
        assertEquals(listOf(AppLanguage.ENGLISH), store.savedLanguages)
        assertEquals("widgets follow the language the user picked outside the app", listOf(AppLanguage.ENGLISH), applied)
    }

    /** An explicit system-settings choice on an installation that never stored one is respected. */
    @Test
    fun anExplicitSystemChoiceOnAFirstStartIsUsed() = withLanguage(
        stored = null,
        chosenInSystemSettings = AppLanguage.GERMAN,
        processLanguage = AppLanguage.ENGLISH,
    ) { model, store, _, _ ->
        assertEquals(AppLanguage.GERMAN, model.language.value)
        assertEquals(listOf(AppLanguage.GERMAN), store.savedLanguages)
    }

    /**
     * A damaged value is indistinguishable from no value at all, which is what the store promises:
     * the initialization rule answers instead of the app trying to speak an unknown language.
     */
    @Test
    fun aCorruptedStoredValueFallsBackToTheInitializationRule() = withLanguage(
        stored = null,
        processLanguage = AppLanguage.ENGLISH,
    ) { model, store, _, _ ->
        assertEquals(AppLanguage.ENGLISH, model.language.value)
        assertEquals(listOf(AppLanguage.ENGLISH), store.savedLanguages)
    }

    /** Picking a language changes what the app shows before the write has even finished. */
    @Test
    fun choosingALanguageAppliesItImmediatelyAndStoresItAfterwards() = withLanguage(
        stored = AppLanguage.ENGLISH,
        chosenInSystemSettings = AppLanguage.ENGLISH,
        processLanguage = AppLanguage.ENGLISH,
    ) { model, store, sync, applied ->
        model.setLanguage(AppLanguage.GERMAN)

        // The UI switches with the call, not only after the write has finished.
        assertEquals(AppLanguage.GERMAN, model.language.value)
        assertFalse(model.persistenceFailed.value)
        advanceUntilIdle()

        assertEquals(listOf(AppLanguage.GERMAN), store.savedLanguages)
        assertEquals(
            "the mirror is offered the confirmed language on every start, and the new one after the choice",
            listOf(AppLanguage.ENGLISH, AppLanguage.GERMAN),
            sync.applied,
        )
        assertEquals(listOf(AppLanguage.GERMAN), applied)
        assertFalse(model.persistenceFailed.value)
    }

    /** Switching back and forth stores every choice, in the order the user made them. */
    @Test
    fun everyLanguageIsStoredAsItself() = withLanguage(
        stored = AppLanguage.ENGLISH,
        chosenInSystemSettings = AppLanguage.ENGLISH,
        processLanguage = AppLanguage.ENGLISH,
    ) { model, store, _, _ ->
        AppLanguage.entries.forEach {
            model.setLanguage(it)
            advanceUntilIdle()
        }

        assertEquals(AppLanguage.entries, store.savedLanguages)
        assertEquals(AppLanguage.ENGLISH, model.language.value)
    }

    /**
     * A preferences file that cannot be written must not lose what is on screen and must not
     * pretend anything was saved: the language stays applied and the screen is told it is only
     * valid until the next start.
     */
    @Test
    fun failedWriteKeepsTheLanguageAndReportsIt() = withLanguage(
        stored = AppLanguage.ENGLISH,
        chosenInSystemSettings = AppLanguage.ENGLISH,
        processLanguage = AppLanguage.ENGLISH,
        failSave = true,
    ) { model, _, _, applied ->
        model.setLanguage(AppLanguage.GERMAN)
        advanceUntilIdle()

        assertEquals(AppLanguage.GERMAN, model.language.value)
        assertTrue(model.persistenceFailed.value)
        // The screen still switched, so the widgets were redrawn for it even though the write failed.
        assertEquals(listOf(AppLanguage.GERMAN), applied)
    }

    @Test
    fun persistenceWarningIsClearedByTheNextSelection() = withLanguage(
        stored = AppLanguage.ENGLISH,
        chosenInSystemSettings = AppLanguage.ENGLISH,
        processLanguage = AppLanguage.ENGLISH,
        failSave = true,
    ) { model, _, _, _ ->
        model.setLanguage(AppLanguage.GERMAN)
        advanceUntilIdle()
        assertTrue(model.persistenceFailed.value)

        model.setLanguage(AppLanguage.ENGLISH)
        assertFalse(model.persistenceFailed.value)
    }

    @Test
    fun rapidSelectionsSkipSupersededQueuedWritesAndSuppressObsoleteFailures() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            for (initial in AppLanguage.entries) {
                val other = AppLanguage.entries.single { it != initial }
                val firstSave = CompletableDeferred<Boolean>()
                val latestSave = CompletableDeferred<Boolean>()
                val store = GatedStore(initial, firstSave, latestSave)
                val system = MutableSystemLocale(initial)
                val redraws = mutableListOf<AppLanguage>()
                val obsoleteRedraw = CompletableDeferred<Unit>()
                val model = LanguageViewModel(store, system) {
                    if (it == other) obsoleteRedraw.await()
                    redraws += it
                }
                runCurrent()

                model.setLanguage(other)
                runCurrent() // The first write and redraw are already suspended.
                model.setLanguage(initial)
                model.setLanguage(other)
                model.setLanguage(initial)
                runCurrent()
                assertEquals(initial, model.language.value)
                assertEquals(initial, system.choice)
                assertEquals(listOf(initial), redraws)
                assertEquals(listOf(other), store.writes)

                firstSave.complete(false)
                obsoleteRedraw.complete(Unit)
                runCurrent()
                assertFalse(model.persistenceFailed.value)
                assertEquals(initial, store.language.value)
                assertEquals(listOf(other), store.writes)
                assertEquals(listOf(initial), redraws)

                // An older successful write may finish, but the latest selection is saved after it.
                model.setLanguage(other)
                runCurrent()
                model.setLanguage(initial)
                latestSave.complete(true)
                advanceUntilIdle()
                assertEquals(listOf(other, other, initial), store.writes)
                assertEquals(initial, store.language.value)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun failedSelectionCanBeRetriedAndSystemChoiceSurvivesARecreatedModel() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val rejected = CompletableDeferred(false)
            val retry = CompletableDeferred(true)
            val store = GatedStore(AppLanguage.GERMAN, rejected, retry)
            val system = MutableSystemLocale(AppLanguage.GERMAN)
            val redraws = mutableListOf<AppLanguage>()
            val model = LanguageViewModel(store, system) { redraws += it }
            runCurrent()

            model.setLanguage(AppLanguage.ENGLISH)
            runCurrent()
            assertEquals(AppLanguage.ENGLISH, model.language.value)
            assertEquals(AppLanguage.ENGLISH, system.choice)
            assertEquals(AppLanguage.GERMAN, store.language.value)
            assertTrue(model.persistenceFailed.value)

            val restartedStore = GatedStore(requireNotNull(store.language.value))
            val restarted = LanguageViewModel(restartedStore, system)
            assertEquals(AppLanguage.ENGLISH, restarted.language.value)
            runCurrent()
            assertEquals(AppLanguage.ENGLISH, restartedStore.language.value)
            assertFalse(restarted.persistenceFailed.value)

            model.setLanguage(AppLanguage.ENGLISH)
            runCurrent()
            assertFalse(model.persistenceFailed.value)
            assertEquals(AppLanguage.ENGLISH, store.language.value)
            assertEquals(listOf(AppLanguage.ENGLISH, AppLanguage.ENGLISH), store.writes)
            assertEquals(listOf(AppLanguage.ENGLISH), redraws)

            system.choice = AppLanguage.GERMAN
            model.onSystemLanguageChanged()
            runCurrent()
            assertEquals(AppLanguage.GERMAN, model.language.value)
            assertEquals(AppLanguage.GERMAN, store.language.value)
            assertEquals(listOf(AppLanguage.ENGLISH, AppLanguage.GERMAN), redraws)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class GatedStore(
        initial: AppLanguage,
        vararg results: CompletableDeferred<Boolean>,
    ) : LanguageStore {
        override val language = MutableStateFlow<AppLanguage?>(initial)
        val writes = mutableListOf<AppLanguage>()
        private val pending = ArrayDeque(results.toList())

        override suspend fun save(language: AppLanguage): Boolean {
            writes += language
            val saved = pending.removeFirstOrNull()?.await() ?: true
            if (saved) this.language.value = language
            return saved
        }
    }

    private class MutableSystemLocale(var choice: AppLanguage) : SystemLocaleSync {
        override fun currentProcessLanguage() = choice
        override fun storedInSystem() = choice
        override fun apply(language: AppLanguage) {
            choice = language
        }
    }

    /**
     * The user may pick a language before the stored value has even been read. The answer of that
     * read must not arrive later and undo the choice, which is what the revision guard in the view
     * model is for.
     */
    @Test
    fun aSelectionMadeWhileTheStoredValueIsStillBeingReadIsNotOverwritten() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val storedNow = CompletableDeferred<AppLanguage?>()
            val store = object : LanguageStore {
                override val language: Flow<AppLanguage?> = flow {
                    emit(storedNow.await())
                }

                val saved = mutableListOf<AppLanguage>()

                override suspend fun save(language: AppLanguage): Boolean {
                    saved += language
                    return true
                }
            }
            val model = LanguageViewModel(
                languageStore = store,
                systemLocaleSync = FakeSystemLocaleSync(processLanguage = AppLanguage.ENGLISH),
            )
            runCurrent()

            model.setLanguage(AppLanguage.GERMAN)
            runCurrent()
            storedNow.complete(AppLanguage.ENGLISH)
            advanceUntilIdle()

            assertEquals(AppLanguage.GERMAN, model.language.value)
            assertEquals(
                "the late answer of the initialization read must not store a second language",
                listOf(AppLanguage.GERMAN),
                store.saved,
            )
        } finally {
            Dispatchers.resetMain()
        }
    }
}
