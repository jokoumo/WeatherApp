package com.example.weatherapp.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/**
 * The formatting rules of both app languages: units, decimal separator, non breaking spaces,
 * thousands grouping, the shape of clock times and dates, weekday names and the en dash
 * placeholder for missing values.
 *
 * Every call states its locale, which is what makes this testable at all: the same value is
 * asserted once as German and once as English on the same machine, so neither the test runner nor
 * the build server can change the outcome.
 */
class WeatherFormatterTest {

    private val formatter = WeatherFormatter
    private val berlin = ZoneId.of("Europe/Berlin")
    private val de = Locale.GERMAN
    private val en = Locale.ENGLISH

    /** Non breaking space between number and unit, as the formatter inserts it. */
    private val nb: String = "\u00A0"

    @Test
    fun `temperature is rounded and keeps the unit`() {
        assertEquals("6$nb°C", formatter.temperature(de, 6.4))
        // Exact halves go to the even value, matching the number format of both languages.
        assertEquals("6$nb°C", formatter.temperature(de, 6.5))
        assertEquals("7$nb°C", formatter.temperature(de, 6.6))
        assertEquals("-3$nb°C", formatter.temperature(de, -3.4))
        assertEquals("6$nb°C", formatter.temperature(en, 6.4))
        assertEquals("-3$nb°C", formatter.temperature(en, -3.4))
    }

    @Test
    fun `temperatures close to zero never render as negative zero`() {
        assertEquals("0$nb°C", formatter.temperature(de, -0.4))
        assertEquals("0", formatter.temperatureValue(de, -0.2))
        assertEquals("-1$nb°C", formatter.temperature(de, -0.6))
        assertEquals("0$nb°C", formatter.temperature(en, -0.4))
        assertEquals("-1$nb°C", formatter.temperature(en, -0.6))
    }

    @Test
    fun `missing values render as en dash instead of a placeholder number`() {
        assertEquals("–", formatter.temperature(de, null))
        assertEquals("–", formatter.temperatureValue(de, null))
        assertEquals("–", formatter.millimetres(de, null))
        assertEquals("–", formatter.percent(de, null as Int?))
        assertEquals("–", formatter.windSpeed(de, null))
        assertEquals("–", formatter.pressure(de, null))
        // A missing value is missing in every language.
        assertEquals("–", formatter.temperature(en, null))
        assertEquals("–", formatter.millimetres(en, null))
        assertEquals("–", formatter.percent(en, null as Int?))
    }

    @Test
    fun `precipitation uses one decimal only for small amounts`() {
        assertEquals("0,4${nb}mm", formatter.millimetres(de, 0.4))
        assertEquals("0${nb}mm", formatter.millimetres(de, 0.0))
        assertEquals("12${nb}mm", formatter.millimetres(de, 12.4))
        // The decimal separator is the one difference the number itself never causes.
        assertEquals("0.4${nb}mm", formatter.millimetres(en, 0.4))
        assertEquals("0${nb}mm", formatter.millimetres(en, 0.0))
        assertEquals("12${nb}mm", formatter.millimetres(en, 12.4))
    }

    @Test
    fun `percent wind speed and pressure use the expected units`() {
        assertEquals("45$nb%", formatter.percent(de, 45))
        assertEquals("11${nb}km/h", formatter.windSpeed(de, 11.2))
        // German grouping separator is a full stop.
        assertEquals("1.013${nb}hPa", formatter.pressure(de, 1013.4))
        assertEquals("45$nb%", formatter.percent(en, 45))
        assertEquals("11${nb}km/h", formatter.windSpeed(en, 11.2))
        // English grouping separator is a comma.
        assertEquals("1,013${nb}hPa", formatter.pressure(en, 1013.4))
    }

    @Test
    fun `clock follows the language`() {
        assertEquals("14:05", formatter.clockTime(de, LocalDateTime.of(2026, 11, 22, 14, 5)))
        assertEquals("00:00", formatter.clockTime(de, LocalDateTime.of(2026, 11, 22, 0, 0)))
        assertEquals("2:05 PM", formatter.clockTime(en, LocalDateTime.of(2026, 11, 22, 14, 5)))
        assertEquals("12:00 AM", formatter.clockTime(en, LocalDateTime.of(2026, 11, 22, 0, 0)))
    }

    @Test
    fun `a clock stated by the device outranks the language`() {
        // The application puts the clock the system settings ask for into the locale itself, so the
        // formatter still receives exactly one argument. German on a 12-hour device and English on a
        // 24-hour device both follow the device.
        assertEquals("2:05 PM", formatter.clockTime(twelveHour(de), LocalDateTime.of(2026, 11, 22, 14, 5)))
        assertEquals("14:05", formatter.clockTime(twentyFourHour(en), LocalDateTime.of(2026, 11, 22, 14, 5)))
        assertEquals("14:05", formatter.clockTime(twentyFourHour(de), LocalDateTime.of(2026, 11, 22, 14, 5)))
        assertEquals("14", formatter.hour(twentyFourHour(en), Instant.parse("2026-11-22T13:00:00Z"), berlin))
        assertEquals("2 PM", formatter.hour(twelveHour(de), Instant.parse("2026-11-22T13:00:00Z"), berlin))
    }

    private fun twelveHour(locale: Locale): Locale =
        Locale.Builder().setLocale(locale).setUnicodeLocaleKeyword("hc", "h12").build()

    private fun twentyFourHour(locale: Locale): Locale =
        Locale.Builder().setLocale(locale).setUnicodeLocaleKeyword("hc", "h23").build()

    @Test
    fun unicodeHourCyclesDistinguishMidnightAndNoon() {
        val midnight = LocalDateTime.of(2026, 11, 22, 0, 5)
        val noon = midnight.plusHours(12)
        val expected = mapOf(
            "h11" to ("0:05 AM" to "0:05 PM"),
            "h12" to ("12:05 AM" to "12:05 PM"),
            "h23" to ("00:05" to "12:05"),
            "h24" to ("24:05" to "12:05"),
        )
        expected.forEach { (cycle, times) ->
            val locale = Locale.forLanguageTag("en-u-example-hc-$cycle")
            assertEquals(times.first, formatter.clockTime(locale, midnight))
            assertEquals(times.second, formatter.clockTime(locale, noon))
        }
    }

    @Test
    fun `instants are rendered in the location time zone including daylight saving`() {
        // Winter time in Europe/Berlin is UTC+1, summer time is UTC+2.
        assertEquals("14:00", formatter.clockTime(de, Instant.parse("2026-11-22T13:00:00Z"), berlin))
        assertEquals("15:00", formatter.clockTime(de, Instant.parse("2026-06-22T13:00:00Z"), berlin))
        assertEquals(
            "Sonntag, 22. November 2026, 12:15",
            formatter.fullDateTime(de, Instant.parse("2026-11-22T11:15:00Z"), berlin),
        )
        assertEquals("3:00 PM", formatter.clockTime(en, Instant.parse("2026-11-22T14:00:00Z"), berlin))
        assertEquals(
            "Sunday, November 22, 2026, 12:15 PM",
            formatter.fullDateTime(en, Instant.parse("2026-11-22T11:15:00Z"), berlin),
        )
    }

    @Test
    fun `clock time with offset separates repeated hours and keeps fractional offsets`() {
        // Both occurrences of 02:00 on the autumn transition day in Europe/Berlin.
        assertEquals(
            "02:00 +02",
            formatter.clockTimeWithOffset(de, Instant.parse("2026-10-25T00:00:00Z"), berlin),
        )
        assertEquals(
            "02:00 +01",
            formatter.clockTimeWithOffset(de, Instant.parse("2026-10-25T01:00:00Z"), berlin),
        )
        // Repeated hour in a zone west of UTC, plus zones with non whole-hour offsets.
        assertEquals(
            "01:00 -04",
            formatter.clockTimeWithOffset(de, Instant.parse("2026-11-01T05:00:00Z"), ZoneId.of("America/New_York")),
        )
        assertEquals(
            "10:00 +05:30",
            formatter.clockTimeWithOffset(de, Instant.parse("2026-11-22T04:30:00Z"), ZoneId.of("Asia/Kolkata")),
        )
        assertEquals(
            "10:00 +05:45",
            formatter.clockTimeWithOffset(de, Instant.parse("2026-11-22T04:15:00Z"), ZoneId.of("Asia/Kathmandu")),
        )
        // The offset stays the same technical marker in English; only the clock time changes.
        assertEquals(
            "2:00 AM +02",
            formatter.clockTimeWithOffset(en, Instant.parse("2026-10-25T00:00:00Z"), berlin),
        )
    }

    @Test
    fun `dates follow the language`() {
        val date = LocalDate.of(2026, 11, 22)
        assertEquals("So., 22. November", formatter.weekdayAndDate(de, date))
        assertEquals("So., 22. Nov.", formatter.weekdayAndShortDate(de, date))
        assertEquals("22.11.", formatter.shortDate(de, date))
        assertEquals("Sonntag, 22. November 2026", formatter.fullDate(de, date))
        assertEquals("So.", formatter.weekday(de, date))
        assertEquals("Sun, November 22", formatter.weekdayAndDate(en, date))
        assertEquals("Sun, Nov 22", formatter.weekdayAndShortDate(en, date))
        assertEquals("Nov 22", formatter.shortDate(en, date))
        assertEquals("Sunday, November 22, 2026", formatter.fullDate(en, date))
        assertEquals("Sun", formatter.weekday(en, date))
    }

    /** The daily detail sheet names the weekday out so the selected day is unmistakable. */
    @Test
    fun `long weekday date omits the year`() {
        assertEquals("Sonntag, 22. November", formatter.fullWeekdayAndDate(de, LocalDate.of(2026, 11, 22)))
        assertEquals("Montag, 30. November", formatter.fullWeekdayAndDate(de, LocalDate.of(2026, 11, 30)))
        assertEquals("Sunday, November 22", formatter.fullWeekdayAndDate(en, LocalDate.of(2026, 11, 22)))
    }

    /**
     * Period ranges are printed as hours only, in the time zone of the location. German spells the
     * word "Uhr" in its own string resource, so the formatter gives a bare number there; English
     * needs the marker next to the hour to be readable on its own.
     */
    @Test
    fun `hour of day is rendered in the location time zone`() {
        assertEquals("06", formatter.hour(de, Instant.parse("2026-11-30T05:00:00Z"), berlin))
        assertEquals("22", formatter.hour(de, Instant.parse("2026-11-30T21:00:00Z"), berlin))
        assertEquals(
            "06",
            formatter.hour(de, Instant.parse("2026-11-30T00:30:00Z"), ZoneId.of("Asia/Kolkata")),
        )
        assertEquals("6 AM", formatter.hour(en, Instant.parse("2026-11-30T05:00:00Z"), berlin))
        assertEquals("10 PM", formatter.hour(en, Instant.parse("2026-11-30T21:00:00Z"), berlin))
    }

    @Test
    fun `temperature range uses a slash for two reported values`() {
        assertEquals("7/12\u00A0\u00B0C", formatter.temperatureRange(de, 7.4, 11.6))
        assertEquals("-3/2\u00A0\u00B0C", formatter.temperatureRange(de, -3.2, 2.1))
        assertEquals("-2/-1\u00A0\u00B0C", formatter.temperatureRange(de, -2.4, -0.6))
        assertEquals("7/7\u00A0\u00B0C", formatter.temperatureRange(de, 7.2, 7.4))
        assertEquals("7\u00A0\u00B0C", formatter.temperatureRange(de, null, 7.2))
        assertEquals("7\u00A0\u00B0C", formatter.temperatureRange(de, 7.2, null))
        assertEquals("\u2013", formatter.temperatureRange(de, null, null))
        // The order of the two values never changes the result.
        assertEquals("7/12\u00A0\u00B0C", formatter.temperatureRange(de, 11.6, 7.4))
        assertEquals("-12/-10\u00A0°C", formatter.temperatureRange(de, -12.0, -10.0))
        assertEquals("0/0\u00A0°C", formatter.temperatureRange(de, 0.0, 0.0))
        assertEquals("0/8\u00A0°C", formatter.temperatureRange(de, -0.0, 8.0))
        assertEquals("1.000/1.200\u00A0°C", formatter.temperatureRange(de, 1000.0, 1200.0))
        // Only the grouping of large numbers changes between the languages; the slash does not.
        assertEquals("7/12\u00A0\u00B0C", formatter.temperatureRange(en, 7.4, 11.6))
        assertEquals("1,000/1,200\u00A0°C", formatter.temperatureRange(en, 1000.0, 1200.0))
    }

    @Test
    fun `durations use hours and minutes`() {
        assertEquals("6 h 12 min", formatter.duration(de, 22_320))
        assertEquals("1 h", formatter.duration(de, 3_600))
        assertEquals("20 min", formatter.duration(de, 1_200))
        assertEquals("–", formatter.duration(de, null))
        assertEquals("0 min", formatter.duration(de, 0))
        assertEquals("6 h 12 min", formatter.duration(en, 22_320))
        assertEquals("1 h", formatter.duration(en, 3_600))
    }

    @Test
    fun `relative age of data is phrased in the language`() {
        val now = Instant.parse("2026-11-22T12:00:00Z")
        assertEquals("gerade eben", formatter.relativeTime(de, now.minusSeconds(30), now))
        assertEquals("vor 1 Minute", formatter.relativeTime(de, now.minusSeconds(60), now))
        assertEquals("vor 12 Minuten", formatter.relativeTime(de, now.minusSeconds(12 * 60), now))
        assertEquals("vor 1 Stunde", formatter.relativeTime(de, now.minusSeconds(3600), now))
        assertEquals("vor 3 Stunden", formatter.relativeTime(de, now.minusSeconds(3 * 3600), now))
        assertEquals("gestern", formatter.relativeTime(de, now.minusSeconds(26 * 3600), now))
        assertEquals("vor 4 Tagen", formatter.relativeTime(de, now.minusSeconds(4 * 24 * 3600), now))
        // English puts the unit before the marker and keeps the one/other plural distinction.
        assertEquals("just now", formatter.relativeTime(en, now.minusSeconds(30), now))
        assertEquals("1 minute ago", formatter.relativeTime(en, now.minusSeconds(60), now))
        assertEquals("12 minutes ago", formatter.relativeTime(en, now.minusSeconds(12 * 60), now))
        assertEquals("1 hour ago", formatter.relativeTime(en, now.minusSeconds(3600), now))
        assertEquals("3 hours ago", formatter.relativeTime(en, now.minusSeconds(3 * 3600), now))
        assertEquals("yesterday", formatter.relativeTime(en, now.minusSeconds(26 * 3600), now))
        assertEquals("4 days ago", formatter.relativeTime(en, now.minusSeconds(4 * 24 * 3600), now))
    }

    @Test
    fun `wind direction uses a sixteen point compass`() {
        assertEquals("N", formatter.windDirectionLabel(de, 0.0))
        assertEquals("N", formatter.windDirectionLabel(de, 350.0))
        assertEquals("NNO", formatter.windDirectionLabel(de, 22.0))
        assertEquals("O", formatter.windDirectionLabel(de, 90.0))
        assertEquals("S", formatter.windDirectionLabel(de, 180.0))
        assertEquals("W", formatter.windDirectionLabel(de, 270.0))
        assertEquals("NNW", formatter.windDirectionLabel(de, 337.0))
        // Negative and over-360 values are normalised.
        assertEquals("W", formatter.windDirectionLabel(de, -90.0))
        assertEquals("S", formatter.windDirectionLabel(de, 540.0))
        assertEquals(null, formatter.windDirectionLabel(de, null))
        assertEquals(null, formatter.windDirectionLabel(de, Double.NaN))
        // English names the same points differently: east is "E", not "O".
        assertEquals("E", formatter.windDirectionLabel(en, 90.0))
        assertEquals("NNE", formatter.windDirectionLabel(en, 22.0))
        assertEquals("NNW", formatter.windDirectionLabel(en, 337.0))
        assertEquals("W", formatter.windDirectionLabel(en, -90.0))
        assertEquals(null, formatter.windDirectionLabel(en, null))
    }

    @Test
    fun `wind direction combines label and degrees`() {
        assertEquals("N (350°)", formatter.windDirection(de, 350.0))
        assertEquals("S (180°)", formatter.windDirection(de, 180.4))
        assertEquals("–", formatter.windDirection(de, null))
        assertEquals("N (350°)", formatter.windDirection(en, 350.0))
        assertEquals("E (90°)", formatter.windDirection(en, 90.0))
        assertEquals("–", formatter.windDirection(en, null))
    }
}
