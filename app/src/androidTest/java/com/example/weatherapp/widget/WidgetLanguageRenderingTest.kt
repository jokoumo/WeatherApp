package com.example.weatherapp.widget

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.runComposition
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.weatherapp.R
import com.example.weatherapp.data.local.ForecastCacheStore
import com.example.weatherapp.data.local.RoomForecastCacheStore
import com.example.weatherapp.data.local.WeatherDatabase
import com.example.weatherapp.data.remote.ForecastMapper
import com.example.weatherapp.data.remote.dto.CurrentDto
import com.example.weatherapp.data.remote.dto.DailyDto
import com.example.weatherapp.data.remote.dto.ForecastResponseDto
import com.example.weatherapp.data.remote.dto.HourlyDto
import com.example.weatherapp.data.repository.LocationRepository
import com.example.weatherapp.data.repository.WeatherRepository
import com.example.weatherapp.domain.model.AppLanguage
import com.example.weatherapp.domain.model.SavedLocation
import com.example.weatherapp.testing.EmptyGeocodingApi
import com.example.weatherapp.testing.FixedSystemLocaleSync
import com.example.weatherapp.testing.InMemoryLanguageStore
import com.example.weatherapp.testing.InMemorySettingsStore
import com.example.weatherapp.testing.OfflineForecastApi
import com.example.weatherapp.ui.localization.localized
import com.example.weatherapp.ui.settings.LanguageViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalGlanceApi::class)
@RunWith(AndroidJUnit4::class)
class WidgetLanguageRenderingTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val now = Instant.parse("2026-11-28T14:30:00Z")
    private val specs = listOf(
        Spec(CurrentWeatherWidget(), R.string.weather_overcast, 161, 6.0, "6 °C"),
        Spec(DayPeriodWidget(), R.string.day_period_afternoon, 340, 12.0, "12/12 °C"),
        Spec(ThreeDayWidget(), R.string.widget_day_today, 340, 18.0, "1/18 °C"),
    )

    @Test
    fun liveCompositionsTranslateCachedForecastsAndKeepTheirLocations() =
        verifyTranslations(cached = true)

    @Test
    fun liveCompositionsTranslateWithoutWeatherEvenWhenSavingTheLanguageFails() =
        verifyTranslations(cached = false)

    private fun verifyTranslations(cached: Boolean) = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, WeatherDatabase::class.java).build()
        try {
            val roomCache = RoomForecastCacheStore(database.forecastCacheDao())
            val cacheReads = AtomicInteger()
            val cache = object : ForecastCacheStore by roomCache {
                override suspend fun find(locationId: String) = roomCache.find(locationId).also {
                    cacheReads.incrementAndGet()
                }
            }
            val api = OfflineForecastApi()
            val configStore = TestConfigurations()
            val configRepository = WidgetConfigRepository(configStore)
            val mapper = ForecastMapper()
            val clock = Clock.fixed(now, ZoneOffset.UTC)
            val provider = WidgetDataProvider(
                LocationRepository(InMemorySettingsStore(), EmptyGeocodingApi()),
                WeatherRepository(api, cache, mapper, clock),
                configRepository,
                clock,
            )
            val languageStore = InMemoryLanguageStore(AppLanguage.GERMAN, failSave = !cached)
            val model = withContext(Dispatchers.Main) {
                LanguageViewModel(
                    languageStore,
                    FixedSystemLocaleSync(AppLanguage.GERMAN, AppLanguage.GERMAN),
                )
            }
            val configurations = specs.mapIndexed { index, spec ->
                val location = SavedLocation("offline-$index", "Offline place $index", 52.0 + index, 13.0)
                WidgetConfiguration(index + 31, WidgetLocationMode.FIXED, location).also {
                    if (cached) cache.save(location.id, now, mapper.encode(forecast(spec.temperature)))
                }
            }
            configStore.saveAll(configurations)

            val sessions = specs.zip(configurations).map { (spec, config) ->
                startSession(spec, config, provider, model)
            }
            suspend fun checkLanguage(expected: AppLanguage) {
                sessions.forEach { it.awaitLanguage(expected, cached) }
            }
            try {
                checkLanguage(AppLanguage.GERMAN)
                repeat(2) {
                    withContext(Dispatchers.Main) { model.setLanguage(AppLanguage.ENGLISH) }
                    checkLanguage(AppLanguage.ENGLISH)
                    assertEquals(if (cached) AppLanguage.ENGLISH else AppLanguage.GERMAN, languageStore.state.value)
                    assertEquals(!cached, model.persistenceFailed.value)
                    withContext(Dispatchers.Main) { model.setLanguage(AppLanguage.GERMAN) }
                    checkLanguage(AppLanguage.GERMAN)
                }
                assertEquals(configurations.size, cacheReads.get())
                assertEquals(configurations.associateBy { it.widgetId }, configRepository.currentConfigurations())
            } finally {
                sessions.forEach { it.job.cancelAndJoin() }
            }

            // A fresh composition reads the effective language and the same widget ID from storage.
            withContext(Dispatchers.Main) { model.setLanguage(AppLanguage.ENGLISH) }
            val recreated = startSession(specs.last(), configurations.last(), provider, model)
            try {
                recreated.awaitLanguage(AppLanguage.ENGLISH, cached)
            } finally {
                recreated.job.cancelAndJoin()
            }
            assertEquals(configurations.size + 1, cacheReads.get())
            assertEquals(0, api.callCount)
        } finally {
            database.close()
        }
        Unit
    }

    private fun CoroutineScope.startSession(
        spec: Spec,
        config: WidgetConfiguration,
        provider: WidgetDataProvider,
        model: LanguageViewModel,
    ): Session {
        // The unmanaged Glance host produces real RemoteViews without a launcher or scheduling work.
        val widget = object : GlanceAppWidget() {
            override val sizeMode = spec.widget.sizeMode
            override suspend fun provideGlance(context: Context, id: GlanceId) {
                spec.widget.provideWeatherContent(context, config.widgetId, provider.rendering(config.widgetId), model.language)
            }
        }
        val texts = Channel<List<String>>(Channel.CONFLATED)
        val job = launch(Dispatchers.Main) {
            widget.runComposition(context, sizes = listOf(DpSize(spec.width.dp, 240.dp))).collect { remoteViews ->
                texts.send(remoteViews.apply(context, FrameLayout(context)).visibleText())
            }
        }
        return Session(job, texts, spec, requireNotNull(config.fixedLocation).name)
    }

    private suspend fun Session.awaitLanguage(language: AppLanguage, cached: Boolean) {
        val label = if (cached) spec.label else R.string.widget_no_data
        val expected = context.localized(language).getString(label)
        val other = AppLanguage.entries.single { it != language }
        val previous = context.localized(other).getString(label)
        withTimeout(10_000) {
            var visible = texts.receive()
            while (expected !in visible) visible = texts.receive()
            assertTrue("Expected $location in $visible", location in visible)
            if (cached) assertTrue("Expected ${spec.renderedTemperature} in $visible", spec.renderedTemperature in visible)
            assertFalse("Found stale text $previous in $visible", previous in visible)
            assertEquals(1, visible.count { it.startsWith("Offline place ") })
        }
    }

    private fun View.visibleText(): List<String> = when {
        visibility != View.VISIBLE -> emptyList()
        this is TextView -> listOf(text.toString())
        this is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).visibleText() }
        else -> emptyList()
    }

    private fun forecast(temperature: Double): ForecastResponseDto {
        val start = Instant.parse("2026-11-28T00:00:00Z").epochSecond
        return ForecastResponseDto(
            timezone = "UTC",
            current = CurrentDto(time = now.epochSecond.toString(), temperature = temperature, weatherCode = 3),
            hourly = HourlyDto(
                time = List(96) { (start + it * 3600).toString() },
                temperature = List(96) { temperature },
                weatherCode = List(96) { 3 },
            ),
            daily = DailyDto(
                time = List(4) { (start + it * 86400).toString() },
                temperatureMin = List(4) { 1.0 },
                temperatureMax = List(4) { temperature },
                weatherCode = List(4) { 3 },
            ),
        )
    }

    private data class Spec(
        val widget: GlanceWeatherWidget,
        val label: Int,
        val width: Int,
        val temperature: Double,
        val renderedTemperature: String,
    )

    private data class Session(
        val job: Job,
        val texts: Channel<List<String>>,
        val spec: Spec,
        val location: String,
    )

    private class TestConfigurations : WidgetConfigStore {
        override val configurations = MutableStateFlow<Map<Int, WidgetConfiguration>>(emptyMap())

        override suspend fun saveAll(configurations: Collection<WidgetConfiguration>) {
            this.configurations.value += configurations.associateBy { it.widgetId }
        }

        override suspend fun remove(widgetIds: Collection<Int>) {
            configurations.value -= widgetIds.toSet()
        }
    }
}
