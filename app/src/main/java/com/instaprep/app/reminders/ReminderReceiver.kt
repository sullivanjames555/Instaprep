package com.instaprep.app.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.instaprep.app.data.Repository
import com.instaprep.app.data.Slot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Shows a due meal reminder and sets the next one; also handles the notification's "Ate it" button. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    Reminders.ACTION_FIRE -> {
                        val slot = intent.getStringExtra(Reminders.EXTRA_SLOT)?.let { Slot.of(it) }
                        if (slot != null && Reminders.load(app).enabled) Reminders.notifyFor(app, slot)
                        Reminders.reschedule(app)
                    }
                    Reminders.ACTION_MARK_EATEN -> {
                        val entry = intent.getLongExtra(Reminders.EXTRA_ENTRY, -1L)
                        val member = intent.getLongExtra(Reminders.EXTRA_MEMBER, 0L)
                        val portion = intent.getDoubleExtra(Reminders.EXTRA_PORTION, 1.0)
                        if (entry > 0) Repository(app).setEaten(entry, member, portion)
                        intent.getStringExtra(Reminders.EXTRA_SLOT)?.let {
                            NotificationManagerCompat.from(app).cancel(Reminders.notificationId(Slot.of(it)))
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/** Alarms are cleared on reboot and can go stale when the clock or time zone changes; set the next one again. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            -> Reminders.reschedule(context.applicationContext)
        }
    }
}
