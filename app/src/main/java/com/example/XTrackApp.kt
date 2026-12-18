package com.example

import android.app.Application
import com.example.ai.CommandParser
import com.example.ai.GeminiCommandParser
import com.example.ai.SmsAiParser
import com.example.ai.SmsGeminiFallbackParser
import com.example.ai.XTrackAiAssistant
import com.example.data.local.XTrackDatabase
import com.example.data.prefs.PreferencesRepository
import com.example.data.repository.XTrackRepository
import com.example.domain.CommandExecutor
import com.example.domain.InboxPipeline
import com.example.domain.export.ExcelExporter
import com.example.domain.export.JsonBackupManager
import com.example.domain.sms.MerchantMemoryManager
import com.example.domain.sms.SmsEditLearner
import com.example.domain.sms.SmsHistoricalScanner
import com.example.domain.sms.SmsProcessorPipeline
import com.example.domain.util.DateUtils
import com.example.platform.ConnectivityMonitor
import com.example.platform.NotificationHelper
import com.example.platform.ReminderScheduler
import com.example.rewards.RewardAlarmHelper
import com.example.rewards.RewardCodeVault
import com.example.rewards.RewardRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AppContainer(context: Application) {
    val db: XTrackDatabase by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { XTrackDatabase.getInstance(context) }
    val prefs: PreferencesRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { PreferencesRepository(context) }
    val repository: XTrackRepository by lazy { XTrackRepository(db) }
    val connectivity: ConnectivityMonitor by lazy { ConnectivityMonitor(context) }
    val notifications: NotificationHelper by lazy { NotificationHelper(context) }
    val reminderScheduler: ReminderScheduler by lazy { ReminderScheduler(context) }
    val rewardCodeVault: RewardCodeVault by lazy { RewardCodeVault(context) }
    val rewardAlarmHelper: RewardAlarmHelper by lazy { RewardAlarmHelper(context) }
    val rewardRepository: RewardRepository by lazy { RewardRepository(db, rewardCodeVault, rewardAlarmHelper) }
    val commandParser: CommandParser by lazy { GeminiCommandParser(prefs) }
    val aiAssistant: XTrackAiAssistant by lazy { XTrackAiAssistant(prefs) }
    val smsAiParser: SmsAiParser by lazy { SmsGeminiFallbackParser(prefs) }
    val merchantMemoryManager: MerchantMemoryManager by lazy { MerchantMemoryManager(db) }
    val smsEditLearner: SmsEditLearner by lazy { SmsEditLearner(db, prefs, merchantMemoryManager) }
    val commandExecutor: CommandExecutor by lazy { CommandExecutor(db, prefs, rewardRepository) }
    val inboxPipeline: InboxPipeline by lazy {
        InboxPipeline(
            context = context,
            db = db,
            prefs = prefs,
            parser = commandParser,
            connectivity = connectivity,
            notifications = notifications
        )
    }
    val smsProcessorPipeline: SmsProcessorPipeline by lazy {
        SmsProcessorPipeline(
            db = db,
            prefs = prefs,
            notifications = notifications,
            inboxPipeline = inboxPipeline,
            connectivity = connectivity,
            smsAiParser = smsAiParser,
            merchantMemory = merchantMemoryManager,
            smsEditLearner = smsEditLearner
        )
    }
    val smsHistoricalScanner: SmsHistoricalScanner by lazy {
        SmsHistoricalScanner(context, db, prefs, smsProcessorPipeline)
    }
    val excelExporter: ExcelExporter by lazy { ExcelExporter(context, db) }
    val jsonBackupManager: JsonBackupManager by lazy { JsonBackupManager(context, db, prefs, rewardCodeVault) }
}

class XTrackApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // NOTE: Firebase App Check is intentionally NOT initialized here.
        // It is strictly initialized in MainActivity.onCreate(savedInstanceState) with the launch intent.
        container = AppContainer(this)
        CoroutineScope(Dispatchers.Default).launch {
            runCatching {
                val userPrefs = container.prefs.getCurrent()
                DateUtils.setTimeZoneId(userPrefs.timeZoneMode.zoneId)
            }
            runCatching { container.notifications.createChannels() }
            runCatching { container.smsProcessorPipeline.ensureStarterTemplatesSeeded() }
            runCatching { InboxPipeline.scheduleDailyWorker(this@XTrackApp) }
            runCatching { InboxPipeline.schedulePendingTasksWorker(this@XTrackApp) }
        }
    }
}
