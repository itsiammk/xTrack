package com.example

import android.app.Application
import com.example.ai.CommandParser
import com.example.ai.GeminiCommandParser
import com.example.ai.XTrackAiAssistant
import com.example.data.local.XTrackDatabase
import com.example.data.prefs.PreferencesRepository
import com.example.data.repository.XTrackRepository
import com.example.domain.CommandExecutor
import com.example.domain.InboxPipeline
import com.example.domain.export.ExcelExporter
import com.example.domain.export.JsonBackupManager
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
    val db: XTrackDatabase = XTrackDatabase.getInstance(context)
    val prefs: PreferencesRepository = PreferencesRepository(context)
    val repository: XTrackRepository = XTrackRepository(db)
    val connectivity: ConnectivityMonitor = ConnectivityMonitor(context)
    val notifications: NotificationHelper = NotificationHelper(context)
    val reminderScheduler: ReminderScheduler = ReminderScheduler(context)
    val rewardCodeVault: RewardCodeVault = RewardCodeVault(context)
    val rewardAlarmHelper: RewardAlarmHelper = RewardAlarmHelper(context)
    val rewardRepository: RewardRepository = RewardRepository(db, rewardCodeVault, rewardAlarmHelper)
    val commandParser: CommandParser = GeminiCommandParser(prefs)
    val aiAssistant: XTrackAiAssistant = XTrackAiAssistant(prefs)
    val commandExecutor: CommandExecutor = CommandExecutor(db, prefs, rewardRepository)
    val inboxPipeline: InboxPipeline = InboxPipeline(
        context = context,
        db = db,
        prefs = prefs,
        parser = commandParser,
        connectivity = connectivity,
        notifications = notifications
    )
    val excelExporter: ExcelExporter = ExcelExporter(context, db)
    val jsonBackupManager: JsonBackupManager = JsonBackupManager(context, db, prefs, rewardCodeVault)
}

class XTrackApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // NOTE: Firebase App Check is intentionally NOT initialized here.
        // It is strictly initialized in MainActivity.onCreate(savedInstanceState) with the launch intent.
        container = AppContainer(this)
        container.notifications.createChannels()
        InboxPipeline.scheduleDailyWorker(this)
        InboxPipeline.schedulePendingTasksWorker(this)
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                val userPrefs = container.prefs.getCurrent()
                DateUtils.setTimeZoneId(userPrefs.timeZoneMode.zoneId)
            }
        }
    }
}
