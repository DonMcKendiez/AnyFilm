package com.example.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.example.data.local.MovieDatabase
import com.example.data.preferences.PreferencesManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_TRIGGER_REMINDER = "com.example.action.TRIGGER_REMINDER"
        const val ACTION_SNOOZE_REMINDER = "com.example.action.SNOOZE_REMINDER"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
        const val EXTRA_NOTIF_ID = "extra_notif_id"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (action) {
                    Intent.ACTION_BOOT_COMPLETED -> {
                        ReminderScheduler.rescheduleAllPending(context)
                    }
                    ACTION_SNOOZE_REMINDER -> {
                        val id = intent.getStringExtra(EXTRA_REMINDER_ID) ?: return@launch
                        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, -1)
                        if (notifId > 0) {
                            NotificationManagerCompat.from(context).cancel(notifId)
                        }
                        val dao = MovieDatabase.getDatabase(context).movieDao()
                        val existing = dao.getReminderById(id)
                        if (existing != null) {
                            val snoozed = existing.copy(
                                triggerAtMs = System.currentTimeMillis() + 10 * 60_000L,
                                isTriggered = false
                            )
                            ReminderScheduler.scheduleReminder(context, snoozed)
                        }
                    }
                    ACTION_TRIGGER_REMINDER -> {
                        val id = intent.getStringExtra(EXTRA_REMINDER_ID) ?: return@launch
                        val dao = MovieDatabase.getDatabase(context).movieDao()
                        val reminder = dao.getReminderById(id) ?: return@launch
                        val prefs = PreferencesManager(context)
                        val allowed = when (reminder.reminderType) {
                            "EPG_PROGRAMME" -> prefs.notifyProgrammesEnabled
                            else -> prefs.notifyUpcomingEnabled
                        }
                        if (allowed) {
                            AppNotificationHelper.showScheduledReminderNotification(context, reminder)
                        }
                        dao.markReminderTriggered(id)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
