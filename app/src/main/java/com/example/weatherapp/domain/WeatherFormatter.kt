package com.example.weatherapp.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Locale-sensitive formatting for every weather value: Celsius, km/h, millimetres, clock times and
 * dates.
 *
 * The locale is an **argument of every call**, never a global. That is what makes the formatting
 * testable - a unit test states the language it expects and cannot be influenced by the machine it
 * runs on - and what keeps formatting and weather apart: the calculations never look at a locale,
 * and the formatter never looks at a weather value it has to interpret.
 *
 * Which locale belongs to which language is decided once, in
 * [com.example.weatherapp.domain.model.AppLanguage]; everything that formats reads it from there.
 * The two languages differ in three ways and only in these:
 *
 * - **numbers**: the decimal separator (English `0.5 mm`, German `0,5 mm`) and digit grouping,
 *   both taken from the platform's own data for the locale;
 * - **names**: weekdays, months and compass points, likewise from the platform;
 * - **clock and date shape**: English writes `Nov 28` and `2:30 PM`, German `28.11.` and `14:30`.
 *   The shapes themselves are stated here as patterns rather than looked up in locale data, so the
 *   same string comes out of a phone, a unit test and a build server. Only *which* clock a language
 *   is read on - 12-hour or 24-hour - is asked of the platform, because that is where a user's own
 *   12/24-hour setting lives.
 *
 * The few words that belong to formatting instead of to a screen (the age of a response, "yesterday")
 * are held in [Words] next to the logic that chooses between them, including the one/other plural
 * form both languages have. Everything a screen shows stays a string resource.
 */
object WeatherFormatter {

    private const val MISSING = "\u2013" // en dash
    private const val NBSP = "\u00A0"

    /** Cached because a widget render formats the same language hundreds of times per update. */
    private val patternsByLocale = ConcurrentHashMap<Locale, Patterns>()

    private fun patterns(locale: Locale): Patterns =
        patternsByLocale.getOrPut(locale) { Patterns(locale) }

    /** Temperature without decimals, for example "12 °C". */
    fun temperature(locale: Locale, celsius: Double?): String =
        if (celsius == null) MISSING else patterns(locale).integer.format(round(celsius)) + NBSP + "\u00B0C"

    /** Temperature value without unit, for example "-3". */
    fun temperatureValue(locale: Locale, celsius: Double?): String =
        if (celsius == null) MISSING else patterns(locale).integer.format(round(celsius))

    /** Two reported extrema share one unit. A single reported value is printed on its own. */
    fun temperatureRange(locale: Locale, minCelsius: Double?, maxCelsius: Double?): String {
        if (minCelsius == null && maxCelsius == null) return MISSING
        if (minCelsius == null) return temperature(locale, maxCelsius)
        if (maxCelsius == null) return temperature(locale, minCelsius)
        val lower = minOf(minCelsius, maxCelsius)
        val upper = maxOf(minCelsius, maxCelsius)
        return temperatureValue(locale, lower) + "/" + temperature(locale, upper)
    }

    /** Precipitation amount, one decimal for small amounts, for example "1,4 mm". */
    fun millimetres(locale: Locale, value: Double?): String {
        if (value == null) return MISSING
        val format = patterns(locale)
        val formatted = if (kotlin.math.abs(value) < 10) format.oneDecimal.format(value)
        else format.integer.format(value)
        return formatted + NBSP + "mm"
    }

    fun percent(locale: Locale, value: Int?): String =
        if (value == null) MISSING else patterns(locale).integer.format(value) + NBSP + "%"

    fun percent(locale: Locale, value: Double?): String =
        if (value == null) MISSING else patterns(locale).integer.format(round(value)) + NBSP + "%"

    fun windSpeed(locale: Locale, kilometresPerHour: Double?): String =
        if (kilometresPerHour == null) MISSING
        else patterns(locale).integer.format(round(kilometresPerHour)) + NBSP + "km/h"

    fun pressure(locale: Locale, hectopascal: Double?): String =
        if (hectopascal == null) MISSING
        else patterns(locale).integer.format(round(hectopascal)) + NBSP + "hPa"

    /** Clock time of an instant in the given zone, in the shape the language is read in. */
    fun clockTime(locale: Locale, instant: Instant, zoneId: ZoneId): String =
        patterns(locale).time.format(instant.atZone(zoneId))

    /**
     * Hour of day of an instant in the given zone, for example "22" - used by period ranges, where
     * German adds the word "Uhr" through its own resource and English spells the hour out
     * ("6 AM") because a bare number would be ambiguous there.
     */
    fun hour(locale: Locale, instant: Instant, zoneId: ZoneId): String =
        patterns(locale).hour.format(instant.atZone(zoneId))

    fun clockTime(locale: Locale, localDateTime: LocalDateTime): String =
        patterns(locale).time.format(localDateTime)

    /**
     * Clock time with a compact UTC offset, for example "02:00 +02". Used when one clock time
     * occurs twice in the hourly window because a daylight saving transition repeated a local
     * hour, so both occurrences stay distinguishable. Offsets that are not whole hours keep
     * their minutes, for example "+05:30".
     */
    fun clockTimeWithOffset(locale: Locale, instant: Instant, zoneId: ZoneId): String {
        val minutes = zoneId.rules.getOffset(instant).totalSeconds / 60
        val sign = if (minutes >= 0) "+" else "-"
        val absolute = kotlin.math.abs(minutes)
        val hours = (absolute / 60).toString().padStart(2, '0')
        val offset = if (absolute % 60 == 0) {
            "$sign$hours"
        } else {
            "$sign$hours:${(absolute % 60).toString().padStart(2, '0')}"
        }
        return "${clockTime(locale, instant, zoneId)} $offset"
    }

    /** "Donnerstag, 22. November" and "Thu, November 22" */
    fun weekdayAndDate(locale: Locale, date: LocalDate): String = patterns(locale).weekdayDate.format(date)

    /** Weekday written out with the date, used by the daily detail sheet. */
    fun fullWeekdayAndDate(locale: Locale, date: LocalDate): String =
        patterns(locale).longWeekdayDate.format(date)

    /** "Do., 22. Nov." and "Thu, Nov 22" */
    fun weekdayAndShortDate(locale: Locale, date: LocalDate): String =
        patterns(locale).weekdayShortDate.format(date)

    /** "28.11." and "Nov 28" */
    fun shortDate(locale: Locale, date: LocalDate): String = patterns(locale).shortDate.format(date)

    /** "Donnerstag, 22. November 2026" and "Thursday, November 22, 2026" */
    fun fullDate(locale: Locale, date: LocalDate): String = patterns(locale).fullDate.format(date)

    /** "Donnerstag, 22. November 2026, 14:35" */
    fun fullDateTime(locale: Locale, instant: Instant, zoneId: ZoneId): String =
        patterns(locale).dateTime.format(instant.atZone(zoneId))

    /** Short localized weekday name, for example "Do." or "Thu". */
    fun weekday(locale: Locale, date: LocalDate): String =
        date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)

    /** Duration in seconds rendered as "6 h 12 min"; null stays empty. The units are the same in both languages. */
    fun duration(locale: Locale, seconds: Long?): String {
        if (seconds == null || seconds < 0) return MISSING
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val words = patterns(locale).words
        return when {
            hours > 0 && minutes > 0 -> "$hours ${words.hoursShort} $minutes ${words.minutesShort}"
            hours > 0 -> "$hours ${words.hoursShort}"
            else -> "$minutes ${words.minutesShort}"
        }
    }

    /** Human readable age of data, for example "vor 12 Minuten" or "12 minutes ago". */
    fun relativeTime(locale: Locale, fetchedAt: Instant, now: Instant): String {
        val age = Duration.between(fetchedAt, now).abs()
        val words = patterns(locale).words
        val minutes = age.toMinutes()
        val hours = age.toHours()
        return when {
            age.seconds < 60 -> words.justNow
            minutes == 1L -> words.ago(1, words.minute, words.minutes)
            minutes < 60 -> words.ago(minutes, words.minute, words.minutes)
            hours == 1L -> words.ago(1, words.hour, words.hours)
            hours < 24 -> words.ago(hours, words.hour, words.hours)
            age.toDays() == 1L -> words.yesterday
            else -> words.ago(age.toDays(), words.day, words.days)
        }
    }

    /** Sixteen point compass label for a wind direction in degrees, named in the given language. */
    fun windDirectionLabel(locale: Locale, degrees: Double?): String? {
        if (degrees == null || degrees.isNaN()) return null
        val normalized = ((degrees % 360.0) + 360.0) % 360.0
        val index = (((normalized + 11.25) % 360.0) / 22.5).toInt() % 16
        return patterns(locale).compassLabels[index]
    }

    /** Wind direction as label and degrees, for example "SW (225\u00B0)" or "SW (225\u00B0)". */
    fun windDirection(locale: Locale, degrees: Double?): String {
        val label = windDirectionLabel(locale, degrees) ?: return MISSING
        return "$label (${patterns(locale).integer.format(round(degrees!!))}\u00B0)"
    }

    /**
     * Rounds to the nearest integer, with exact halves going to the even value, which is what the
     * integer format of every locale does as well. Negative zero is normalised so that -0,4 \u00B0C
     * is shown as "0 \u00B0C" instead of "-0 \u00B0C".
     */
    private fun round(value: Double): Double {
        val rounded = kotlin.math.round(value)
        return if (rounded == 0.0) 0.0 else rounded
    }

    /**
     * The words formatting itself needs, in one language. [ago] puts them in the order that
     * language reads: German says "vor 5 Minuten", English says "5 minutes ago". The one/other
     * pair is the plural rule both languages have.
     */
    private class Words(
        val justNow: String,
        val yesterday: String,
        val minute: String,
        val minutes: String,
        val hour: String,
        val hours: String,
        val day: String,
        val days: String,
        val hoursShort: String,
        val minutesShort: String,
        private val before: String?,
        private val after: String?,
    ) {
        fun ago(amount: Long, singular: String, plural: String): String {
            val unit = if (amount == 1L) singular else plural
            return when {
                before != null -> "$before $amount $unit"
                else -> "$amount $unit $after"
            }
        }
    }

    private val germanWords = Words(
        justNow = "gerade eben",
        yesterday = "gestern",
        minute = "Minute",
        minutes = "Minuten",
        hour = "Stunde",
        hours = "Stunden",
        day = "Tag",
        days = "Tagen",
        hoursShort = "h",
        minutesShort = "min",
        before = "vor",
        after = null,
    )

    private val englishWords = Words(
        justNow = "just now",
        yesterday = "yesterday",
        minute = "minute",
        minutes = "minutes",
        hour = "hour",
        hours = "hours",
        day = "day",
        days = "days",
        hoursShort = "h",
        minutesShort = "min",
        before = null,
        after = "ago",
    )

    /**
     * Patterns of one language. The clock and date shapes are written out instead of being looked up
     * in locale data, because the same output has to come out of a phone, a unit test and a build
     * server; the separators and the names of days and months *are* taken from the platform.
     */
    private class Patterns(locale: Locale) {
        private val german = locale.language == "de"

        /**
         * Whether this language is read on a 24-hour clock.
         *
         * A locale can be told which clock to use - the application writes the device's own 12/24-hour
         * setting into it, see [com.example.weatherapp.ui.localization.clockAwareLocale] - and that
         * instruction wins. Without it the platform answers the question, by formatting an afternoon
         * time and looking for a marker, which is the convention of the language where no setting
         * speaks up. Asked once per locale, which is what keeps the shapes below, and therefore the
         * output of a phone, a unit test and a build server, stated explicitly.
         */
        private val twentyFourHour = when (requestedHourCycle(locale)) {
            HOUR_CYCLE_TWELVE -> false
            HOUR_CYCLE_TWENTY_FOUR, HOUR_CYCLE_TWENTY_FOUR_ALT -> true
            else -> prefersTwentyFourHour(locale)
        }

        val time: DateTimeFormatter = formatter(if (twentyFourHour) "HH:mm" else "h:mm a", locale)
        val hour: DateTimeFormatter = formatter(if (twentyFourHour) "HH" else "h a", locale)
        val weekdayDate: DateTimeFormatter =
            formatter(if (german) "EEE, d. MMMM" else "EEE, MMMM d", locale)
        val longWeekdayDate: DateTimeFormatter =
            formatter(if (german) "EEEE, d. MMMM" else "EEEE, MMMM d", locale)
        val weekdayShortDate: DateTimeFormatter =
            formatter(if (german) "EEE, d. MMM" else "EEE, MMM d", locale)
        val shortDate: DateTimeFormatter = formatter(if (german) "dd.MM." else "MMM d", locale)
        val fullDate: DateTimeFormatter =
            formatter(if (german) "EEEE, d. MMMM yyyy" else "EEEE, MMMM d, yyyy", locale)
        val dateTime: DateTimeFormatter = formatter(
            (if (german) "EEEE, d. MMMM yyyy, " else "EEEE, MMMM d, yyyy, ") +
                (if (twentyFourHour) "HH:mm" else "h:mm a"),
            locale,
        )

        val integer: java.text.NumberFormat =
            java.text.NumberFormat.getInstance(locale).apply { maximumFractionDigits = 0 }
        val oneDecimal: java.text.NumberFormat =
            java.text.NumberFormat.getInstance(locale).apply { maximumFractionDigits = 1 }

        val words: Words = if (german) germanWords else englishWords

        /** Compass points follow the language: German names east "O", English "E". */
        val compassLabels: List<String> = if (german) {
            listOf(
                "N", "NNO", "NO", "ONO", "O", "OSO", "SO", "SSO",
                "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW",
            )
        } else {
            listOf(
                "N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE",
                "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW",
            )
        }

        private fun formatter(pattern: String, locale: Locale): DateTimeFormatter =
            DateTimeFormatter.ofPattern(pattern, locale)

        /**
         * Asks the platform how this locale tells the afternoon: an English 15:00 comes back with a
         * marker ("3:00 PM"), a German one without ("15:00").
         */
        private fun prefersTwentyFourHour(locale: Locale): Boolean =
            DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
                .withLocale(locale)
                .format(LocalTime.of(15, 0))
                .none { character -> character.isLetter() }

        /**
         * The clock the locale was told to use, read from the unicode extension of its language tag
         * ("de-u-hu-h12" asks for a 12-hour clock; "hu" is how the CLDR hour-cycle keyword is written
         * in a tag). It is read here, from the tag, rather than left to locale data, because then the
         * clock is the same on a phone, in a unit test and on a build server.
         */
        private fun requestedHourCycle(locale: Locale): String? {
            val extension = locale.getExtension(LOCALE_EXTENSION_KEY) ?: return null
            val parts = extension.split('-')
            var index = 0
            while (index + 1 < parts.size) {
                if (parts[index] == HOUR_CYCLE_KEYWORD) return parts[index + 1]
                index += 2
            }
            return null
        }

        private companion object {
            /** `u` introduces the unicode locale extension of a language tag. */
            const val LOCALE_EXTENSION_KEY = 'u'
            const val HOUR_CYCLE_KEYWORD = "hu"
            const val HOUR_CYCLE_TWELVE = "h12"
            const val HOUR_CYCLE_TWENTY_FOUR = "h23"
            const val HOUR_CYCLE_TWENTY_FOUR_ALT = "h24"
        }
    }
}
