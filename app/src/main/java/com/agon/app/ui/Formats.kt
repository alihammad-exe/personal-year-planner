package com.agon.app.ui

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

object Formats {
    val dayMonth: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM")
    val full: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM")
    val withYear: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy")
    val long: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM yyyy")
    val month: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy")
    val time: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

    fun relative(d: LocalDate, today: LocalDate): String = when (d) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        today.minusDays(1) -> "Yesterday"
        else -> d.format(if (d.year == today.year) dayMonth else withYear)
    }

    fun week(start: LocalDate): String {
        val end = start.plusDays(6)
        val from = start.format(DateTimeFormatter.ofPattern(if (start.month == end.month) "d" else "d MMM"))
        return "$from \u2013 ${end.format(withYear)}"
    }
}
