package app.twogether.time

import app.twogether.AppConfig
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/** "What day is it?" and time labels, always in [AppConfig.DAY_TIME_ZONE]. */
object Day {
    val zone: ZoneId = ZoneId.of(AppConfig.DAY_TIME_ZONE)

    private val timeFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH).withZone(zone)

    /** Today's key, like "20261221". Used in photo IDs and to find today's photos. */
    fun today(): String = LocalDate.now(zone).format(DateTimeFormatter.BASIC_ISO_DATE)

    /** The [count] days before today, newest first. */
    fun previous(count: Int): List<String> = (1L..count).map {
        LocalDate.now(zone).minusDays(it).format(DateTimeFormatter.BASIC_ISO_DATE)
    }

    /** "Today", "Yesterday", "Sat, 20 Dec" or, from another year, "Sat, 20 Dec 2025". */
    fun label(day: String): String {
        val date = runCatching { LocalDate.parse(day, DateTimeFormatter.BASIC_ISO_DATE) }
            .getOrNull() ?: return day
        val today = LocalDate.now(zone)
        return when {
            date == today -> "Today"
            date == today.minusDays(1) -> "Yesterday"
            date.year == today.year ->
                date.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH))
            else -> date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH))
        }
    }

    /** "Good morning, Alex", depending on the time of day. */
    fun greeting(name: String?, now: Instant = Instant.now()): String {
        val who = name ?: "you"
        return when (now.atZone(zone).hour) {
            in 5..11 -> "Good morning, $who"
            in 12..16 -> "Good afternoon, $who"
            in 17..21 -> "Good evening, $who"
            else -> "Still up, $who?"
        }
    }

    /** "3:42 PM" */
    fun time(date: Date): String = timeFormat.format(Instant.ofEpochMilli(date.time))
}
