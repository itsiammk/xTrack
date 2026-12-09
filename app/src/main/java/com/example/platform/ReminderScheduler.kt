package com.example.platform

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.local.ReminderEntity
import com.example.data.local.ReminderRepeat
import com.example.data.local.XTrackDatabase
import com.example.domain.util.DateUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderScheduler(private val context: Context) {
    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun canScheduleExact(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun schedule(reminder: ReminderEntity) {
        cancel(reminder.id)
        if (reminder.done) return

        val now = System.currentTimeMillis()
        val normalizedTime = DateUtils.normalizeTimeTo24h(reminder.timeOfDay) ?: reminder.timeOfDay
        var targetEpochDay = reminder.epochDay
        var mainTrigger = DateUtils.toLocalTriggerMillis(targetEpochDay, normalizedTime)

        // For repeating reminders (e.g., yearly birthdays), advance past occurrences so the next alert is always armed
        if (mainTrigger <= now && reminder.repeat != ReminderRepeat.NONE) {
            var guard = 0
            while (mainTrigger <= now && guard < 24) {
                targetEpochDay = when (reminder.repeat) {
                    ReminderRepeat.YEARLY -> DateUtils.addYears(targetEpochDay, 1)
                    ReminderRepeat.MONTHLY -> DateUtils.addMonths(targetEpochDay, 1)
                    else -> break
                }
                mainTrigger = DateUtils.toLocalTriggerMillis(targetEpochDay, normalizedTime)
                guard++
            }
        }

        if (mainTrigger > now) {
            scheduleOne(
                requestCode = (reminder.id * 2).toInt(),
                triggerAtMillis = mainTrigger,
                reminder = reminder,
                isDayBefore = false
            )
        }
        if (reminder.notifyDayBefore) {
            val dayBeforeTrigger = DateUtils.toLocalTriggerMillis(targetEpochDay - 1L, normalizedTime)
            if (dayBeforeTrigger > now) {
                scheduleOne(
                    requestCode = (reminder.id * 2 + 1).toInt(),
                    triggerAtMillis = dayBeforeTrigger,
                    reminder = reminder,
                    isDayBefore = true
                )
            }
        }
    }

    private fun scheduleOne(
        requestCode: Int,
        triggerAtMillis: Long,
        reminder: ReminderEntity,
        isDayBefore: Boolean
    ) {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            putExtra(NotificationConstants.EXTRA_REMINDER_ID, reminder.id)
            putExtra(NotificationConstants.EXTRA_REMINDER_TITLE, reminder.title)
            putExtra(NotificationConstants.EXTRA_REMINDER_NOTE, reminder.note)
            putExtra(NotificationConstants.EXTRA_IS_DAY_BEFORE, isDayBefore)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            if (canScheduleExact()) {
                val showIntent = Intent(context, com.example.MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(NotificationConstants.EXTRA_OPEN_REMINDER_ID, reminder.id)
                }
                val showPi = PendingIntent.getActivity(
                    context,
                    (reminder.id * 10 + 9).toInt(),
                    showIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAtMillis, showPi), pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        }
    }

    fun cancel(reminderId: Long) {
        listOf((reminderId * 2).toInt(), (reminderId * 2 + 1).toInt()).forEach { reqCode ->
            val intent = Intent(context, ReminderAlarmReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                alarmManager.cancel(pi)
                pi.cancel()
            }
        }
    }

    suspend fun rescheduleAll(db: XTrackDatabase) {
        val active = db.reminderDao().getActive()
        active.forEach { schedule(it) }
    }
}

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(NotificationConstants.EXTRA_REMINDER_ID, -1L)
        if (id <= 0L) return
        val title = intent.getStringExtra(NotificationConstants.EXTRA_REMINDER_TITLE) ?: "Reminder"
        val note = intent.getStringExtra(NotificationConstants.EXTRA_REMINDER_NOTE)
        val isDayBefore = intent.getBooleanExtra(NotificationConstants.EXTRA_IS_DAY_BEFORE, false)

        val helper = NotificationHelper(context)
        helper.createChannels()
        helper.showReminderNotification(id, title, note, isDayBefore)
    }
}

class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(NotificationConstants.EXTRA_REMINDER_ID, -1L)
        if (id <= 0L) return
        val action = intent.action ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = XTrackDatabase.getInstance(context)
                val scheduler = ReminderScheduler(context)
                val notif = NotificationHelper(context)
                val rem = db.reminderDao().getById(id) ?: return@launch

                when (action) {
                    NotificationConstants.ACTION_REMINDER_DONE -> {
                        val updated = when (rem.repeat) {
                            ReminderRepeat.MONTHLY -> rem.copy(
                                epochDay = DateUtils.addMonths(rem.epochDay, 1),
                                done = false
                            )
                            ReminderRepeat.YEARLY -> rem.copy(
                                epochDay = DateUtils.addYears(rem.epochDay, 1),
                                done = false
                            )
                            else -> rem.copy(done = true)
                        }
                        db.reminderDao().update(updated)
                        if (updated.done) scheduler.cancel(id) else scheduler.schedule(updated)
                        notif.cancelReminderNotifications(id)
                    }

                    NotificationConstants.ACTION_REMINDER_SNOOZE -> {
                        val snoozed = rem.copy(epochDay = DateUtils.todayEpochDay() + 1L, done = false)
                        db.reminderDao().update(snoozed)
                        scheduler.schedule(snoozed)
                        notif.cancelReminderNotifications(id)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val db = XTrackDatabase.getInstance(context)
                    ReminderScheduler(context).rescheduleAll(db)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
