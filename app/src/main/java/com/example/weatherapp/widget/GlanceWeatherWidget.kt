package com.example.weatherapp.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import com.example.weatherapp.R
import com.example.weatherapp.WeatherApplication
import com.example.weatherapp.domain.model.AppLanguage
import com.example.weatherapp.ui.localization.localized
import com.example.weatherapp.ui.localization.clockAwareLocale
import com.example.weatherapp.widget.presentation.WidgetSizeClass
import com.example.weatherapp.widget.presentation.WidgetSizes
import com.example.weatherapp.widget.presentation.WidgetSurface
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import java.util.Locale

abstract class GlanceWeatherWidget : GlanceAppWidget(errorUiLayout = R.layout.widget_unavailable) {

    override val sizeMode: SizeMode = SizeMode.Exact

    final override suspend fun provideGlance(context: Context, id: GlanceId) {
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val container = (context.applicationContext as WeatherApplication).container
        provideWeatherContent(
            context,
            widgetId,
            container.widgetDataProvider.rendering(widgetId),
            container.languageViewModel.language,
        )
    }

    internal suspend fun provideWeatherContent(
        context: Context,
        widgetId: Int,
        weather: Flow<WidgetDataProvider.Rendering>,
        effectiveLanguage: StateFlow<AppLanguage>,
    ): Unit = coroutineScope {
        val rendering = weather.catch { failure ->
            Log.w(TAG, "Could not read widget data", failure)
            emit(WidgetDataProvider.Rendering(null, null))
        }.stateIn(this)

        provideContent {
            val state by rendering.collectAsState()
            // Glance can reuse this composition on update(). Observe language independently of weather.
            val language by effectiveLanguage.collectAsState()
            val locale = context.clockAwareLocale(language)
            val localizedContext = remember(context, language) { context.localized(language) }
            val sizeClass = WidgetSizes.sizeClassFor(LocalSize.current)
            val configuration = state.configuration
            val surface = if (configuration != null) {
                GlanceModifier.clickable(
                    actionStartActivity(WidgetLaunch.intentFor(context, widgetId)),
                )
            } else {
                GlanceModifier
            }
            // Glance resolves every string of the widget here and immediately, in the context it is
            // given. Handing it a context of the selected language is what keeps a translated label
            // and the value next to it in the same language, even in the moment right after the user
            // picked another one.
            CompositionLocalProvider(LocalContext provides localizedContext) {
                WidgetSurface(modifier = surface) {
                    WeatherContent(locale, state.data, sizeClass)
                }
            }
        }
    }

    final override suspend fun onDelete(context: Context, glanceId: GlanceId) {
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        val container = (context.applicationContext as WeatherApplication).container
        container.widgetRefreshCoordinator.onWidgetRemoved(listOf(widgetId))
    }

    override fun onCompositionError(context: Context, glanceId: GlanceId, appWidgetId: Int, throwable: Throwable) {
        // The launcher can remove an instance between Glance composing and publishing its views.
        if (AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId) != null) {
            super.onCompositionError(context, glanceId, appWidgetId, throwable)
        }
    }

    /**
     * Content of the widget, in one language.
     *
     * [locale] is that language for everything that is not a string resource: temperatures,
     * millimetres, clock times and weekday names. String resources resolve in the same language
     * because the composition above was given a context of it, so a label and the number next to it
     * cannot disagree.
     */
    @Composable
    abstract fun WeatherContent(locale: Locale, data: WidgetData?, sizeClass: WidgetSizeClass)

    private companion object {
        const val TAG = "GlanceWeatherWidget"
    }
}

abstract class WeatherWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        if (appWidgetIds.isNotEmpty()) {
            val container = (context.applicationContext as WeatherApplication).container
            container.widgetRefreshCoordinator.onLauncherUpdate()
        }
    }
}
