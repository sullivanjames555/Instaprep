package com.instaprep.app.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.instaprep.app.MainActivity
import com.instaprep.app.R
import com.instaprep.app.data.Repository
import com.instaprep.app.data.Slot
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Meal-time reminders. One alarm is set at a time, for the next meal on the schedule; when it
 * goes off the receiver shows the notification and sets the following one. Alarms are inexact
 * (Android may deliver them a few minutes late to save battery), which is fine for meal times.
 */
object Reminders {
    const val CHANNEL = "meal_reminders"
    const val ACTION_FIRE = "com.instaprep.app.REMINDER_FIRE"
    const val ACTION_MARK_EATEN = "com.instaprep.app.REMINDER_MARK_EATEN"
    const val EXTRA_SLOT = "slot"
    const val EXTRA_ENTRY = "entry"
    const val EXTRA_MEMBER = "member"
    const val EXTRA_PORTION = "portion"
    private const val PREFS = "instaprep_reminders"

    // ---------- Stored schedule ----------
    fun load(context: Context): ReminderSchedule {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val slots = Slot.entries.associateWith { slot ->
            val d = ReminderSchedule.DEFAULTS.getValue(slot)
            SlotReminder(
                enabled = p.getBoolean("${slot.name}_on", d.enabled),
                time = LocalTime.ofSecondOfDay(p.getInt("${slot.name}_min", d.time.toSecondOfDay() / 60) * 60L),
            )
        }
        val days = p.getStringSet("days", null)?.mapNotNull { runCatching { DayOfWeek.valueOf(it) }.getOrNull() }?.toSet()
            ?: DayOfWeek.entries.toSet()
        return ReminderSchedule(p.getBoolean("enabled", false), slots, days)
    }

    fun save(context: Context, s: ReminderSchedule) {
        val e = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        e.putBoolean("enabled", s.enabled)
        s.slots.forEach { (slot, r) ->
            e.putBoolean("${slot.name}_on", r.enabled)
            e.putInt("${slot.name}_min", r.time.toSecondOfDay() / 60)
        }
        e.putStringSet("days", s.days.map { it.name }.toSet())
        e.apply()
        reschedule(context)
    }

    // ---------- Alarm ----------
    /** Cancels the pending reminder and sets the next one from the saved schedule. */
    fun reschedule(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        alarms.cancel(firePending(context, null))
        val (at, slot) = load(context).next(LocalDateTime.now()) ?: return
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, firePending(context, slot))
    }

    private fun firePending(context: Context, slot: Slot?): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE)
        if (slot != null) intent.putExtra(EXTRA_SLOT, slot.name)
        return PendingIntent.getBroadcast(context, 100, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    // ---------- Notification ----------
    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL, "Meal reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "A reminder at each meal time on your schedule"
        }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /**
     * Shows the reminder for [slot]: what's planned and not yet checked off by the person being
     * tracked. Skipped when everything in that slot is already checked off.
     */
    suspend fun notifyFor(context: Context, slot: Slot) {
        if (!canNotify(context)) return
        val repo = Repository(context)
        val today = LocalDate.now().toString()
        val snapshot = repo.snapshot()
        val member = snapshot.members.firstOrNull { it.id == repo.settings.trackedMember } ?: snapshot.members.firstOrNull()
        val memberId = member?.id ?: 0L
        val portion = member?.portion ?: 1.0
        val eatenIds = snapshot.eaten.filter { it.memberId == memberId }.map { it.planEntryId }.toSet()
        val planned = snapshot.plan.filter { it.date == today && it.slot == slot.name }
        if (planned.isNotEmpty() && planned.all { it.id in eatenIds }) return
        val left = planned.filter { it.id !in eatenIds }
        val titles = left.mapNotNull { e -> snapshot.recipes.firstOrNull { it.id == e.recipeId }?.title }
        val heading = when (slot) {
            Slot.BREAKFAST -> "Breakfast time"
            Slot.LUNCH -> "Lunch time"
            Slot.DINNER -> "Dinner time"
            Slot.SNACK -> "Snack time"
        }
        val body = if (titles.isEmpty()) "Nothing planned. Tap to pick something." else titles.joinToString(" · ")

        val open = PendingIntent.getActivity(
            context, 200 + slot.ordinal,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(heading)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
        if (left.size == 1) {
            val markEaten = Intent(context, ReminderReceiver::class.java)
                .setAction(ACTION_MARK_EATEN)
                .putExtra(EXTRA_ENTRY, left.first().id)
                .putExtra(EXTRA_MEMBER, memberId)
                .putExtra(EXTRA_PORTION, portion)
                .putExtra(EXTRA_SLOT, slot.name)
            builder.addAction(
                0, if (member != null) "${member.name} ate it" else "Ate it",
                PendingIntent.getBroadcast(context, 300 + slot.ordinal, markEaten, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
            )
        }
        try {
            NotificationManagerCompat.from(context).notify(notificationId(slot), builder.build())
        } catch (e: SecurityException) {
            // Permission was revoked between the check and the post; nothing to show.
        }
    }

    fun notificationId(slot: Slot) = 1000 + slot.ordinal
}
