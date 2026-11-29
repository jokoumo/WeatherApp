package com.example.weatherapp.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import com.example.weatherapp.data.local.DataStoreLanguageStore
import com.example.weatherapp.data.local.DataStoreSettingsStore
import com.example.weatherapp.data.local.DataStoreThemeStore
import com.example.weatherapp.data.local.ForecastCacheStore
import com.example.weatherapp.data.local.LanguageStore
import com.example.weatherapp.data.local.LocaleManagerSystemLocaleSync
import com.example.weatherapp.data.local.RoomForecastCacheStore
import com.example.weatherapp.data.local.SettingsStore
import com.example.weatherapp.data.local.SystemLocaleSync
import com.example.weatherapp.data.local.ThemeStore
import com.example.weatherapp.data.local.WeatherDatabase
import com.example.weatherapp.data.remote.ForecastMapper
import com.example.weatherapp.data.remote.NetworkModule
import com.example.weatherapp.data.remote.OpenMeteoForecastApi
import com.example.weatherapp.data.remote.OpenMeteoGeocodingApi
import com.example.weatherapp.data.repository.LocationRepository
import com.example.weatherapp.data.repository.WeatherRepository
import com.example.weatherapp.ui.MainViewModel
import com.example.weatherapp.ui.settings.AppearanceViewModel
import com.example.weatherapp.ui.settings.LanguageViewModel
import com.example.weatherapp.widget.DataStoreWidgetConfigStore
import com.example.weatherapp.widget.WidgetConfigRepository
import com.example.weatherapp.widget.WidgetConfigStore
import com.example.weatherapp.widget.WidgetDataProvider
import com.example.weatherapp.widget.WidgetRefreshCoordinator
import okhttp3.OkHttpClient

/**
 * Manual dependency container created once by [com.example.weatherapp.WeatherApplication].
 *
 * A dependency injection framework is not needed for this app size; constructing the object
 * graph here keeps it explicit and keeps every class testable through its constructor.
 */
class AppContainer(private val context: Context) {

    /** Application context, so the widget layer can schedule work without holding an activity. */
    val applicationContext: Context = context.applicationContext

    private val httpClient: OkHttpClient by lazy { NetworkModule.createHttpClient() }

    val forecastApi: OpenMeteoForecastApi by lazy {
        NetworkModule.createForecastApi(httpClient, NetworkModule.json)
    }

    val geocodingApi: OpenMeteoGeocodingApi by lazy {
        NetworkModule.createGeocodingApi(httpClient, NetworkModule.json)
    }

    val forecastMapper: ForecastMapper by lazy { ForecastMapper(NetworkModule.json) }

    private val database: WeatherDatabase by lazy {
        Room.databaseBuilder(context.applicationContext, WeatherDatabase::class.java, DATABASE_NAME)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
    }

    val forecastCacheStore: ForecastCacheStore by lazy {
        RoomForecastCacheStore(database.forecastCacheDao())
    }

    /**
     * Exactly one DataStore instance per file: creating a second one for the same file is an
     * error, so the settings and the theme store share this single instance and each of them
     * only writes its own keys. Declared before both stores, because the container initialises
     * its members in the order they appear in this class.
     */
    private val preferencesDataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(
            produceFile = { context.applicationContext.preferencesDataStoreFile(PREFERENCES_NAME) },
        )
    }

    val settingsStore: SettingsStore by lazy {
        DataStoreSettingsStore(preferencesDataStore, NetworkModule.json)
    }

    val themeStore: ThemeStore by lazy {
        DataStoreThemeStore(preferencesDataStore)
    }

    /** Third preference in the same file: the language, with a key of its own. */
    private val languageStore: LanguageStore by lazy {
        DataStoreLanguageStore(preferencesDataStore)
    }

    /**
     * Bridge to the per-app language Android keeps for this application. The app writes the mirror
     * and reads the choice the user may have made in the system settings; the stored preference in
     * [languageStore] stays the authority.
     */
    private val systemLocaleSync: SystemLocaleSync by lazy {
        LocaleManagerSystemLocaleSync(applicationContext)
    }

    /**
     * Appearance state, created while the application starts, not when the first screen asks for it:
     * the stored theme is then already on its way before the first frame, so a pinned light or dark
     * choice does not briefly show the system scheme. The instance is application scoped, which also
     * keeps the appearance state alive across activity recreation.
     */
    val appearanceViewModel: AppearanceViewModel = AppearanceViewModel(themeStore)

    /**
     * Language state, created for the same reason and with the same lifetime as the appearance: the
     * language is what every string resource of the first frame is resolved in, so it has to be on
     * its way before that frame exists.
     *
     * [LanguageViewModel.languageApplied] redraws the widgets from the data they already have. A
     * language change is a presentation change, so no forecast is requested for it and no widget
     * configuration is touched.
     */
    val languageViewModel: LanguageViewModel = LanguageViewModel(
        languageStore = languageStore,
        systemLocaleSync = systemLocaleSync,
        languageApplied = { _ -> widgetRefreshCoordinator.updateWidgetViews() },
    )

    val locationRepository: LocationRepository by lazy {
        LocationRepository(settingsStore, geocodingApi, forecastMapper)
    }

    val weatherRepository: WeatherRepository by lazy {
        WeatherRepository(forecastApi, forecastCacheStore, forecastMapper)
    }

    /**
     * Second DataStore file, for the widget configurations. It has to be a separate instance because
     * the widget ids change as often as the user rearranges their home screen, and a repair of that
     * file must never touch the saved locations. One instance per file still holds: the settings store
     * and the theme store share the first file, the widget store owns this one.
     */
    private val widgetPreferencesDataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(
            produceFile = { context.applicationContext.preferencesDataStoreFile(WIDGET_PREFERENCES_NAME) },
        )
    }

    val widgetConfigStore: WidgetConfigStore by lazy {
        DataStoreWidgetConfigStore(widgetPreferencesDataStore, NetworkModule.json)
    }

    val widgetConfigRepository: WidgetConfigRepository by lazy {
        WidgetConfigRepository(widgetConfigStore)
    }

    val widgetDataProvider: WidgetDataProvider by lazy {
        WidgetDataProvider(locationRepository, weatherRepository, widgetConfigRepository)
    }

    /** Scheduling and redrawing of the widgets, shared by every entry point that triggers a refresh. */
    val widgetRefreshCoordinator: WidgetRefreshCoordinator by lazy {
        WidgetRefreshCoordinator(this)
    }

    val mainViewModelFactory: ViewModelProvider.Factory by lazy {
        viewModelFactory {
            initializer {
                MainViewModel(
                    locationRepository = locationRepository,
                    weatherRepository = weatherRepository,
                    widgetRetainedLocationIds = { widgetConfigRepository.fixedLocationIds() },
                    widgetUpdateRequested = { widgetRefreshCoordinator.requestWidgetUpdate() },
                )
            }
        }
    }

    /**
     * Names of the two storage files. They are visible inside the module because the backup rules
     * have to name exactly these files: the test for the backup configuration compares the rules
     * with the paths the application really writes.
     */
    internal companion object {
        const val DATABASE_NAME = "weather-cache"
        const val PREFERENCES_NAME = "weather-settings"
        const val WIDGET_PREFERENCES_NAME = "widget-configurations"
    }
}
