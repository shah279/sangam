package com.sangam.util

import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

private val tz get() = TimeZone.currentSystemDefault()

fun parseInstant(iso: String?): Instant? =
    iso?.let { runCatching { Instant.parse(it) }.getOrNull() }

/** "Today" / "Yesterday" / "3 days ago" / "13 Aug" */
fun relativeDay(iso: String?): String {
    val inst = parseInstant(iso) ?: return iso?.take(10) ?: ""
    val today = Clock.System.now().toLocalDateTime(tz).date
    val d = inst.toLocalDateTime(tz).date
    val diff = today.toEpochDays() - d.toEpochDays()
    return when {
        diff == 0 -> "Today"
        diff == 1 -> "Yesterday"
        diff in 2..6 -> "$diff days ago"
        else -> dayMonth(d)
    }
}

/** "17 Dec" this year, "17 Dec 2025" otherwise. */
fun dayMonth(date: LocalDate): String {
    val month = date.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
    val year = Clock.System.now().toLocalDateTime(tz).year
    return "${date.dayOfMonth} $month" + if (date.year == year) "" else " ${date.year}"
}

fun today(): LocalDate = Clock.System.now().toLocalDateTime(tz).date

fun localDate(iso: String?): LocalDate? = parseInstant(iso)?.toLocalDateTime(tz)?.date

/** "1:08 pm" today, "14 Oct" before that. */
fun timeOrDay(instant: Instant): String {
    val local = instant.toLocalDateTime(tz)
    if (local.date != Clock.System.now().toLocalDateTime(tz).date) return dayMonth(local.date)
    return clockTime(instant)
}

fun clockTime(instant: Instant): String {
    val t = instant.toLocalDateTime(tz)
    val hour = (t.hour % 12).let { if (it == 0) 12 else it }
    return "$hour:${t.minute.toString().padStart(2, '0')} ${if (t.hour < 12) "am" else "pm"}"
}

enum class DateFilter(val label: String) {
    TODAY("Today"), WEEK("Last 7 days"), MONTH("Last 30 days"), ALL("All recent");

    fun matches(iso: String?): Boolean {
        if (this == ALL) return true
        val inst = parseInstant(iso) ?: return false
        val today = Clock.System.now().toLocalDateTime(tz).date
        val d = inst.toLocalDateTime(tz).date
        val diff = today.toEpochDays() - d.toEpochDays()
        return when (this) {
            ALL -> true
            TODAY -> diff == 0
            WEEK -> diff in 0..6
            MONTH -> diff in 0..29
        }
    }
}

private val india = TimeZone.of("Asia/Kolkata")

/** When a tracker updated its figure. Some give only the day, stored as midnight in India. */
fun quotedAt(iso: String): String {
    val instant = parseInstant(iso) ?: return ""
    val local = instant.toLocalDateTime(india)
    if (local.hour != 0 || local.minute != 0) return timeOrDay(instant)
    return if (local.date == today()) "Today" else dayMonth(local.date)
}
