package com.example.platform

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.app.Notification
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object NotificationConstants {
    const val CHANNEL_REMINDERS = "xtrack_reminders"
    const val CHANNEL_BUDGETS = "xtrack_budgets"
    const val CHANNEL_INBOX = "xtrack_inbox"

    const val EXTRA_OPEN_REMINDER_ID = "extra_open_reminder_id"
    const val EXTRA_OPEN_INBOX = "extra_open_inbox"

    const val ACTION_REMINDER_DONE = "com.example.ACTION_REMINDER_DONE"
    const val ACTION_REMINDER_SNOOZE = "com.example.ACTION_REMINDER_SNOOZE"
    const val EXTRA_REMINDER_ID = "extra_reminder_id"
    const val EXTRA_REMINDER_TITLE = "extra_reminder_title"
    const val EXTRA_REMINDER_NOTE = "extra_reminder_note"
    const val EXTRA_IS_DAY_BEFORE = "extra_is_day_before"
}

class NotificationHelper(private val context: Context) {

    fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channels = listOf(
                NotificationChannel(
                    NotificationConstants.CHANNEL_REMINDERS,
                    "Reminders",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Scheduled reminders and 1-day advance notices"
                    enableVibration(true)
                    enableLights(true)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
                NotificationChannel(
                    NotificationConstants.CHANNEL_BUDGETS,
                    "Budget alerts",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "Alerts when monthly category spending reaches 80% or 100%" },
                NotificationChannel(
                    NotificationConstants.CHANNEL_INBOX,
                    "Inbox ready",
                    NotificationManager.IMPORTANCE_LOW
                ).apply { description = "Notifications when offline entries are parsed and ready to review" }
            )
            nm.createNotificationChannels(channels)
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun showReminderNotification(
        reminderId: Long,
        title: String,
        note: String?,
        isDayBefore: Boolean
    ) {
        if (!hasNotificationPermission()) return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationConstants.EXTRA_OPEN_REMINDER_ID, reminderId)
        }
        val openPi = PendingIntent.getActivity(
            context,
            (reminderId * 10 + 1).toInt(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val doneIntent = Intent(context, ReminderActionReceiver::class.java).apply {
            action = NotificationConstants.ACTION_REMINDER_DONE
            putExtra(NotificationConstants.EXTRA_REMINDER_ID, reminderId)
        }
        val donePi = PendingIntent.getBroadcast(
            context,
            (reminderId * 10 + 2).toInt(),
            doneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(context, ReminderActionReceiver::class.java).apply {
            action = NotificationConstants.ACTION_REMINDER_SNOOZE
            putExtra(NotificationConstants.EXTRA_REMINDER_ID, reminderId)
        }
        val snoozePi = PendingIntent.getBroadcast(
            context,
            (reminderId * 10 + 3).toInt(),
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val displayTitle = if (isDayBefore) "Tomorrow: $title" else title
        val displayBody = note?.takeIf { it.isNotBlank() }
            ?: if (isDayBefore) "Scheduled for tomorrow in xTrack" else "Reminder from xTrack"

        val notif = NotificationCompat.Builder(context, NotificationConstants.CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification_bell)
            .setContentTitle(displayTitle)
            .setContentText(displayBody)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .addAction(0, "Done", donePi)
            .addAction(0, "Snooze 1 day", snoozePi)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(
                (20_000 + reminderId.toInt() * 2 + if (isDayBefore) 1 else 0),
                notif
            )
        }
    }

    fun showBudgetNotification(
        categoryId: Long,
        categoryName: String,
        percentUsed: Int,
        spentText: String,
        limitText: String
    ) {
        if (!hasNotificationPermission()) return
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            context,
            (30_000 + categoryId).toInt(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (percentUsed >= 100) {
            "$categoryName budget reached ($percentUsed%)"
        } else {
            "$categoryName nearing budget ($percentUsed%)"
        }
        val notif = NotificationCompat.Builder(context, NotificationConstants.CHANNEL_BUDGETS)
            .setSmallIcon(R.drawable.ic_notification_bell)
            .setContentTitle(title)
            .setContentText("$spentText spent of $limitText monthly limit")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify((30_000 + categoryId).toInt(), notif)
        }
    }

    fun showInboxReadyNotification(readyCount: Int) {
        if (readyCount <= 0 || !hasNotificationPermission()) return
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationConstants.EXTRA_OPEN_INBOX, true)
        }
        val openPi = PendingIntent.getActivity(
            context,
            40_001,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val label = if (readyCount == 1) "1 entry ready to review" else "$readyCount entries ready to review"
        val notif = NotificationCompat.Builder(context, NotificationConstants.CHANNEL_INBOX)
            .setSmallIcon(R.drawable.ic_notification_bell)
            .setContentTitle("xTrack Inbox")
            .setContentText(label)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(40_001, notif)
        }
    }

    fun cancelReminderNotifications(reminderId: Long) {
        val nm = NotificationManagerCompat.from(context)
        nm.cancel(20_000 + reminderId.toInt() * 2)
        nm.cancel(20_000 + reminderId.toInt() * 2 + 1)
    }
}
