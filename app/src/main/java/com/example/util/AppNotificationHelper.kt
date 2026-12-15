package com.example.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.ScheduledReminderEntity
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object AppNotificationHelper {

    const val CHANNEL_UPDATES = "anyfilm_updates"
    const val CHANNEL_RECOMMENDATIONS = "anyfilm_recommendations"
    const val CHANNEL_PROGRAMME_REMINDERS = "dmx_programme_reminders"
    const val CHANNEL_DOWNLOADS = "dmx_downloader_jobs"

    const val EXTRA_OPEN_UPDATE = "extra_open_update"
    const val EXTRA_SUBJECT_ID = "extra_subject_id"
    const val EXTRA_SUBJECT_NAME = "extra_subject_name"
    const val EXTRA_SUBJECT_POSTER = "extra_subject_poster"
    const val EXTRA_SUBJECT_IS_TV = "extra_subject_is_tv"
    const val EXTRA_SUBJECT_PROVIDER = "extra_subject_provider"
    const val EXTRA_LIVE_CHANNEL_ID = "extra_live_channel_id"
    const val EXTRA_LIVE_CHANNEL_NAME = "extra_live_channel_name"

    private const val ONE_UI_BLUE_INT = 0xFF0381FE.toInt()
    private const val WELCOME_NOTIFICATION_ID = 9100
    private const val UPDATE_NOTIFICATION_ID = 9101
    private const val RECOMMENDATION_NOTIFICATION_ID = 9102

    private val imageClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val updateChannel = NotificationChannel(
            CHANNEL_UPDATES,
            "DMXplay+ App Updates",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifications when a new DMXplay+ release is published"
            enableLights(true)
            lightColor = ONE_UI_BLUE_INT
            enableVibration(true)
        }

        val recChannel = NotificationChannel(
            CHANNEL_RECOMMENDATIONS,
            "New Movies, Series & Episodes",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts for new movies, fresh series episodes, and personalized picks"
            enableLights(true)
            lightColor = ONE_UI_BLUE_INT
            enableVibration(true)
        }

        val reminderChannel = NotificationChannel(
            CHANNEL_PROGRAMME_REMINDERS,
            "Live TV & Premiere Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Scheduled reminders for Live TV programmes, upcoming movies, and premieres"
            enableLights(true)
            lightColor = ONE_UI_BLUE_INT
            enableVibration(true)
        }

        val downloadsChannel = NotificationChannel(
            CHANNEL_DOWNLOADS,
            "Downloads & Audio Conversion",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Live progress and completion alerts for yt-dlp & FFmpeg downloads"
            enableLights(true)
            lightColor = ONE_UI_BLUE_INT
        }

        manager.createNotificationChannel(updateChannel)
        manager.createNotificationChannel(recChannel)
        manager.createNotificationChannel(reminderChannel)
        manager.createNotificationChannel(downloadsChannel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun showWelcomeNotification(context: Context) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            WELCOME_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_RECOMMENDATIONS)
            .setSmallIcon(R.drawable.ic_dmx_notif_small)
            .setColor(ONE_UI_BLUE_INT)
            .setContentTitle("Welcome to DMXplay+")
            .setContentText("Stream movies, live TV guides, music & downloads in one place.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        NotificationManagerCompat.from(context).notify(WELCOME_NOTIFICATION_ID, builder.build())
    }

    fun showAppUpdateNotification(
        context: Context,
        versionName: String,
        changelog: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_UPDATE, true)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            UPDATE_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val summary = changelog
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: "Tap to download and install the latest DMXplay+ release."

        val builder = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_dmx_notif_small)
            .setColor(ONE_UI_BLUE_INT)
            .setSubText("App Update • DMXplay+")
            .setContentTitle("DMXplay+ $versionName Available")
            .setContentText(summary)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(changelog.ifBlank { summary })
            )
            .addAction(0, "Update APK", pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        NotificationManagerCompat.from(context).notify(UPDATE_NOTIFICATION_ID, builder.build())
    }

    fun showNewReleaseNotification(
        context: Context,
        subjectId: String,
        title: String,
        subtitle: String,
        posterUrl: String,
        isTvShow: Boolean,
        provider: String,
        badgeHeader: String = "New Release"
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val notifId = (RECOMMENDATION_NOTIFICATION_ID + (subjectId.hashCode() and 0x0FFF))
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_SUBJECT_ID, subjectId)
            putExtra(EXTRA_SUBJECT_NAME, title)
            putExtra(EXTRA_SUBJECT_POSTER, posterUrl)
            putExtra(EXTRA_SUBJECT_IS_TV, isTvShow)
            putExtra(EXTRA_SUBJECT_PROVIDER, provider)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val posterBitmap = fetchPosterBitmap(posterUrl)
        val typeLabel = if (isTvShow) "Series / Episode" else "Movie"

        val builder = NotificationCompat.Builder(context, CHANNEL_RECOMMENDATIONS)
            .setSmallIcon(R.drawable.ic_dmx_notif_small)
            .setColor(ONE_UI_BLUE_INT)
            .setSubText(badgeHeader)
            .setContentTitle("Out Now: $title")
            .setContentText(subtitle.ifBlank { "New $typeLabel ready to stream on DMXplay+" })
            .addAction(0, "Watch Now", pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (posterBitmap != null) {
            builder
                .setLargeIcon(posterBitmap)
                .setStyle(
                    NotificationCompat.BigPictureStyle()
                        .bigPicture(posterBitmap)
                        .bigLargeIcon(null as Bitmap?)
                        .setSummaryText(subtitle.ifBlank { "Available now • Tap to watch" })
                )
        } else {
            builder.setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(subtitle.ifBlank { "New $typeLabel is now available to stream on DMXplay+." })
            )
        }

        NotificationManagerCompat.from(context).notify(notifId, builder.build())
    }

    fun showScheduledReminderNotification(
        context: Context,
        reminder: ScheduledReminderEntity
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val notifId = 9500 + (reminder.id.hashCode() and 0x0FFF)
        val isLiveProgramme = reminder.reminderType == "EPG_PROGRAMME"

        val watchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (isLiveProgramme) {
                putExtra(EXTRA_LIVE_CHANNEL_ID, reminder.channelId)
                putExtra(EXTRA_LIVE_CHANNEL_NAME, reminder.channelName)
            } else {
                putExtra(EXTRA_SUBJECT_ID, reminder.subjectId)
                putExtra(EXTRA_SUBJECT_NAME, reminder.title)
                putExtra(EXTRA_SUBJECT_POSTER, reminder.posterOrLogoUrl)
                putExtra(EXTRA_SUBJECT_IS_TV, reminder.isTvShow)
                putExtra(EXTRA_SUBJECT_PROVIDER, reminder.provider)
            }
        }
        val watchPendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            watchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_SNOOZE_REMINDER
            putExtra(ReminderReceiver.EXTRA_REMINDER_ID, reminder.id)
            putExtra(ReminderReceiver.EXTRA_NOTIF_ID, notifId)
        }
        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            notifId + 10_000,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val artwork = fetchPosterBitmap(reminder.posterOrLogoUrl)
        val headerLabel = when (reminder.reminderType) {
            "EPG_PROGRAMME" -> "Live TV Reminder • ${reminder.channelName.ifBlank { "Live TV" }}"
            "TRACKED_SERIES" -> "Series Reminder • DMXplay+"
            else -> "Upcoming Movie Reminder"
        }
        val contentTitle = if (isLiveProgramme) {
            "Starting Soon: ${reminder.title}"
        } else {
            "Reminder: ${reminder.title}"
        }
        val contentBody = reminder.subtitle.ifBlank {
            if (isLiveProgramme) "Airing on ${reminder.channelName} — tap to tune in live."
            else "Scheduled watch reminder on DMXplay+."
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_PROGRAMME_REMINDERS)
            .setSmallIcon(R.drawable.ic_dmx_notif_small)
            .setColor(ONE_UI_BLUE_INT)
            .setSubText(headerLabel)
            .setContentTitle(contentTitle)
            .setContentText(contentBody)
            .addAction(0, if (isLiveProgramme) "Tune Live" else "Watch Now", watchPendingIntent)
            .addAction(0, "Snooze 10m", snoozePendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(watchPendingIntent)

        if (artwork != null) {
            builder
                .setLargeIcon(artwork)
                .setStyle(
                    NotificationCompat.BigPictureStyle()
                        .bigPicture(artwork)
                        .bigLargeIcon(null as Bitmap?)
                        .setSummaryText(contentBody)
                )
        } else {
            builder.setStyle(
                NotificationCompat.BigTextStyle().bigText(contentBody)
            )
        }

        NotificationManagerCompat.from(context).notify(notifId, builder.build())
    }

    private fun fetchPosterBitmap(url: String): Bitmap? {
        if (url.isBlank()) return null
        return try {
            val req = Request.Builder().url(url).build()
            imageClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.byteStream()?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun showDownloadProgressNotification(
        context: Context,
        taskId: String,
        title: String,
        progressPct: Int,
        stageText: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)
        val notifId = 15_000 + (taskId.hashCode() and 0x0FFF)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            notifId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val indeterminate = progressPct <= 0
        val builder = NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_dmx_notif_small)
            .setColor(ONE_UI_BLUE_INT)
            .setContentTitle(title)
            .setContentText(stageText)
            .setProgress(100, progressPct.coerceIn(0, 100), indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
        NotificationManagerCompat.from(context).notify(notifId, builder.build())
    }

    fun showDownloadCompletedNotification(
        context: Context,
        taskId: String,
        title: String,
        subtitle: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)
        val notifId = 15_000 + (taskId.hashCode() and 0x0FFF)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            notifId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_PROGRAMME_REMINDERS)
            .setSmallIcon(R.drawable.ic_dmx_notif_small)
            .setColor(ONE_UI_BLUE_INT)
            .setSubText("Download Complete")
            .setContentTitle(title)
            .setContentText(subtitle)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pi)
        NotificationManagerCompat.from(context).notify(notifId, builder.build())
    }

    fun showDownloadFailedNotification(
        context: Context,
        taskId: String,
        title: String,
        errorText: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)
        val notifId = 15_000 + (taskId.hashCode() and 0x0FFF)
        val builder = NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_dmx_notif_small)
            .setColor(ONE_UI_BLUE_INT)
            .setContentTitle("Download failed: $title")
            .setContentText(errorText.take(120))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        NotificationManagerCompat.from(context).notify(notifId, builder.build())
    }

    fun cancelDownloadNotification(context: Context, taskId: String) {
        val notifId = 15_000 + (taskId.hashCode() and 0x0FFF)
        NotificationManagerCompat.from(context).cancel(notifId)
    }
}
