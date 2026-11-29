package com.example.weatherapp.localization

import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.weatherapp.domain.WeatherFormatter
import com.example.weatherapp.domain.model.AppLanguage
import com.example.weatherapp.ui.localization.clockAwareLocale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/**
 * Formatting as it happens on a device, not on the test JVM.
 *
 * The unit tests state the shapes of both languages; this test checks them against the device's own
 * locale data and - the part a JVM cannot answer - against the clock the device is set to.
 */
@RunWith(AndroidJUnit4::class)
class LocalizedFormattingTest {

    private val zone = ZoneId.of("Europe/Berlin")

    /** 2026-11-28, a Saturday, at half past two in the afternoon - local, so the hour is unambiguous. */
    private val date = LocalDate.of(2026, 11, 28)

    private val afternoon = LocalDateTime.of(2026, 11, 28, 14, 30).atZone(zone).toInstant()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun namesAndNumbersReadInTheirOwnLanguageOnTheDevice() {
        assertEquals("Sa., 28. November", WeatherFormatter.weekdayAndDate(Locale.GERMAN, date))
        assertEquals("Sat, November 28", WeatherFormatter.weekdayAndDate(Locale.ENGLISH, date))
        assertEquals("Samstag, 28. November", WeatherFormatter.fullWeekdayAndDate(Locale.GERMAN, date))
        assertEquals("Saturday, November 28", WeatherFormatter.fullWeekdayAndDate(Locale.ENGLISH, date))
        assertEquals("Samstag, 28. November 2026", WeatherFormatter.fullDate(Locale.GERMAN, date))
        assertEquals("Saturday, November 28, 2026", WeatherFormatter.fullDate(Locale.ENGLISH, date))

        assertEquals("0,5 mm", WeatherFormatter.millimetres(Locale.GERMAN, 0.5))
        assertEquals("0.5 mm", WeatherFormatter.millimetres(Locale.ENGLISH, 0.5))
        assertEquals("1.013 hPa", WeatherFormatter.pressure(Locale.GERMAN, 1013.0))
        assertEquals("1,013 hPa", WeatherFormatter.pressure(Locale.ENGLISH, 1013.0))

        assertEquals("O", WeatherFormatter.windDirectionLabel(Locale.GERMAN, 90.0))
        assertEquals("E", WeatherFormatter.windDirectionLabel(Locale.ENGLISH, 90.0))

        val degree = "7/15 °C"
        assertEquals(degree, WeatherFormatter.temperatureRange(Locale.GERMAN, 7.4, 14.6))
        assertEquals(degree, WeatherFormatter.temperatureRange(Locale.ENGLISH, 7.4, 14.6))
    }

    /**
     * A device that names a 12- or 24-hour clock has the last word, in both languages; a device that
     * states nothing leaves the convention of the language in charge. The emulator is exercised in
     * both states (`settings put system time_12_24 12` and `24`).
     */
    @Test
    fun clockTimesFollowTheClockTheDeviceIsSetTo() {
        val statedByTheDevice = Settings.System.getString(
            context.contentResolver,
            Settings.System.TIME_12_24,
        )
        val twentyFourHour = when (statedByTheDevice) {
            "24" -> true
            "12" -> false
            else -> null
        }

        val german = context.clockAwareLocale(AppLanguage.GERMAN)
        val english = context.clockAwareLocale(AppLanguage.ENGLISH)
        val expectedCycle = when (twentyFourHour) {
            true -> "h23"
            false -> "h12"
            null -> null
        }
        assertEquals(expectedCycle, german.getUnicodeLocaleType("hc"))
        assertEquals(expectedCycle, english.getUnicodeLocaleType("hc"))

        assertEquals(
            "German clock on a device stating '$statedByTheDevice'",
            if (twentyFourHour == false) "2:30 PM" else "14:30",
            WeatherFormatter.clockTime(german, afternoon, zone),
        )
        assertEquals(
            "English clock on a device stating '$statedByTheDevice'",
            if (twentyFourHour == true) "14:30" else "2:30 PM",
            WeatherFormatter.clockTime(english, afternoon, zone),
        )
    }

    /** A clock time and a date together, as the current-weather card shows them. */
    @Test
    fun theCombinedDateAndTimeCarriesBothTheLanguageAndTheClockOfTheDevice() {
        val combined = WeatherFormatter.fullDateTime(AppLanguage.GERMAN.locale, afternoon, zone)
        val clock = WeatherFormatter.clockTime(Locale.GERMAN, afternoon, zone)

        assertEquals("Samstag, 28. November 2026, $clock", combined)
    }
}
