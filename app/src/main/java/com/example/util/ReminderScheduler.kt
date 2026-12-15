package com.example.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.local.MovieDatabase
import com.example.data.local.ScheduledReminderEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Schedules and cancels local reminders via Room + AlarmManager.setAndAllowWhileIdle
 * (avoiding restricted USE_EXACT_ALARM / SCHEDULE_EXACT_ALARM permissions).
 */
object ReminderScheduler {

    suspend fun scheduleReminder(
        context: Context,
        reminder: ScheduledReminderEntity
    ) = withContext(Dispatchers.IO) {
        val dao = MovieDatabase.getDatabase(context).movieDao()
        dao.upsertReminder(reminder)
        scheduleAlarmOnly(context, reminder)
    }

    fun scheduleAlarmOnly(context: Context, reminder: ScheduledReminderEntity) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_TRIGGER_REMINDER
            putExtra(ReminderReceiver.EXTRA_REMINDER_ID, reminder.id)
        }
        val reqCode = reminder.id.hashCode()
        val pi = PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val triggerAt = reminder.triggerAtMs.coerceAtLeast(System.currentTimeMillis() + 5_000L)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        } else {
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    suspend fun cancelReminder(context: Context, reminderId: String) = withContext(Dispatchers.IO) {
        val dao = MovieDatabase.getDatabase(context).movieDao()
        dao.deleteReminder(reminderId)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return@withContext
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_TRIGGER_REMINDER
            putExtra(ReminderReceiver.EXTRA_REMINDER_ID, reminderId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            reminderId.hashCode(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    suspend fun rescheduleAllPending(context: Context) = withContext(Dispatchers.IO) {
        val dao = MovieDatabase.getDatabase(context).movieDao()
        val pending = dao.getPendingReminders(System.currentTimeMillis())
        pending.forEach { scheduleAlarmOnly(context, it) }
    }
}
