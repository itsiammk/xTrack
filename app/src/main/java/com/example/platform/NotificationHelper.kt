package com.example.platform

import android.Manifest
import android.app.Notification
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
import com.example.MainActivity
import com.example.R
import com.example.data.local.BuyDueType
import com.example.data.local.BuyItemEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TodoEntity
import com.example.data.local.XTrackDatabase
import com.example.domain.util.DateUtils

object NotificationConstants {
    const val CHANNEL_REMINDERS = "xtrack_reminders"
    const val CHANNEL_TODAY_TASKS = "xtrack_today_tasks"
    const val CHANNEL_TODAY_TASKS_ALERT = "xtrack_today_tasks_alert"
    const val CHANNEL_BUDGETS = "xtrack_budgets"
    const val CHANNEL_INBOX = "xtrack_inbox"
    const val CHANNEL_SMS_CAPTURE = "xtrack_sms_capture"

    const val EXTRA_OPEN_REMINDER_ID = "extra_open_reminder_id"
    const val EXTRA_OPEN_INBOX = "extra_open_inbox"
    const val EXTRA_OPEN_PLAN = "extra_open_plan"
    const val EXTRA_OPEN_REWARDS = "extra_open_rewards"
    const val EXTRA_OPEN_AUTO_CAPTURE = "extra_open_auto_capture"

    const val ACTION_REMINDER_DONE = "com.example.ACTION_REMINDER_DONE"
    const val ACTION_REMINDER_SNOOZE = "com.example.ACTION_REMINDER_SNOOZE"
    const val ACTION_CLEAR_TODAY_TASKS = "com.example.ACTION_CLEAR_TODAY_TASKS"
    const val ACTION_UNDO_CLEAR_TODAY_TASKS = "com.example.ACTION_UNDO_CLEAR_TODAY_TASKS"
    const val ACTION_REFRESH_TODAY_TASKS = "com.example.ACTION_REFRESH_TODAY_TASKS"
    const val ACTION_RENOTIFY_TODAY_TASKS = "com.example.ACTION_RENOTIFY_TODAY_TASKS"
    const val ACTION_TODAY_TASKS_DISMISSED = "com.example.ACTION_TODAY_TASKS_DISMISSED"
    const val ACTION_SMS_UNDO_TX = "com.example.ACTION_SMS_UNDO_TX"

    const val SNOOZE_1H = "1H"
    const val SNOOZE_TONIGHT_8PM = "TONIGHT_8PM"
    const val SNOOZE_TOMORROW_9AM = "TOMORROW_9AM"

    const val EXTRA_REMINDER_ID = "extra_reminder_id"
    const val EXTRA_REMINDER_TITLE = "extra_reminder_title"
    const val EXTRA_REMINDER_NOTE = "extra_reminder_note"
    const val EXTRA_IS_DAY_BEFORE = "extra_is_day_before"
    const val EXTRA_SNOOZE_MODE = "extra_snooze_mode"
    const val EXTRA_TX_ID = "extra_tx_id"

    const val ID_TODAY_TASKS = 50_001
    const val ID_CLEAR_TODAY_UNDO = 50_002
    const val ID_SMS_SUMMARY = 70_001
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
                    NotificationConstants.CHANNEL_TODAY_TASKS,
                    "Today's pending tasks (silent updates)",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Ongoing checklist of items due today until all are completed"
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
                NotificationChannel(
                    NotificationConstants.CHANNEL_TODAY_TASKS_ALERT,
                    "Repeated pending task alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Re-alerts you periodically until all pending tasks due today are completed"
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
                ).apply { description = "Notifications when offline entries are parsed and ready to review" },
                NotificationChannel(
                    NotificationConstants.CHANNEL_SMS_CAPTURE,
                    "SMS Auto Capture",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Daily summary of bank & UPI transactions auto-captured from SMS"
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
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

    suspend fun syncTodayTasksNotification(
        db: XTrackDatabase,
        alertUser: Boolean = false,
        repeatEnabled: Boolean = true
    ): Int {
        val reminders = db.reminderDao().getActive()
        val todos = db.todoDao().getAll()
        val buyItems = db.buyItemDao().getAll()
        return updateTodayTasksNotification(
            reminders = reminders,
            todos = todos,
            buyItems = buyItems,
            alertUser = alertUser,
            repeatEnabled = repeatEnabled
        )
    }

    /**
     * Shows a persistent notification listing everything due today (or overdue)
     * across Reminders, To-dos, and Buy items.
     * - Automatically dismisses and cancels repeat alarms once all items are completed.
     * - When [alertUser] is true, posts a fresh high-priority alert with sound/vibration so uncompleted
     *   tasks repeatedly remind the user until finished.
     */
    fun updateTodayTasksNotification(
        reminders: List<ReminderEntity>,
        todos: List<TodoEntity>,
        buyItems: List<BuyItemEntity>,
        alertUser: Boolean = false,
        repeatEnabled: Boolean = true
    ): Int {
        val today = DateUtils.todayEpochDay()
        val pendingLines = mutableListOf<String>()

        reminders
            .filter { !it.done && it.epochDay <= today }
            .sortedWith(compareBy({ it.epochDay }, { it.timeOfDay }))
            .forEach { r ->
                val suffix = if (r.epochDay < today) "Overdue" else DateUtils.formatTime12h(r.timeOfDay)
                pendingLines.add("${r.title} · $suffix")
            }

        todos
            .filter { !it.done && it.dueEpochDay != null && it.dueEpochDay <= today }
            .sortedBy { it.dueEpochDay }
            .forEach { t ->
                val suffix = if ((t.dueEpochDay ?: today) < today) " · Overdue" else ""
                pendingLines.add("To-do: ${t.title}$suffix")
            }

        buyItems
            .filter { !it.done && (it.dueType == BuyDueType.TODAY || (it.dueEpochDay != null && it.dueEpochDay <= today)) }
            .forEach { b ->
                pendingLines.add("Buy: ${b.name}")
            }

        val nm = NotificationManagerCompat.from(context)
        val scheduler = ReminderScheduler(context)
        if (pendingLines.isEmpty()) {
            runCatching { nm.cancel(NotificationConstants.ID_TODAY_TASKS) }
            scheduler.cancelPendingTasksRepeatAlarm()
            return 0
        }

        if (repeatEnabled) {
            scheduler.schedulePendingTasksRepeatAlarm(
                delayMinutes = 90L,
                forceReschedule = alertUser
            )
        } else {
            scheduler.cancelPendingTasksRepeatAlarm()
        }

        if (!hasNotificationPermission()) return pendingLines.size
        createChannels()

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationConstants.EXTRA_OPEN_PLAN, true)
        }
        val openPi = PendingIntent.getActivity(
            context,
            NotificationConstants.ID_TODAY_TASKS + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val clearAllIntent = Intent(context, ReminderActionReceiver::class.java).apply {
            action = NotificationConstants.ACTION_CLEAR_TODAY_TASKS
        }
        val clearAllPi = PendingIntent.getBroadcast(
            context,
            NotificationConstants.ID_TODAY_TASKS + 2,
            clearAllIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissedIntent = Intent(context, ReminderActionReceiver::class.java).apply {
            action = NotificationConstants.ACTION_TODAY_TASKS_DISMISSED
        }
        val dismissedPi = PendingIntent.getBroadcast(
            context,
            NotificationConstants.ID_TODAY_TASKS + 3,
            dismissedIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val count = pendingLines.size
        val title = if (count == 1) "1 task pending today" else "$count tasks pending today"
        val preview = pendingLines.take(3).joinToString(" · ")

        val inboxStyle = NotificationCompat.InboxStyle()
            .setBigContentTitle(title)
        pendingLines.take(6).forEach { line ->
            inboxStyle.addLine("• $line")
        }
        val footerText = if (repeatEnabled) {
            "Repeats until all items are completed"
        } else {
            "Stays until you clear all items"
        }
        inboxStyle.setSummaryText(
            if (count > 6) "+${count - 6} more · $footerText"
            else footerText
        )

        val channelId = if (alertUser) {
            NotificationConstants.CHANNEL_TODAY_TASKS_ALERT
        } else {
            NotificationConstants.CHANNEL_TODAY_TASKS
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification_bell)
            .setContentTitle(title)
            .setContentText(preview)
            .setStyle(inboxStyle)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(if (alertUser) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setNumber(count)
            .setContentIntent(openPi)
            .setDeleteIntent(dismissedPi)
            .addAction(0, "Open Plan", openPi)
            .addAction(0, "Mark all done", clearAllPi)

        if (alertUser) {
            builder
                .setOnlyAlertOnce(false)
                .setSilent(false)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
        } else {
            builder
                .setOnlyAlertOnce(true)
                .setSilent(true)
        }

        postNotificationSafely(
            id = NotificationConstants.ID_TODAY_TASKS,
            notification = builder.build(),
            cancelFirst = alertUser
        )
        return count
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

        fun snoozePi(reqOffset: Int, mode: String): PendingIntent {
            val intent = Intent(context, ReminderActionReceiver::class.java).apply {
                action = NotificationConstants.ACTION_REMINDER_SNOOZE
                putExtra(NotificationConstants.EXTRA_REMINDER_ID, reminderId)
                putExtra(NotificationConstants.EXTRA_SNOOZE_MODE, mode)
            }
            return PendingIntent.getBroadcast(
                context,
                (reminderId * 10 + reqOffset).toInt(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val snooze1hPi = snoozePi(3, NotificationConstants.SNOOZE_1H)
        val snoozeTonightPi = snoozePi(4, NotificationConstants.SNOOZE_TONIGHT_8PM)
        val snoozeTomorrowPi = snoozePi(5, NotificationConstants.SNOOZE_TOMORROW_9AM)

        val displayTitle = if (isDayBefore) "Tomorrow: $title" else title
        val displayBody = note?.takeIf { it.isNotBlank() }
            ?: if (isDayBefore) "Scheduled for tomorrow in xTrack" else "Reminder from xTrack"

        val currentHour = DateUtils.hourOfDayMillis(System.currentTimeMillis())
        val builder = NotificationCompat.Builder(context, NotificationConstants.CHANNEL_REMINDERS)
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
            .addAction(0, "Snooze 1h", snooze1hPi)
        if (currentHour < 19) {
            builder.addAction(0, "Tonight 8 PM", snoozeTonightPi)
        } else {
            builder.addAction(0, "Tomorrow 9 AM", snoozeTomorrowPi)
        }

        postNotificationSafely(
            id = (20_000 + reminderId.toInt() * 2 + if (isDayBefore) 1 else 0),
            notification = builder.build()
        )
    }

    fun showClearTodayUndoNotification(clearedCount: Int) {
        if (clearedCount <= 0 || !hasNotificationPermission()) return
        createChannels()
        val undoIntent = Intent(context, ReminderActionReceiver::class.java).apply {
            action = NotificationConstants.ACTION_UNDO_CLEAR_TODAY_TASKS
        }
        val undoPi = PendingIntent.getBroadcast(
            context,
            NotificationConstants.ID_CLEAR_TODAY_UNDO + 1,
            undoIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, NotificationConstants.CHANNEL_TODAY_TASKS)
            .setSmallIcon(R.drawable.ic_notification_bell)
            .setContentTitle("Cleared $clearedCount today task${if (clearedCount == 1) "" else "s"}")
            .setContentText("Tap Undo to restore all items cleared just now.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setTimeoutAfter(45_000L)
            .addAction(0, "Undo", undoPi)
            .build()
        postNotificationSafely(NotificationConstants.ID_CLEAR_TODAY_UNDO, notif)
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

        postNotificationSafely((30_000 + categoryId).toInt(), notif)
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

        postNotificationSafely(40_001, notif)
    }

    fun showRewardNotification(
        notifId: Int,
        title: String,
        body: String
    ) {
        if (!hasNotificationPermission()) return
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationConstants.EXTRA_OPEN_REWARDS, true)
        }
        val openPi = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, NotificationConstants.CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification_bell)
            .setContentTitle(title)
            .setContentText(body)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .build()

        postNotificationSafely(notifId, notif)
    }

    fun showCreditCardDueNotification(
        accountId: Long,
        title: String,
        body: String
    ) {
        if (!hasNotificationPermission()) return
        val notifId = (60_000 + accountId).toInt()
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, NotificationConstants.CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification_bell)
            .setContentTitle(title)
            .setContentText(body)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .build()

        postNotificationSafely(notifId, notif)
    }

    fun showSmsDailySummaryNotification(
        autoSavedCount: Int,
        needsReviewCount: Int,
        latestAutoTxId: Long? = null,
        latestDesc: String? = null
    ) {
        if ((autoSavedCount <= 0 && needsReviewCount <= 0) || !hasNotificationPermission()) return
        createChannels()

        val openAutoIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationConstants.EXTRA_OPEN_AUTO_CAPTURE, true)
        }
        val openAutoPi = PendingIntent.getActivity(
            context,
            NotificationConstants.ID_SMS_SUMMARY + 1,
            openAutoIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openInboxIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationConstants.EXTRA_OPEN_INBOX, true)
        }
        val openInboxPi = PendingIntent.getActivity(
            context,
            NotificationConstants.ID_SMS_SUMMARY + 2,
            openInboxIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val summaryTitle = when {
            autoSavedCount == 0 && needsReviewCount > 0 ->
                if (needsReviewCount == 1) "1 SMS draft ready for approval"
                else "$needsReviewCount SMS drafts ready for approval"
            needsReviewCount == 0 ->
                if (autoSavedCount == 1) "1 SMS transaction saved"
                else "$autoSavedCount SMS transactions saved"
            else -> buildString {
                append(if (autoSavedCount == 1) "1 transaction saved" else "$autoSavedCount transactions saved")
                append(", ")
                append(if (needsReviewCount == 1) "1 needs review" else "$needsReviewCount need review")
            }
        }
        val bodyText = when {
            latestDesc != null && autoSavedCount == 0 -> latestDesc
            latestDesc != null -> "Latest: $latestDesc"
            autoSavedCount == 0 -> "Tap to review, edit, or approve in Inbox"
            else -> "Tap to review SMS transactions in xTrack"
        }

        val builder = NotificationCompat.Builder(context, NotificationConstants.CHANNEL_SMS_CAPTURE)
            .setSmallIcon(R.drawable.ic_notification_bell)
            .setContentTitle(summaryTitle)
            .setContentText(bodyText)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(if (needsReviewCount > 0) openInboxPi else openAutoPi)

        if (autoSavedCount > 0 && latestAutoTxId != null && latestAutoTxId > 0L) {
            val undoIntent = Intent(context, SmsActionReceiver::class.java).apply {
                action = NotificationConstants.ACTION_SMS_UNDO_TX
                putExtra(NotificationConstants.EXTRA_TX_ID, latestAutoTxId)
            }
            val undoPi = PendingIntent.getBroadcast(
                context,
                NotificationConstants.ID_SMS_SUMMARY + 3,
                undoIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Undo last", undoPi)
        }
        if (needsReviewCount > 0) {
            builder.addAction(0, "Review Inbox", openInboxPi)
        }

        postNotificationSafely(NotificationConstants.ID_SMS_SUMMARY, builder.build())
    }

    fun cancelSmsDailySummaryNotification() {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NotificationConstants.ID_SMS_SUMMARY)
        }
    }

    fun cancelReminderNotifications(reminderId: Long) {
        val nm = NotificationManagerCompat.from(context)
        nm.cancel(20_000 + reminderId.toInt() * 2)
        nm.cancel(20_000 + reminderId.toInt() * 2 + 1)
    }

    private fun postNotificationSafely(
        id: Int,
        notification: Notification,
        cancelFirst: Boolean = false
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = NotificationManagerCompat.from(context)
        try {
            if (cancelFirst) {
                nm.cancel(id)
            }
            nm.notify(id, notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently
        }
    }
}
