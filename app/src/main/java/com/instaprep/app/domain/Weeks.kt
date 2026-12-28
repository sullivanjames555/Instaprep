package com.instaprep.app.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Week math. Weeks start on Monday; dates are stored as ISO strings (yyyy-MM-dd). */
object Weeks {
    fun startOf(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun days(weekStart: LocalDate): List<LocalDate> = (0L..6L).map { weekStart.plusDays(it) }

    fun iso(date: LocalDate): String = date.toString()

    fun parse(iso: String): LocalDate = LocalDate.parse(iso)

    private val short = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val dayName = DateTimeFormatter.ofPattern("EEE", Locale.US)
    private val long = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US)

    fun rangeLabel(weekStart: LocalDate): String = "${weekStart.format(short)} – ${weekStart.plusDays(6).format(short)}"
    fun dayShort(date: LocalDate): String = date.format(dayName)
    fun dayLong(date: LocalDate): String = date.format(long)
}
