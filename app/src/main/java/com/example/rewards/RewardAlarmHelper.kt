package com.example.rewards

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.local.XTrackDatabase
import com.example.domain.util.DateUtils
import com.example.platform.NotificationConstants
import com.example.platform.ReminderAlarmReceiver

/**
 * Schedules and cancels 9:00 AM IST reward notifications using the existing AlarmManager
 * and [ReminderAlarmReceiver] infrastructure:
 * - 7 days and 1 day before cycleEnd for active unredeemed offers
 * - 3 days before codeExpiry for redemptions with an unused code
 */
class RewardAlarmHelper(private val context: Context) {

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    companion object {
        const val EXTRA_REWARD_ALERT = "extra_reward_alert"
        const val EXTRA_REWARD_NOTIF_ID = "extra_reward_notif_id"
        const val EXTRA_REWARD_TITLE = "extra_reward_title"
        const val EXTRA_REWARD_BODY = "extra_reward_body"
        const val EXTRA_REWARD_OFFER_ID = "extra_reward_offer_id"
        const val EXTRA_REWARD_CYCLE_KEY = "extra_reward_cycle_key"
        const val EXTRA_REWARD_REDEMPTION_ID = "extra_reward_redemption_id"

        private const val OFFER_7D_BASE = 700_000
        private const val OFFER_1D_BASE = 750_000
        private const val CODE_3D_BASE = 800_000
        private const val CYCLE_ROLLOVER_REQ = 890_001
    }

    private fun canScheduleExact(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    suspend fun rescheduleAll(db: XTrackDatabase) {
        val dao = db.rewardDao()
        // Query ALL offers (including paused) so stale alarms for paused offers are always cancelled.
        val allOffers = dao.getAllOffers()
        val cardsById = dao.getCards().associateBy { it.id }
        val redemptions = dao.getAllRedemptions()
        val redemptionsByOffer = redemptions.groupBy { it.offerId }

        val tz = DateUtils.appTimeZone()
        val today = RewardCycleCalculator.todayEpochDay(timeZone = tz)
        val now = System.currentTimeMillis()
        var earliestNextCycleStart: Long? = null

        allOffers.forEach { offer ->
            val cardName = cardsById[offer.cardId]?.name ?: "Card"
            val redeemedKeys = redemptionsByOffer[offer.id].orEmpty().map { it.cycleKey }.toSet()
            val nextStart = scheduleOfferAlarmsInternal(offer, cardName, redeemedKeys, today, now)
            if (nextStart != null && (earliestNextCycleStart == null || nextStart < earliestNextCycleStart!!)) {
                earliestNextCycleStart = nextStart
            }
        }

        // Schedule 3-day advance alerts for unused codes with an expiry date
        val offersById = allOffers.associateBy { it.id }
        redemptions.forEach { redemption ->
            val offerTitle = offersById[redemption.offerId]?.title ?: "Reward code"
            scheduleRedemptionAlarmInternal(redemption, offerTitle, now)
        }

        // Arm a quiet rollover refresh on the earliest upcoming cycle start so newly reset cycles get scheduled
        earliestNextCycleStart?.let { nextStartDay ->
            val rolloverTrigger = RewardCycleCalculator.triggerMillisInKolkata(nextStartDay, 0, 15, tz)
            if (rolloverTrigger > now) {
                scheduleCycleRolloverRefresh(rolloverTrigger)
            }
        }
    }

    /** Targeted reschedule for a single offer edit/redemption (avoids cancelling/re-registering unrelated alarms). */
    suspend fun rescheduleOffer(db: XTrackDatabase, offerId: Long) {
        val dao = db.rewardDao()
        val offer = dao.getOfferById(offerId)
        if (offer == null) {
            cancelOfferAlarms(offerId)
            return
        }
        val tz = DateUtils.appTimeZone()
        val cardName = dao.getCardById(offer.cardId)?.name ?: "Card"
        val redeemedKeys = dao.getRedemptionsForOffer(offerId).map { it.cycleKey }.toSet()
        val today = RewardCycleCalculator.todayEpochDay(timeZone = tz)
        val now = System.currentTimeMillis()
        val nextStart = scheduleOfferAlarmsInternal(offer, cardName, redeemedKeys, today, now)
        if (nextStart != null) {
            val rolloverTrigger = RewardCycleCalculator.triggerMillisInKolkata(nextStart, 0, 15, tz)
            if (rolloverTrigger > now) {
                scheduleCycleRolloverRefresh(rolloverTrigger)
            }
        }
    }

    /** Targeted reschedule for a single redemption code edit/toggle. */
    suspend fun rescheduleRedemption(db: XTrackDatabase, redemptionId: Long) {
        val dao = db.rewardDao()
        val redemption = dao.getRedemptionById(redemptionId)
        if (redemption == null) {
            cancelCodeAlarm(redemptionId)
            return
        }
        val offerTitle = dao.getOfferById(redemption.offerId)?.title ?: "Reward code"
        scheduleRedemptionAlarmInternal(redemption, offerTitle, System.currentTimeMillis())
    }

    private fun scheduleOfferAlarmsInternal(
        offer: RewardOfferEntity,
        cardName: String,
        redeemedKeys: Set<String>,
        today: Long,
        now: Long
    ): Long? {
        cancelOfferAlarms(offer.id)
        if (!offer.isActive) return null

        val cycle = RewardCycleCalculator.currentCycle(offer, today)
        val nextStart = cycle.cycleEnd + 1L

        if (cycle.cycleKey !in redeemedKeys) {
            val sevenDaysBefore = cycle.cycleEnd - 7L
            val oneDayBefore = cycle.cycleEnd - 1L

            val tz = DateUtils.appTimeZone()
            val trigger7d = RewardCycleCalculator.triggerMillisInKolkata(sevenDaysBefore, 9, 0, tz)
            if (trigger7d > now) {
                scheduleAlert(
                    requestCode = offerRequestCode(OFFER_7D_BASE, offer.id),
                    notifId = offerRequestCode(OFFER_7D_BASE, offer.id),
                    triggerAtMillis = trigger7d,
                    title = "Reward expiring in 7 days",
                    body = "${offer.title} ($cardName) ends in 7 days",
                    offerId = offer.id,
                    cycleKey = cycle.cycleKey
                )
            }

            val trigger1d = RewardCycleCalculator.triggerMillisInKolkata(oneDayBefore, 9, 0, tz)
            if (trigger1d > now) {
                scheduleAlert(
                    requestCode = offerRequestCode(OFFER_1D_BASE, offer.id),
                    notifId = offerRequestCode(OFFER_1D_BASE, offer.id),
                    triggerAtMillis = trigger1d,
                    title = "Last day tomorrow: ${offer.title}",
                    body = "Redeem on $cardName before the cycle ends tomorrow",
                    offerId = offer.id,
                    cycleKey = cycle.cycleKey
                )
            }
        }
        return nextStart
    }

    private fun scheduleRedemptionAlarmInternal(
        redemption: RewardRedemptionEntity,
        offerTitle: String,
        now: Long
    ) {
        cancelCodeAlarm(redemption.id)
        val expiry = redemption.codeExpiry
        if (expiry != null && !redemption.isCodeUsed && !redemption.codeEncrypted.isNullOrBlank()) {
            val threeDaysBefore = expiry - 3L
            val trigger3d = RewardCycleCalculator.triggerMillisInKolkata(threeDaysBefore, 9, 0, DateUtils.appTimeZone())
            if (trigger3d > now) {
                scheduleAlert(
                    requestCode = codeRequestCode(redemption.id),
                    notifId = codeRequestCode(redemption.id),
                    triggerAtMillis = trigger3d,
                    title = "Code expiring in 3 days",
                    body = "$offerTitle code is still marked Not used",
                    redemptionId = redemption.id
                )
            }
        }
    }

    fun cancelOfferAlarms(offerId: Long) {
        cancelRequest(offerRequestCode(OFFER_7D_BASE, offerId))
        cancelRequest(offerRequestCode(OFFER_1D_BASE, offerId))
    }

    fun cancelCodeAlarm(redemptionId: Long) {
        cancelRequest(codeRequestCode(redemptionId))
    }

    private fun scheduleAlert(
        requestCode: Int,
        notifId: Int,
        triggerAtMillis: Long,
        title: String,
        body: String,
        offerId: Long = -1L,
        cycleKey: String? = null,
        redemptionId: Long = -1L
    ) {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            putExtra(EXTRA_REWARD_ALERT, true)
            putExtra(EXTRA_REWARD_NOTIF_ID, notifId)
            putExtra(EXTRA_REWARD_TITLE, title)
            putExtra(EXTRA_REWARD_BODY, body)
            if (offerId > 0L) putExtra(EXTRA_REWARD_OFFER_ID, offerId)
            if (!cycleKey.isNullOrBlank()) putExtra(EXTRA_REWARD_CYCLE_KEY, cycleKey)
            if (redemptionId > 0L) putExtra(EXTRA_REWARD_REDEMPTION_ID, redemptionId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            if (canScheduleExact()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        }
    }

    private fun scheduleCycleRolloverRefresh(triggerAtMillis: Long) {
        val intent = Intent(context, com.example.platform.ReminderActionReceiver::class.java).apply {
            action = NotificationConstants.ACTION_REFRESH_TODAY_TASKS
        }
        val pi = PendingIntent.getBroadcast(
            context,
            CYCLE_ROLLOVER_REQ,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        }
    }

    private fun cancelRequest(requestCode: Int) {
        val intent = Intent(context, ReminderAlarmReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    private fun offerRequestCode(base: Int, offerId: Long): Int = base + (offerId % 40_000L).toInt()
    private fun codeRequestCode(redemptionId: Long): Int = CODE_3D_BASE + (redemptionId % 80_000L).toInt()
}
