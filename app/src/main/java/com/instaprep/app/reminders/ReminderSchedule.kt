package com.instaprep.app.reminders

import com.instaprep.app.data.Slot
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime

/** When to remind for one meal slot. */
data class SlotReminder(val enabled: Boolean, val time: LocalTime)

/**
 * The meal-reminder schedule: an on/off switch, a time per meal (each can be off) and the days
 * to remind on. Pure data and date math, so it can be unit tested.
 */
data class ReminderSchedule(
    val enabled: Boolean = false,
    val slots: Map<Slot, SlotReminder> = DEFAULTS,
    val days: Set<DayOfWeek> = DayOfWeek.entries.toSet(),
) {
    /** The next reminder strictly after [now], or null if nothing is switched on. */
    fun next(now: LocalDateTime): Pair<LocalDateTime, Slot>? {
        if (!enabled || days.isEmpty()) return null
        val active = slots.filter { it.value.enabled }
        if (active.isEmpty()) return null
        for (dayOffset in 0..7) {
            val date = now.toLocalDate().plusDays(dayOffset.toLong())
            if (date.dayOfWeek !in days) continue
            val candidate = active
                .map { (slot, r) -> date.atTime(r.time) to slot }
                .filter { it.first.isAfter(now) }
                .minByOrNull { it.first }
            if (candidate != null) return candidate
        }
        return null
    }

    companion object {
        val DEFAULTS: Map<Slot, SlotReminder> = mapOf(
            Slot.BREAKFAST to SlotReminder(true, LocalTime.of(7, 30)),
            Slot.LUNCH to SlotReminder(true, LocalTime.of(12, 0)),
            Slot.SNACK to SlotReminder(false, LocalTime.of(15, 0)),
            Slot.DINNER to SlotReminder(true, LocalTime.of(17, 30)),
        )
    }
}
