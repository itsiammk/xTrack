package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ai.UserHabits
import com.example.ui.theme.AppColorTheme
import com.example.ui.theme.AppFont
import com.example.ui.theme.AppFontSize
import com.example.ui.theme.ColorThemeMode
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.xTrackDataStore: DataStore<Preferences> by preferencesDataStore(name = "xtrack_prefs")

enum class LockTimeout(val label: String, val millis: Long) {
    IMMEDIATELY("Immediately", 0L),
    ONE_MIN("1 minute", 60_000L),
    FIVE_MIN("5 minutes", 300_000L)
}

enum class AppTimeZoneMode(val label: String, val zoneId: String?) {
    LOCAL("Device Local", null),
    IST("India (IST)", "Asia/Kolkata")
}

enum class AiModelTier(
    val label: String,
    val subtitle: String,
    val primaryModelId: String?
) {
    AUTO_FAST(
        label = "Auto (3.5 Flash Lite first)",
        subtitle = "Fastest parsing (<1s), auto-upgrades complex bills & insights",
        primaryModelId = "gemini-3.5-flash-lite"
    ),
    FLASH_LITE(
        label = "Gemini 3.5 Flash Lite",
        subtitle = "Ultra-low latency & lowest cost for everyday commands",
        primaryModelId = "gemini-3.5-flash-lite"
    ),
    FLASH_38(
        label = "Gemini 3.8 Flash",
        subtitle = "Balanced speed & Hinglish reasoning",
        primaryModelId = "gemini-3.8-flash"
    ),
    HYDROGEN_4(
        label = "Gemini 4 Hydrogen",
        subtitle = "Highest reasoning accuracy for complex receipts & Q&A",
        primaryModelId = "gemini-4-hydrogen"
    ),
    CUSTOM(
        label = "Custom Model ID",
        subtitle = "Enter any Gemini model ID manually",
        primaryModelId = null
    )
}

data class UserPrefs(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val appColorTheme: AppColorTheme = AppColorTheme.DEFAULT,
    val colorThemeMode: ColorThemeMode = ColorThemeMode.SYSTEM,
    val appFont: AppFont = AppFont.MACBOOK,
    val appFontSize: AppFontSize = AppFontSize.M,
    val appLockEnabled: Boolean = false,
    val lockTimeout: LockTimeout = LockTimeout.ONE_MIN,
    val defaultAccountId: Long = 0L,
    val defaultReminderTime: String = "09:00",
    val defaultNotifyDayBefore: Boolean = true,
    val budgetAlertsEnabled: Boolean = true,
    val lastBackupAtMillis: Long = 0L,
    val customGeminiApiKey: String = "",
    val hasCustomGeminiApiKey: Boolean = false,
    val customGeminiApiKeyMask: String = "",
    val permissionsPromptShown: Boolean = false,
    val timeZoneMode: AppTimeZoneMode = AppTimeZoneMode.LOCAL,
    val repeatPendingAlertsEnabled: Boolean = true,
    val aiQuickSaveEnabled: Boolean = false,
    val aiHybridLocalEnabled: Boolean = true,
    val aiModelTier: AiModelTier = AiModelTier.AUTO_FAST,
    val customAiModelId: String = "",
    val smsAutoCaptureEnabled: Boolean = false,
    val smsAutoSaveThreshold: Int = 85,
    val smsTrackedSendersJson: String = "",
    val smsLastScanAtMillis: Long = 0L,
    val smsLastScanSummary: String = "",
    val smsPermissionPromptShown: Boolean = false,
    val smsEditRulesJson: String = "",
    val smsNotificationCaptureEnabled: Boolean = false,
    val offlineOnlyMode: Boolean = false,
    val voiceLanguageTag: String = "en-IN",
    val dismissedNudgesJson: String = "",
    val lastSalaryPromptEpochDay: Long = 0L,
    val lastWeeklyResetEpochDay: Long = 0L,
    val monthlyIncomeHintPaise: Long = 0L,
    val notificationAllowlistPackages: String = "",
    val minBalanceBufferPaise: Long = 0L,
    val homeLayoutOrderCsv: String = "",
    val homeHiddenSectionsCsv: String = "",
    val homePreferredSummaryMetric: String = "AVAILABLE_TO_SPEND",
    val homeRecentTxCount: Int = 4
)

class PreferencesRepository(private val context: Context) {
    private val aiKeyVault = com.example.ai.AiKeyVault(context)
    private val fastSyncPrefs = context.applicationContext.getSharedPreferences("xtrack_fast_flags", Context.MODE_PRIVATE)

    @Volatile
    private var cachedLegacyKeyChecked = false

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val APP_COLOR_THEME = stringPreferencesKey("app_color_theme")
        val COLOR_THEME_MODE = stringPreferencesKey("color_theme_mode")
        val APP_FONT = stringPreferencesKey("app_font")
        val APP_FONT_SIZE = stringPreferencesKey("app_font_size")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val LOCK_TIMEOUT = stringPreferencesKey("lock_timeout")
        val DEFAULT_ACCOUNT_ID = longPreferencesKey("default_account_id")
        val DEFAULT_REMINDER_TIME = stringPreferencesKey("default_reminder_time")
        val DEFAULT_NOTIFY_DAY_BEFORE = booleanPreferencesKey("default_notify_day_before")
        val BUDGET_ALERTS_ENABLED = booleanPreferencesKey("budget_alerts_enabled")
        val LAST_BACKUP_MILLIS = longPreferencesKey("last_backup_millis")
        val USER_HABITS_JSON = stringPreferencesKey("ai_user_habits_json")
        val CUSTOM_GEMINI_API_KEY = stringPreferencesKey("custom_gemini_api_key") // Legacy plaintext key; migrated on read
        val CUSTOM_GEMINI_KEY_MASK = stringPreferencesKey("custom_gemini_key_mask")
        val PERMISSIONS_PROMPT_SHOWN = booleanPreferencesKey("permissions_prompt_shown")
        val TIME_ZONE_MODE = stringPreferencesKey("time_zone_mode")
        val REPEAT_PENDING_ALERTS = booleanPreferencesKey("repeat_pending_alerts")
        val AI_QUICK_SAVE_ENABLED = booleanPreferencesKey("ai_quick_save_enabled")
        val AI_HYBRID_LOCAL_ENABLED = booleanPreferencesKey("ai_hybrid_local_enabled")
        val AI_MODEL_TIER = stringPreferencesKey("ai_model_tier")
        val CUSTOM_AI_MODEL_ID = stringPreferencesKey("custom_ai_model_id")
        val MONTHLY_BRIEF_CACHE_JSON = stringPreferencesKey("ai_monthly_brief_cache_json")
        val SMS_AUTO_CAPTURE_ENABLED = booleanPreferencesKey("sms_auto_capture_enabled")
        val SMS_AUTO_SAVE_THRESHOLD = intPreferencesKey("sms_auto_save_threshold")
        val SMS_TRACKED_SENDERS_JSON = stringPreferencesKey("sms_tracked_senders_json")
        val SMS_LAST_SCAN_AT_MILLIS = longPreferencesKey("sms_last_scan_at_millis")
        val SMS_LAST_SCAN_SUMMARY = stringPreferencesKey("sms_last_scan_summary")
        val SMS_PERMISSION_PROMPT_SHOWN = booleanPreferencesKey("sms_permission_prompt_shown")
        val SMS_EDIT_RULES_JSON = stringPreferencesKey("sms_edit_rules_json")
        val SMS_NOTIFICATION_CAPTURE_ENABLED = booleanPreferencesKey("sms_notification_capture_enabled")
        val OFFLINE_ONLY_MODE = booleanPreferencesKey("offline_only_mode")
        val VOICE_LANGUAGE_TAG = stringPreferencesKey("voice_language_tag")
        val DISMISSED_NUDGES_JSON = stringPreferencesKey("dismissed_nudges_json")
        val LAST_SALARY_PROMPT_EPOCH_DAY = longPreferencesKey("last_salary_prompt_epoch_day")
        val LAST_WEEKLY_RESET_EPOCH_DAY = longPreferencesKey("last_weekly_reset_epoch_day")
        val MONTHLY_INCOME_HINT_PAISE = longPreferencesKey("monthly_income_hint_paise")
        val NOTIFICATION_ALLOWLIST_PACKAGES = stringPreferencesKey("notification_allowlist_packages")
        val MIN_BALANCE_BUFFER_PAISE = longPreferencesKey("min_balance_buffer_paise")
        val HOME_LAYOUT_ORDER_CSV = stringPreferencesKey("home_layout_order_csv")
        val HOME_HIDDEN_SECTIONS_CSV = stringPreferencesKey("home_hidden_sections_csv")
        val HOME_SUMMARY_METRIC = stringPreferencesKey("home_summary_metric")
        val HOME_RECENT_TX_COUNT = intPreferencesKey("home_recent_tx_count")
        val BUDGET_NOTIFIED_PREFIX = "budget_notified_"
        const val SYNC_APP_LOCK = "sync_app_lock_enabled"
    }

    val prefsFlow: Flow<UserPrefs> = context.xTrackDataStore.data.map { prefs ->
        val legacyPlain = prefs[Keys.CUSTOM_GEMINI_API_KEY].orEmpty().trim()
        val vaultHasKey = aiKeyVault.hasApiKey()
        val hasKey = vaultHasKey || legacyPlain.isNotEmpty()
        val mask = prefs[Keys.CUSTOM_GEMINI_KEY_MASK].orEmpty().ifBlank {
            if (legacyPlain.isNotEmpty()) "••••${legacyPlain.takeLast(4)}"
            else if (vaultHasKey) "••••"
            else ""
        }
        val lockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false
        if (fastSyncPrefs.getBoolean(Keys.SYNC_APP_LOCK, false) != lockEnabled) {
            fastSyncPrefs.edit().putBoolean(Keys.SYNC_APP_LOCK, lockEnabled).apply()
        }
        UserPrefs(
            themeMode = runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: "SYSTEM") }
                .getOrDefault(ThemeMode.SYSTEM),
            appColorTheme = runCatching { AppColorTheme.valueOf(prefs[Keys.APP_COLOR_THEME] ?: AppColorTheme.DEFAULT.name) }
                .getOrDefault(AppColorTheme.DEFAULT),
            colorThemeMode = runCatching { ColorThemeMode.valueOf(prefs[Keys.COLOR_THEME_MODE] ?: ColorThemeMode.SYSTEM.name) }
                .getOrDefault(ColorThemeMode.SYSTEM),
            appFont = runCatching { AppFont.valueOf(prefs[Keys.APP_FONT] ?: AppFont.MACBOOK.name) }
                .getOrDefault(AppFont.MACBOOK),
            appFontSize = runCatching { AppFontSize.valueOf(prefs[Keys.APP_FONT_SIZE] ?: AppFontSize.M.name) }
                .getOrDefault(AppFontSize.M),
            appLockEnabled = lockEnabled,
            lockTimeout = runCatching { LockTimeout.valueOf(prefs[Keys.LOCK_TIMEOUT] ?: "ONE_MIN") }
                .getOrDefault(LockTimeout.ONE_MIN),
            defaultAccountId = prefs[Keys.DEFAULT_ACCOUNT_ID] ?: 0L,
            defaultReminderTime = prefs[Keys.DEFAULT_REMINDER_TIME] ?: "09:00",
            defaultNotifyDayBefore = prefs[Keys.DEFAULT_NOTIFY_DAY_BEFORE] ?: true,
            budgetAlertsEnabled = prefs[Keys.BUDGET_ALERTS_ENABLED] ?: true,
            lastBackupAtMillis = prefs[Keys.LAST_BACKUP_MILLIS] ?: 0L,
            customGeminiApiKey = if (hasKey) mask else "",
            hasCustomGeminiApiKey = hasKey,
            customGeminiApiKeyMask = mask,
            permissionsPromptShown = prefs[Keys.PERMISSIONS_PROMPT_SHOWN] ?: false,
            timeZoneMode = runCatching { AppTimeZoneMode.valueOf(prefs[Keys.TIME_ZONE_MODE] ?: "LOCAL") }
                .getOrDefault(AppTimeZoneMode.LOCAL),
            repeatPendingAlertsEnabled = prefs[Keys.REPEAT_PENDING_ALERTS] ?: true,
            aiQuickSaveEnabled = prefs[Keys.AI_QUICK_SAVE_ENABLED] ?: false,
            aiHybridLocalEnabled = prefs[Keys.AI_HYBRID_LOCAL_ENABLED] ?: true,
            aiModelTier = runCatching { AiModelTier.valueOf(prefs[Keys.AI_MODEL_TIER] ?: AiModelTier.AUTO_FAST.name) }
                .getOrDefault(AiModelTier.AUTO_FAST),
            customAiModelId = prefs[Keys.CUSTOM_AI_MODEL_ID].orEmpty().trim(),
            smsAutoCaptureEnabled = prefs[Keys.SMS_AUTO_CAPTURE_ENABLED] ?: false,
            smsAutoSaveThreshold = (prefs[Keys.SMS_AUTO_SAVE_THRESHOLD] ?: 85).coerceIn(50, 100),
            smsTrackedSendersJson = prefs[Keys.SMS_TRACKED_SENDERS_JSON].orEmpty(),
            smsLastScanAtMillis = prefs[Keys.SMS_LAST_SCAN_AT_MILLIS] ?: 0L,
            smsLastScanSummary = prefs[Keys.SMS_LAST_SCAN_SUMMARY].orEmpty(),
            smsPermissionPromptShown = prefs[Keys.SMS_PERMISSION_PROMPT_SHOWN] ?: false,
            smsEditRulesJson = prefs[Keys.SMS_EDIT_RULES_JSON].orEmpty(),
            smsNotificationCaptureEnabled = prefs[Keys.SMS_NOTIFICATION_CAPTURE_ENABLED] ?: false,
            offlineOnlyMode = prefs[Keys.OFFLINE_ONLY_MODE] ?: false,
            voiceLanguageTag = prefs[Keys.VOICE_LANGUAGE_TAG].orEmpty().ifBlank { "en-IN" },
            dismissedNudgesJson = prefs[Keys.DISMISSED_NUDGES_JSON].orEmpty(),
            lastSalaryPromptEpochDay = prefs[Keys.LAST_SALARY_PROMPT_EPOCH_DAY] ?: 0L,
            lastWeeklyResetEpochDay = prefs[Keys.LAST_WEEKLY_RESET_EPOCH_DAY] ?: 0L,
            monthlyIncomeHintPaise = prefs[Keys.MONTHLY_INCOME_HINT_PAISE] ?: 0L,
            notificationAllowlistPackages = prefs[Keys.NOTIFICATION_ALLOWLIST_PACKAGES].orEmpty(),
            minBalanceBufferPaise = (prefs[Keys.MIN_BALANCE_BUFFER_PAISE] ?: 0L).coerceAtLeast(0L),
            homeLayoutOrderCsv = prefs[Keys.HOME_LAYOUT_ORDER_CSV].orEmpty(),
            homeHiddenSectionsCsv = prefs[Keys.HOME_HIDDEN_SECTIONS_CSV].orEmpty(),
            homePreferredSummaryMetric = prefs[Keys.HOME_SUMMARY_METRIC].orEmpty().ifBlank { "AVAILABLE_TO_SPEND" },
            homeRecentTxCount = (prefs[Keys.HOME_RECENT_TX_COUNT] ?: 4).coerceIn(3, 5)
        )
    }

    /** Fast synchronous read on cold start so LockScreen renders on frame 0 without Home flash. */
    fun isAppLockEnabledSync(): Boolean = fastSyncPrefs.getBoolean(Keys.SYNC_APP_LOCK, false)

    suspend fun getCurrent(): UserPrefs = prefsFlow.first()

    suspend fun setThemeMode(mode: ThemeMode) {
        context.xTrackDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAppColorTheme(colorTheme: AppColorTheme) {
        context.xTrackDataStore.edit { it[Keys.APP_COLOR_THEME] = colorTheme.name }
    }

    suspend fun setColorThemeMode(mode: ColorThemeMode) {
        context.xTrackDataStore.edit { it[Keys.COLOR_THEME_MODE] = mode.name }
    }

    suspend fun setAppFont(font: AppFont) {
        context.xTrackDataStore.edit { it[Keys.APP_FONT] = font.name }
    }

    suspend fun setAppFontSize(fontSize: AppFontSize) {
        context.xTrackDataStore.edit { it[Keys.APP_FONT_SIZE] = fontSize.name }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        fastSyncPrefs.edit().putBoolean(Keys.SYNC_APP_LOCK, enabled).apply()
        context.xTrackDataStore.edit { it[Keys.APP_LOCK_ENABLED] = enabled }
    }

    suspend fun setLockTimeout(timeout: LockTimeout) {
        context.xTrackDataStore.edit { it[Keys.LOCK_TIMEOUT] = timeout.name }
    }

    suspend fun setDefaultAccountId(accountId: Long) {
        context.xTrackDataStore.edit { it[Keys.DEFAULT_ACCOUNT_ID] = accountId }
    }

    suspend fun setDefaultReminderTime(time: String) {
        context.xTrackDataStore.edit { it[Keys.DEFAULT_REMINDER_TIME] = time }
    }

    suspend fun setDefaultNotifyDayBefore(enabled: Boolean) {
        context.xTrackDataStore.edit { it[Keys.DEFAULT_NOTIFY_DAY_BEFORE] = enabled }
    }

    suspend fun setBudgetAlertsEnabled(enabled: Boolean) {
        context.xTrackDataStore.edit { it[Keys.BUDGET_ALERTS_ENABLED] = enabled }
    }

    suspend fun setLastBackupMillis(millis: Long) {
        context.xTrackDataStore.edit { it[Keys.LAST_BACKUP_MILLIS] = millis }
    }

    suspend fun setTimeZoneMode(mode: AppTimeZoneMode) {
        context.xTrackDataStore.edit { it[Keys.TIME_ZONE_MODE] = mode.name }
    }

    suspend fun setRepeatPendingAlertsEnabled(enabled: Boolean) {
        context.xTrackDataStore.edit { it[Keys.REPEAT_PENDING_ALERTS] = enabled }
    }

    suspend fun setAiQuickSaveEnabled(enabled: Boolean) {
        context.xTrackDataStore.edit { it[Keys.AI_QUICK_SAVE_ENABLED] = enabled }
    }

    suspend fun setAiHybridLocalEnabled(enabled: Boolean) {
        context.xTrackDataStore.edit { it[Keys.AI_HYBRID_LOCAL_ENABLED] = enabled }
    }

    suspend fun setAiModelTier(tier: AiModelTier) {
        context.xTrackDataStore.edit { it[Keys.AI_MODEL_TIER] = tier.name }
    }

    suspend fun setCustomAiModelId(modelId: String) {
        context.xTrackDataStore.edit { it[Keys.CUSTOM_AI_MODEL_ID] = modelId.trim() }
    }

    /** Tracks highest budget alert threshold (0, 80, 100) notified for categoryId in YYYY-MM. */
    suspend fun getBudgetNotifiedLevel(categoryId: Long, monthKey: String): Int {
        val key = intPreferencesKey("${Keys.BUDGET_NOTIFIED_PREFIX}${categoryId}_$monthKey")
        return context.xTrackDataStore.data.first()[key] ?: 0
    }

    suspend fun setBudgetNotifiedLevel(categoryId: Long, monthKey: String, level: Int) {
        val key = intPreferencesKey("${Keys.BUDGET_NOTIFIED_PREFIX}${categoryId}_$monthKey")
        context.xTrackDataStore.edit { it[key] = level }
    }

    suspend fun getHabits(): UserHabits {
        val raw = context.xTrackDataStore.data.first()[Keys.USER_HABITS_JSON]
        return UserHabits.fromJsonString(raw)
    }

    suspend fun saveHabits(habits: UserHabits) {
        context.xTrackDataStore.edit { it[Keys.USER_HABITS_JSON] = habits.toJsonString() }
    }

    /**
     * Returns the decrypted custom Gemini API key from Android Keystore (cached in memory).
     * Transparently migrates any legacy plaintext key stored in DataStore into the encrypted vault.
     */
    suspend fun getCustomGeminiApiKey(): String {
        val vaulted = aiKeyVault.readApiKey()
        if (vaulted.isNotEmpty()) return vaulted
        if (cachedLegacyKeyChecked) return ""

        cachedLegacyKeyChecked = true
        val legacyPlain = context.xTrackDataStore.data.first()[Keys.CUSTOM_GEMINI_API_KEY].orEmpty().trim()
        if (legacyPlain.isNotEmpty()) {
            if (aiKeyVault.storeApiKey(legacyPlain)) {
                val mask = "••••${legacyPlain.takeLast(4)}"
                context.xTrackDataStore.edit {
                    it.remove(Keys.CUSTOM_GEMINI_API_KEY)
                    it[Keys.CUSTOM_GEMINI_KEY_MASK] = mask
                }
            }
            return legacyPlain
        }
        return ""
    }

    suspend fun setCustomGeminiApiKey(apiKey: String) {
        cachedLegacyKeyChecked = false
        val clean = apiKey.trim()
        if (clean.isEmpty()) {
            aiKeyVault.deleteApiKey()
            context.xTrackDataStore.edit {
                it.remove(Keys.CUSTOM_GEMINI_API_KEY)
                it.remove(Keys.CUSTOM_GEMINI_KEY_MASK)
            }
        } else {
            val stored = aiKeyVault.storeApiKey(clean)
            val mask = "••••${clean.takeLast(4)}"
            context.xTrackDataStore.edit {
                if (stored) {
                    it.remove(Keys.CUSTOM_GEMINI_API_KEY)
                } else {
                    it[Keys.CUSTOM_GEMINI_API_KEY] = clean
                }
                it[Keys.CUSTOM_GEMINI_KEY_MASK] = mask
            }
        }
    }

    fun clearCachedApiKey() {
        aiKeyVault.clearMemoryCache()
    }

    suspend fun getMonthlyBriefCacheJson(): String? {
        return context.xTrackDataStore.data.first()[Keys.MONTHLY_BRIEF_CACHE_JSON]
    }

    suspend fun saveMonthlyBriefCacheJson(json: String) {
        context.xTrackDataStore.edit { it[Keys.MONTHLY_BRIEF_CACHE_JSON] = json }
    }

    suspend fun setPermissionsPromptShown(shown: Boolean) {
        context.xTrackDataStore.edit { it[Keys.PERMISSIONS_PROMPT_SHOWN] = shown }
    }

    suspend fun setSmsAutoCaptureEnabled(enabled: Boolean) {
        context.xTrackDataStore.edit { it[Keys.SMS_AUTO_CAPTURE_ENABLED] = enabled }
    }

    suspend fun setSmsAutoSaveThreshold(threshold: Int) {
        context.xTrackDataStore.edit { it[Keys.SMS_AUTO_SAVE_THRESHOLD] = threshold.coerceIn(50, 100) }
    }

    suspend fun setSmsTrackedSendersJson(json: String) {
        context.xTrackDataStore.edit { it[Keys.SMS_TRACKED_SENDERS_JSON] = json }
    }

    suspend fun setSmsLastScan(atMillis: Long, summary: String) {
        context.xTrackDataStore.edit {
            it[Keys.SMS_LAST_SCAN_AT_MILLIS] = atMillis
            it[Keys.SMS_LAST_SCAN_SUMMARY] = summary
        }
    }

    suspend fun setSmsPermissionPromptShown(shown: Boolean) {
        context.xTrackDataStore.edit { it[Keys.SMS_PERMISSION_PROMPT_SHOWN] = shown }
    }

    suspend fun setSmsEditRulesJson(json: String) {
        context.xTrackDataStore.edit { it[Keys.SMS_EDIT_RULES_JSON] = json }
    }

    suspend fun setSmsNotificationCaptureEnabled(enabled: Boolean) {
        context.xTrackDataStore.edit { it[Keys.SMS_NOTIFICATION_CAPTURE_ENABLED] = enabled }
    }

    suspend fun setOfflineOnlyMode(enabled: Boolean) {
        context.xTrackDataStore.edit { it[Keys.OFFLINE_ONLY_MODE] = enabled }
    }

    suspend fun setVoiceLanguageTag(tag: String) {
        val normalized = if (tag == "hi-IN") "hi-IN" else "en-IN"
        context.xTrackDataStore.edit { it[Keys.VOICE_LANGUAGE_TAG] = normalized }
    }

    suspend fun setDismissedNudgesJson(json: String) {
        context.xTrackDataStore.edit { it[Keys.DISMISSED_NUDGES_JSON] = json }
    }

    suspend fun setLastSalaryPromptEpochDay(epochDay: Long) {
        context.xTrackDataStore.edit { it[Keys.LAST_SALARY_PROMPT_EPOCH_DAY] = epochDay }
    }

    suspend fun setLastWeeklyResetEpochDay(epochDay: Long) {
        context.xTrackDataStore.edit { it[Keys.LAST_WEEKLY_RESET_EPOCH_DAY] = epochDay }
    }

    suspend fun setMonthlyIncomeHintPaise(paise: Long) {
        context.xTrackDataStore.edit { it[Keys.MONTHLY_INCOME_HINT_PAISE] = paise.coerceAtLeast(0L) }
    }

    suspend fun setNotificationAllowlistPackages(csv: String) {
        context.xTrackDataStore.edit { it[Keys.NOTIFICATION_ALLOWLIST_PACKAGES] = csv }
    }

    suspend fun setMinBalanceBufferPaise(paise: Long) {
        context.xTrackDataStore.edit { it[Keys.MIN_BALANCE_BUFFER_PAISE] = paise.coerceAtLeast(0L) }
    }

    suspend fun setHomeLayoutOrderCsv(csv: String) {
        context.xTrackDataStore.edit { it[Keys.HOME_LAYOUT_ORDER_CSV] = csv }
    }

    suspend fun setHomeHiddenSectionsCsv(csv: String) {
        context.xTrackDataStore.edit { it[Keys.HOME_HIDDEN_SECTIONS_CSV] = csv }
    }

    suspend fun setHomePreferredSummaryMetric(metricName: String) {
        context.xTrackDataStore.edit { it[Keys.HOME_SUMMARY_METRIC] = metricName }
    }

    suspend fun setHomeRecentTxCount(count: Int) {
        context.xTrackDataStore.edit { it[Keys.HOME_RECENT_TX_COUNT] = count.coerceIn(3, 5) }
    }

    suspend fun resetHomeLayoutToDefault() {
        context.xTrackDataStore.edit {
            it.remove(Keys.HOME_LAYOUT_ORDER_CSV)
            it.remove(Keys.HOME_HIDDEN_SECTIONS_CSV)
            it.remove(Keys.HOME_SUMMARY_METRIC)
            it.remove(Keys.HOME_RECENT_TX_COUNT)
        }
    }
}
