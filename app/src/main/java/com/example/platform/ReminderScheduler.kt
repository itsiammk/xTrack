package com.example.platform

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.room.withTransaction
import com.example.data.local.AccountType
import com.example.data.local.BuyDueType
import com.example.data.local.ReminderEntity
import com.example.data.local.ReminderRepeat
import com.example.data.local.XTrackDatabase
import com.example.data.prefs.PreferencesRepository
import com.example.domain.util.DateUtils
import com.example.rewards.RewardAlarmHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderScheduler(private val context: Context) {
    companion object {
        const val EXTRA_CC_DUE_ALERT = "extra_cc_due_alert"
        const val EXTRA_CC_ACCOUNT_ID = "extra_cc_account_id"
        const val EXTRA_CC_ACCOUNT_NAME = "extra_cc_account_name"
        const val EXTRA_CC_DAYS_BEFORE = "extra_cc_days_before"
        private const val CC_REQ_CODE_BASE = 850_000
    }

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
        val anchor = if (reminder.anchorDay in 1..31) reminder.anchorDay else DateUtils.epochDayToYmd(reminder.epochDay).third
        var mainTrigger = DateUtils.toLocalTriggerMillis(targetEpochDay, normalizedTime)

        // For repeating reminders, ensure the next future alert is always armed cleanly without anchor drift
        if (mainTrigger <= now && reminder.repeat != ReminderRepeat.NONE) {
            var guard = 0
            while (mainTrigger <= now && guard < 400) {
                val nextDay = DateUtils.nextReminderEpochDay(targetEpochDay, reminder.repeat, anchor)
                if (nextDay == targetEpochDay) break
                targetEpochDay = nextDay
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
        if (reminder.notifyDayBefore && reminder.repeat != ReminderRepeat.DAILY) {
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

    /** Arms a lightweight daily 00:01 refresh so today's persistent task notification appears every morning. */
    fun scheduleMidnightTodaySync() {
        val tomorrow = DateUtils.todayEpochDay() + 1L
        val triggerAt = DateUtils.toLocalTriggerMillis(tomorrow, "00:01")
        val intent = Intent(context, ReminderActionReceiver::class.java).apply {
            action = NotificationConstants.ACTION_REFRESH_TODAY_TASKS
        }
        val pi = PendingIntent.getBroadcast(
            context,
            90_001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    /**
     * Arms a recurring re-alert for uncompleted tasks due today/overdue.
     * Respects quiet night hours (22:00–07:59 in the app's active Local/IST timezone) by snapping to 08:00 AM.
     */
    fun schedulePendingTasksRepeatAlarm(
        delayMinutes: Long = 90L,
        forceReschedule: Boolean = true
    ) {
        val intent = Intent(context, ReminderActionReceiver::class.java).apply {
            action = NotificationConstants.ACTION_RENOTIFY_TODAY_TASKS
        }
        if (!forceReschedule) {
            val existing = PendingIntent.getBroadcast(
                context,
                90_002,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (existing != null) return
        }

        val rawTrigger = System.currentTimeMillis() + delayMinutes * 60_000L
        val targetHour = DateUtils.hourOfDayMillis(rawTrigger)
        val triggerAt = when {
            targetHour >= 22 -> DateUtils.toLocalTriggerMillis(
                DateUtils.epochDayFromMillis(rawTrigger) + 1L,
                "08:00"
            )
            targetHour < 8 -> DateUtils.toLocalTriggerMillis(
                DateUtils.epochDayFromMillis(rawTrigger),
                "08:00"
            )
            else -> rawTrigger
        }

        val pi = PendingIntent.getBroadcast(
            context,
            90_002,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            if (canScheduleExact()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }
    }

    fun cancelPendingTasksRepeatAlarm() {
        val intent = Intent(context, ReminderActionReceiver::class.java).apply {
            action = NotificationConstants.ACTION_RENOTIFY_TODAY_TASKS
        }
        val pi = PendingIntent.getBroadcast(
            context,
            90_002,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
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

    suspend fun scheduleCreditCardDueAlerts(db: XTrackDatabase) {
        val now = System.currentTimeMillis()
        val today = DateUtils.todayEpochDay()
        val accounts = db.accountDao().getAll()
        accounts.forEach { acc ->
            cancelCreditCardDueAlerts(acc.id)
            if (acc.archived || acc.type != AccountType.CREDIT_CARD) return@forEach
            val dueDay = acc.dueDay?.takeIf { it in 1..31 } ?: return@forEach
            val nextDue = DateUtils.nextOccurrenceOfDayOfMonth(dueDay, today)
            val offsets = listOf(3, 0)
            offsets.forEachIndexed { idx, daysBefore ->
                val triggerDay = nextDue - daysBefore.toLong()
                val triggerMillis = DateUtils.toLocalTriggerMillis(triggerDay, "09:00")
                if (triggerMillis > now) {
                    val reqCode = CC_REQ_CODE_BASE + (acc.id * 4L + idx).toInt()
                    val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
                        putExtra(EXTRA_CC_DUE_ALERT, true)
                        putExtra(EXTRA_CC_ACCOUNT_ID, acc.id)
                        putExtra(EXTRA_CC_ACCOUNT_NAME, acc.name)
                        putExtra(EXTRA_CC_DAYS_BEFORE, daysBefore)
                    }
                    val pi = PendingIntent.getBroadcast(
                        context,
                        reqCode,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    runCatching {
                        if (canScheduleExact()) {
                            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi)
                        } else {
                            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi)
                        }
                    }
                }
            }
        }
    }

    fun cancelCreditCardDueAlerts(accountId: Long) {
        listOf(0, 1).forEach { idx ->
            val reqCode = CC_REQ_CODE_BASE + (accountId * 4L + idx).toInt()
            val pi = PendingIntent.getBroadcast(
                context,
                reqCode,
                Intent(context, ReminderAlarmReceiver::class.java),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                alarmManager.cancel(pi)
                pi.cancel()
            }
        }
    }

    suspend fun rescheduleAll(db: XTrackDatabase) {
        val prefs = PreferencesRepository(context).getCurrent()
        DateUtils.setTimeZoneId(prefs.timeZoneMode.zoneId)
        val active = db.reminderDao().getActive()
        active.forEach { schedule(it) }
        scheduleMidnightTodaySync()
        NotificationHelper(context).syncTodayTasksNotification(
            db = db,
            alertUser = false,
            repeatEnabled = prefs.repeatPendingAlertsEnabled
        )
        RewardAlarmHelper(context).rescheduleAll(db)
        scheduleCreditCardDueAlerts(db)
    }
}

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getBooleanExtra(RewardAlarmHelper.EXTRA_REWARD_ALERT, false)) {
            val notifId = intent.getIntExtra(RewardAlarmHelper.EXTRA_REWARD_NOTIF_ID, 700_000)
            val title = intent.getStringExtra(RewardAlarmHelper.EXTRA_REWARD_TITLE) ?: "Reward expiring soon"
            val body = intent.getStringExtra(RewardAlarmHelper.EXTRA_REWARD_BODY) ?: "Open xTrack Rewards to redeem"
            val offerId = intent.getLongExtra(RewardAlarmHelper.EXTRA_REWARD_OFFER_ID, -1L)
            val cycleKey = intent.getStringExtra(RewardAlarmHelper.EXTRA_REWARD_CYCLE_KEY)
            val redemptionId = intent.getLongExtra(RewardAlarmHelper.EXTRA_REWARD_REDEMPTION_ID, -1L)

            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val dao = XTrackDatabase.getInstance(context).rewardDao()
                    val shouldNotify = when {
                        offerId > 0L && !cycleKey.isNullOrBlank() -> {
                            val offer = dao.getOfferById(offerId)
                            offer != null && offer.isActive && dao.getRedemptionForCycle(offerId, cycleKey) == null
                        }
                        redemptionId > 0L -> {
                            val r = dao.getRedemptionById(redemptionId)
                            r != null && !r.isCodeUsed && !r.codeEncrypted.isNullOrBlank()
                        }
                        else -> true
                    }
                    if (shouldNotify) {
                        val helper = NotificationHelper(context)
                        helper.createChannels()
                        helper.showRewardNotification(notifId, title, body)
                    }
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }

        if (intent.getBooleanExtra(ReminderScheduler.EXTRA_CC_DUE_ALERT, false)) {
            val accId = intent.getLongExtra(ReminderScheduler.EXTRA_CC_ACCOUNT_ID, -1L)
            val accName = intent.getStringExtra(ReminderScheduler.EXTRA_CC_ACCOUNT_NAME) ?: "Credit card"
            val daysBefore = intent.getIntExtra(ReminderScheduler.EXTRA_CC_DAYS_BEFORE, 0)
            if (accId <= 0L) return
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val db = XTrackDatabase.getInstance(context)
                    val acc = db.accountDao().getById(accId)
                    if (acc != null && !acc.archived && acc.type == AccountType.CREDIT_CARD && acc.dueDay != null) {
                        val title = if (daysBefore == 0) "$accName bill due today" else "$accName bill due in ${daysBefore}d"
                        val body = "Open xTrack Money to review your balance and avoid late fees."
                        val helper = NotificationHelper(context)
                        helper.createChannels()
                        helper.showCreditCardDueNotification(accId, title, body)
                    }
                    ReminderScheduler(context).scheduleCreditCardDueAlerts(db)
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }

        val id = intent.getLongExtra(NotificationConstants.EXTRA_REMINDER_ID, -1L)
        if (id <= 0L) return
        val title = intent.getStringExtra(NotificationConstants.EXTRA_REMINDER_TITLE) ?: "Reminder"
        val note = intent.getStringExtra(NotificationConstants.EXTRA_REMINDER_NOTE)
        val isDayBefore = intent.getBooleanExtra(NotificationConstants.EXTRA_IS_DAY_BEFORE, false)

        val helper = NotificationHelper(context)
        helper.createChannels()
        helper.showReminderNotification(id, title, note, isDayBefore)

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = PreferencesRepository(context).getCurrent()
                DateUtils.setTimeZoneId(prefs.timeZoneMode.zoneId)
                val db = XTrackDatabase.getInstance(context)
                helper.syncTodayTasksNotification(
                    db = db,
                    alertUser = false,
                    repeatEnabled = prefs.repeatPendingAlertsEnabled
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = PreferencesRepository(context).getCurrent()
                DateUtils.setTimeZoneId(prefs.timeZoneMode.zoneId)
                val repeatEnabled = prefs.repeatPendingAlertsEnabled
                val db = XTrackDatabase.getInstance(context)
                val scheduler = ReminderScheduler(context)
                val notif = NotificationHelper(context)

                when (action) {
                    NotificationConstants.ACTION_REMINDER_DONE -> {
                        val id = intent.getLongExtra(NotificationConstants.EXTRA_REMINDER_ID, -1L)
                        if (id <= 0L) return@launch
                        val rem = db.reminderDao().getById(id) ?: return@launch
                        val updated = completeReminderWithHistory(db, rem)
                        if (updated.done) scheduler.cancel(id) else scheduler.schedule(updated)
                        notif.cancelReminderNotifications(id)
                        notif.syncTodayTasksNotification(db, alertUser = false, repeatEnabled = repeatEnabled)
                    }

                    NotificationConstants.ACTION_REMINDER_SNOOZE -> {
                        val id = intent.getLongExtra(NotificationConstants.EXTRA_REMINDER_ID, -1L)
                        if (id <= 0L) return@launch
                        val rem = db.reminderDao().getById(id) ?: return@launch
                        val snoozed = rem.copy(epochDay = DateUtils.todayEpochDay() + 1L, done = false)
                        db.reminderDao().update(snoozed)
                        scheduler.schedule(snoozed)
                        notif.cancelReminderNotifications(id)
                        notif.syncTodayTasksNotification(db, alertUser = false, repeatEnabled = repeatEnabled)
                    }

                    NotificationConstants.ACTION_CLEAR_TODAY_TASKS -> {
                        val today = DateUtils.todayEpochDay()
                        db.reminderDao().getActive()
                            .filter { it.epochDay <= today }
                            .forEach { rem ->
                                val updated = completeReminderWithHistory(db, rem)
                                if (updated.done) scheduler.cancel(rem.id) else scheduler.schedule(updated)
                                notif.cancelReminderNotifications(rem.id)
                            }
                        db.todoDao().getAll()
                            .filter { !it.done && it.dueEpochDay != null && it.dueEpochDay <= today }
                            .forEach { todo ->
                                db.todoDao().update(todo.copy(done = true))
                            }
                        db.buyItemDao().getAll()
                            .filter { !it.done && (it.dueType == BuyDueType.TODAY || (it.dueEpochDay != null && it.dueEpochDay <= today)) }
                            .forEach { buy ->
                                db.buyItemDao().update(buy.copy(done = true))
                            }
                        notif.syncTodayTasksNotification(db, alertUser = false, repeatEnabled = repeatEnabled)
                    }

                    NotificationConstants.ACTION_REFRESH_TODAY_TASKS -> {
                        scheduler.scheduleMidnightTodaySync()
                        RewardAlarmHelper(context).rescheduleAll(db)
                        notif.syncTodayTasksNotification(db, alertUser = false, repeatEnabled = repeatEnabled)
                    }

                    NotificationConstants.ACTION_RENOTIFY_TODAY_TASKS -> {
                        if (repeatEnabled) {
                            notif.syncTodayTasksNotification(db, alertUser = true, repeatEnabled = true)
                        } else {
                            scheduler.cancelPendingTasksRepeatAlarm()
                        }
                    }

                    NotificationConstants.ACTION_TODAY_TASKS_DISMISSED -> {
                        if (repeatEnabled) {
                            val today = DateUtils.todayEpochDay()
                            val hasPending = db.reminderDao().getActive().any { it.epochDay <= today } ||
                                db.todoDao().getAll().any { !it.done && it.dueEpochDay != null && it.dueEpochDay <= today } ||
                                db.buyItemDao().getAll().any { !it.done && (it.dueType == BuyDueType.TODAY || (it.dueEpochDay != null && it.dueEpochDay <= today)) }
                            if (hasPending) {
                                // Re-appear in 45 min if user swiped away without completing tasks
                                scheduler.schedulePendingTasksRepeatAlarm(delayMinutes = 45L, forceReschedule = true)
                            } else {
                                scheduler.cancelPendingTasksRepeatAlarm()
                            }
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun completeReminderWithHistory(db: XTrackDatabase, rem: ReminderEntity): ReminderEntity {
        val now = System.currentTimeMillis()
        val anchor = if (rem.anchorDay in 1..31) rem.anchorDay else DateUtils.epochDayToYmd(rem.epochDay).third
        return db.withTransaction {
            if (rem.repeat == ReminderRepeat.NONE) {
                val completed = rem.copy(done = true, anchorDay = anchor, completedAt = now)
                db.reminderDao().update(completed)
                completed
            } else {
                val historyEntry = rem.copy(
                    id = 0L,
                    done = true,
                    notifyDayBefore = false,
                    anchorDay = anchor,
                    completedAt = now
                )
                db.reminderDao().insert(historyEntry)
                val nextDay = DateUtils.nextReminderEpochDay(rem.epochDay, rem.repeat, anchor)
                val nextActive = rem.copy(epochDay = nextDay, done = false, anchorDay = anchor, completedAt = null)
                db.reminderDao().update(nextActive)
                nextActive
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            action == Intent.ACTION_DATE_CHANGED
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
