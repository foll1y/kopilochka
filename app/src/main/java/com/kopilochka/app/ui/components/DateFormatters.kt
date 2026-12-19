package com.kopilochka.app.ui.components

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object DateFormatters {
    private val ruLocale = Locale("ru", "RU")
    private val dayMonthFormat = DateTimeFormatter.ofPattern("d MMMM", ruLocale)
    private val dayMonthYearFormat = DateTimeFormatter.ofPattern("d MMMM yyyy", ruLocale)
    private val monthYearFormat = DateTimeFormatter.ofPattern("LLLL yyyy", ruLocale)
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", ruLocale)
    private val dateTimeFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", ruLocale)

    fun formatMonthYear(month: YearMonth): String {
        return month.format(monthYearFormat).replaceFirstChar { it.titlecase(ruLocale) }
    }

    fun formatDayHeader(date: LocalDate, zoneId: ZoneId = ZoneId.systemDefault()): String {
        val today = LocalDate.now(zoneId)
        return when (date) {
            today -> "Сегодня, ${date.format(dayMonthFormat)}"
            today.minusDays(1) -> "Вчера, ${date.format(dayMonthFormat)}"
            else -> if (date.year == today.year) {
                date.format(dayMonthFormat)
            } else {
                date.format(dayMonthYearFormat)
            }
        }
    }

    fun formatTime(timestampMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): String {
        return Instant.ofEpochMilli(timestampMs).atZone(zoneId).format(timeFormat)
    }

    fun formatDateTime(timestampMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): String {
        return Instant.ofEpochMilli(timestampMs).atZone(zoneId).format(dateTimeFormat)
    }
}
