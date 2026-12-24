package com.example.domain.export

import android.content.Context
import androidx.room.withTransaction
import com.example.ai.UserHabits
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.BudgetEntity
import com.example.data.local.BuyItemEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.ExpenseItemEntity
import com.example.data.local.InboxInputType
import com.example.data.local.InboxItemEntity
import com.example.data.local.InboxStatus
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.MerchantMemoryEntity
import com.example.data.local.MerchantMemoryType
import com.example.data.local.ParseTemplateEntity
import com.example.data.local.PersonEntity
import com.example.data.local.RecurringRuleEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TemplateCreator
import com.example.data.local.TodoEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionSource
import com.example.data.local.XTrackDatabase
import com.example.data.prefs.AiModelTier
import com.example.data.prefs.AppTimeZoneMode
import com.example.data.prefs.PreferencesRepository
import com.example.domain.sms.StarterSmsTemplates
import com.example.domain.util.DateUtils
import com.example.rewards.RewardAccountEntity
import com.example.rewards.RewardCardEntity
import com.example.rewards.RewardCardType
import com.example.rewards.RewardCodeVault
import com.example.rewards.RewardCycleBasis
import com.example.rewards.RewardFrequency
import com.example.rewards.RewardOfferEntity
import com.example.rewards.RewardRedemptionEntity
import com.example.ui.theme.AppFont
import com.example.ui.theme.AppFontSize
import com.example.ui.theme.ThemeMode
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class BackupPreview(
    val version: Int,
    val exportedAtMillis: Long?,
    val accountsCount: Int,
    val categoriesCount: Int,
    val peopleCount: Int,
    val transactionsCount: Int,
    val ledgerEntriesCount: Int,
    val remindersCount: Int,
    val todosCount: Int,
    val buyItemsCount: Int,
    val budgetsCount: Int,
    val recurringRulesCount: Int,
    val inboxItemsCount: Int,
    val rewardAccountsCount: Int = 0,
    val rewardCardsCount: Int = 0,
    val rewardOffersCount: Int = 0,
    val rewardRedemptionsCount: Int = 0,
    val rewardCodesCount: Int = 0,
    val hasEncryptedRewardCodes: Boolean = false
) {
    val totalRecords: Int
        get() = transactionsCount + ledgerEntriesCount + remindersCount + todosCount +
            buyItemsCount + budgetsCount + recurringRulesCount + inboxItemsCount +
            rewardAccountsCount + rewardCardsCount + rewardOffersCount + rewardRedemptionsCount
}

data class ImportResult(
    val importedCount: Int,
    val skippedDuplicates: Int = 0
)

class JsonBackupManager(
    private val context: Context,
    private val db: XTrackDatabase,
    private val prefs: PreferencesRepository,
    private val rewardCodeVault: RewardCodeVault = RewardCodeVault(context)
) {
    companion object {
        private val knownSectionKeys = listOf(
            "accounts", "categories", "people", "transactions",
            "ledgerEntries", "buyItems", "todos", "reminders",
            "budgets", "recurringRules", "inboxItems",
            "rewardAccounts", "rewardCards", "rewardOffers", "rewardRedemptions",
            "merchantMemories", "parseTemplates"
        )

        /** Parses and validates a JSON backup without mutating the database. Throws if invalid. */
        fun inspectBackup(rawJson: String): BackupPreview {
            val cleaned = rawJson.trim().removePrefix("\uFEFF")
            val root = JSONObject(cleaned)
            val hasKnownSection = knownSectionKeys.any { root.optJSONArray(it) != null }
            if (!hasKnownSection) {
                throw IllegalArgumentException("Not a valid xTrack backup file")
            }
            val encryptedObj = root.optJSONObject("rewardCodesEncrypted")
            val redemptionsArr = root.optJSONArray("rewardRedemptions")
            var codesCount = if (encryptedObj != null) root.optInt("encryptedRewardCodesCount", 0) else 0
            if (redemptionsArr != null) {
                for (i in 0 until redemptionsArr.length()) {
                    val o = redemptionsArr.optJSONObject(i) ?: continue
                    if (o.has("codePlaintext") && !o.isNull("codePlaintext") && o.optString("codePlaintext", "").isNotBlank()) {
                        codesCount++
                    } else if (encryptedObj != null && o.optBoolean("hasEncryptedCode", false) && codesCount == 0) {
                        codesCount++
                    }
                }
            }
            return BackupPreview(
                version = root.optInt("version", 1),
                exportedAtMillis = if (root.has("exportedAt") && !root.isNull("exportedAt")) root.optLong("exportedAt") else null,
                accountsCount = root.optJSONArray("accounts")?.length() ?: 0,
                categoriesCount = root.optJSONArray("categories")?.length() ?: 0,
                peopleCount = root.optJSONArray("people")?.length() ?: 0,
                transactionsCount = root.optJSONArray("transactions")?.length() ?: 0,
                ledgerEntriesCount = root.optJSONArray("ledgerEntries")?.length() ?: 0,
                remindersCount = root.optJSONArray("reminders")?.length() ?: 0,
                todosCount = root.optJSONArray("todos")?.length() ?: 0,
                buyItemsCount = root.optJSONArray("buyItems")?.length() ?: 0,
                budgetsCount = root.optJSONArray("budgets")?.length() ?: 0,
                recurringRulesCount = root.optJSONArray("recurringRules")?.length() ?: 0,
                inboxItemsCount = root.optJSONArray("inboxItems")?.length() ?: 0,
                rewardAccountsCount = root.optJSONArray("rewardAccounts")?.length() ?: 0,
                rewardCardsCount = root.optJSONArray("rewardCards")?.length() ?: 0,
                rewardOffersCount = root.optJSONArray("rewardOffers")?.length() ?: 0,
                rewardRedemptionsCount = redemptionsArr?.length() ?: 0,
                rewardCodesCount = codesCount,
                hasEncryptedRewardCodes = encryptedObj != null
            )
        }
    }

    suspend fun exportToFile(
        includeRewardCodes: Boolean = true,
        codesPassphrase: String? = null
    ): File {
        val currentPrefs = prefs.getCurrent()
        val habits = prefs.getHabits()
        val cleanPassphrase = codesPassphrase?.takeIf { it.isNotEmpty() }

        val root = JSONObject()
        root.put("app", "xTrack")
        root.put("version", 6)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("includesRewardCodes", includeRewardCodes)

        root.put("preferences", JSONObject().apply {
            put("themeMode", currentPrefs.themeMode.name)
            put("appColorTheme", currentPrefs.appColorTheme.name)
            put("colorThemeMode", currentPrefs.colorThemeMode.name)
            put("appFont", currentPrefs.appFont.name)
            put("appFontSize", currentPrefs.appFontSize.name)
            put("defaultAccountId", currentPrefs.defaultAccountId)
            put("defaultReminderTime", currentPrefs.defaultReminderTime)
            put("defaultNotifyDayBefore", currentPrefs.defaultNotifyDayBefore)
            put("budgetAlertsEnabled", currentPrefs.budgetAlertsEnabled)
            put("timeZoneMode", currentPrefs.timeZoneMode.name)
            put("repeatPendingAlertsEnabled", currentPrefs.repeatPendingAlertsEnabled)
            put("aiQuickSaveEnabled", currentPrefs.aiQuickSaveEnabled)
            put("aiHybridLocalEnabled", currentPrefs.aiHybridLocalEnabled)
            put("aiModelTier", currentPrefs.aiModelTier.name)
            if (currentPrefs.customAiModelId.isNotBlank()) {
                put("customAiModelId", currentPrefs.customAiModelId)
            }
            put("permissionsPromptShown", currentPrefs.permissionsPromptShown)
            put("smsAutoCaptureEnabled", currentPrefs.smsAutoCaptureEnabled)
            put("smsAutoSaveThreshold", currentPrefs.smsAutoSaveThreshold)
            if (currentPrefs.smsTrackedSendersJson.isNotBlank()) {
                put("smsTrackedSendersJson", currentPrefs.smsTrackedSendersJson)
            }
            if (currentPrefs.smsEditRulesJson.isNotBlank()) {
                put("smsEditRulesJson", currentPrefs.smsEditRulesJson)
            }
            put("offlineOnlyMode", currentPrefs.offlineOnlyMode)
            put("voiceLanguageTag", currentPrefs.voiceLanguageTag)
            put("monthlyIncomeHintPaise", currentPrefs.monthlyIncomeHintPaise)
            if (currentPrefs.notificationAllowlistPackages.isNotBlank()) {
                put("notificationAllowlistPackages", currentPrefs.notificationAllowlistPackages)
            }
        })

        root.put("habits", habits.toJsonObject())

        root.put("accounts", JSONArray().apply {
            db.accountDao().getAll().sortedBy { it.id }.forEach { a ->
                put(JSONObject().apply {
                    put("id", a.id)
                    put("name", a.name)
                    put("type", a.type)
                    put("openingBalancePaise", a.openingBalancePaise)
                    put("archived", a.archived)
                    if (a.creditLimitPaise != null) put("creditLimitPaise", a.creditLimitPaise)
                    if (a.statementDay != null) put("statementDay", a.statementDay)
                    if (a.dueDay != null) put("dueDay", a.dueDay)
                    if (!a.last4.isNullOrBlank()) put("last4", a.last4)
                })
            }
        })

        root.put("categories", JSONArray().apply {
            db.categoryDao().getAll().sortedBy { it.id }.forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("icon", c.icon)
                    put("colorHex", c.colorHex)
                    put("kind", c.kind)
                    put("isDefault", c.isDefault)
                })
            }
        })

        root.put("people", JSONArray().apply {
            db.personDao().getAll().sortedBy { it.id }.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("aliases", p.aliases)
                })
            }
        })

        root.put("transactions", JSONArray().apply {
            db.transactionDao().getAll().sortedBy { it.id }.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id)
                    put("type", t.type)
                    put("amountPaise", t.amountPaise)
                    put("accountId", t.accountId)
                    t.toAccountId?.let { put("toAccountId", it) }
                    t.categoryId?.let { put("categoryId", it) }
                    t.personId?.let { put("personId", it) }
                    t.payee?.let { put("payee", it) }
                    t.note?.let { put("note", it) }
                    put("dateEpochDay", t.dateEpochDay)
                    put("createdAt", t.createdAt)
                    t.sourceInboxId?.let { put("sourceInboxId", it) }
                    put("source", t.source)
                    t.smsId?.let { put("smsId", it) }
                    t.upiRef?.let { put("upiRef", it) }
                    put("confidence", t.confidence)
                    put("autoSaved", t.autoSaved)
                    if (t.refundedPaise != 0L) put("refundedPaise", t.refundedPaise)
                    t.linkedBuyId?.let { put("linkedBuyId", it) }
                    if (t.voucherSavedPaise != 0L) put("voucherSavedPaise", t.voucherSavedPaise)
                })
            }
        })

        root.put("expenseItems", JSONArray().apply {
            db.expenseItemDao().getAll().sortedBy { it.id }.forEach { ei ->
                put(JSONObject().apply {
                    put("id", ei.id)
                    put("transactionId", ei.transactionId)
                    put("name", ei.name)
                    put("amountPaise", ei.amountPaise)
                })
            }
        })

        root.put("ledgerEntries", JSONArray().apply {
            db.ledgerEntryDao().getAll().sortedBy { it.id }.forEach { le ->
                put(JSONObject().apply {
                    put("id", le.id)
                    put("personId", le.personId)
                    put("kind", le.kind)
                    put("amountPaise", le.amountPaise)
                    put("accountId", le.accountId)
                    put("dateEpochDay", le.dateEpochDay)
                    le.note?.let { put("note", it) }
                    put("createdAt", le.createdAt)
                    le.sourceInboxId?.let { put("sourceInboxId", it) }
                })
            }
        })

        root.put("recurringRules", JSONArray().apply {
            db.recurringRuleDao().getAll().sortedBy { it.id }.forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id)
                    put("title", r.title)
                    put("amountPaise", r.amountPaise)
                    put("accountId", r.accountId)
                    put("categoryId", r.categoryId)
                    put("frequency", r.frequency)
                    put("dayOfPeriod", r.dayOfPeriod)
                    put("nextDueEpochDay", r.nextDueEpochDay)
                    put("active", r.active)
                })
            }
        })

        root.put("buyItems", JSONArray().apply {
            db.buyItemDao().getAll().sortedBy { it.id }.forEach { b ->
                put(JSONObject().apply {
                    put("id", b.id)
                    put("name", b.name)
                    put("dueType", b.dueType)
                    b.dueEpochDay?.let { put("dueEpochDay", it) }
                    put("done", b.done)
                    put("createdAt", b.createdAt)
                    b.sourceInboxId?.let { put("sourceInboxId", it) }
                    b.estimatedPricePaise?.let { put("estimatedPricePaise", it) }
                    b.impulseWaitUntilMillis?.let { put("impulseWaitUntilMillis", it) }
                    b.linkedOfferId?.let { put("linkedOfferId", it) }
                })
            }
        })

        root.put("todos", JSONArray().apply {
            db.todoDao().getAll().sortedBy { it.id }.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id)
                    put("title", t.title)
                    t.dueEpochDay?.let { put("dueEpochDay", it) }
                    put("done", t.done)
                    put("createdAt", t.createdAt)
                    t.sourceInboxId?.let { put("sourceInboxId", it) }
                })
            }
        })

        root.put("reminders", JSONArray().apply {
            db.reminderDao().getAll().sortedBy { it.id }.forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id)
                    put("title", r.title)
                    put("epochDay", r.epochDay)
                    put("timeOfDay", r.timeOfDay)
                    put("repeat", r.repeat)
                    r.note?.let { put("note", it) }
                    put("done", r.done)
                    put("notifyDayBefore", r.notifyDayBefore)
                    put("createdAt", r.createdAt)
                    put("anchorDay", r.anchorDay)
                    r.completedAt?.let { put("completedAt", it) }
                    r.sourceInboxId?.let { put("sourceInboxId", it) }
                })
            }
        })

        root.put("budgets", JSONArray().apply {
            db.budgetDao().getAll().sortedBy { it.id }.forEach { b ->
                put(JSONObject().apply {
                    put("id", b.id)
                    put("categoryId", b.categoryId)
                    put("monthlyLimitPaise", b.monthlyLimitPaise)
                })
            }
        })

        root.put("inboxItems", JSONArray().apply {
            db.inboxDao().getAll().sortedBy { it.id }.forEach { item ->
                put(JSONObject().apply {
                    put("id", item.id)
                    put("rawText", item.rawText)
                    put("inputType", item.inputType)
                    put("status", item.status)
                    item.errorCode?.let { put("errorCode", it) }
                    item.parsedJson?.let { put("parsedJson", it) }
                    put("attempts", item.attempts)
                    put("createdAt", item.createdAt)
                    put("updatedAt", item.updatedAt)
                    item.smsId?.let { put("smsId", it) }
                    item.confidence?.let { put("confidence", it) }
                })
            }
        })

        root.put("merchantMemories", JSONArray().apply {
            db.merchantMemoryDao().getAll().sortedBy { it.merchantKey }.forEach { m ->
                put(JSONObject().apply {
                    put("merchantKey", m.merchantKey)
                    put("displayName", m.displayName)
                    put("category", m.category)
                    put("type", m.type)
                })
            }
        })

        root.put("parseTemplates", JSONArray().apply {
            db.parseTemplateDao().getAll().sortedBy { it.id }.forEach { tpl ->
                put(JSONObject().apply {
                    put("id", tpl.id)
                    put("senderPattern", tpl.senderPattern)
                    put("regex", tpl.regex)
                    put("fieldMap", tpl.fieldMap)
                    put("createdBy", tpl.createdBy)
                })
            }
        })

        // Rewards section (voucher codes included when includeRewardCodes == true)
        val rewardDao = db.rewardDao()
        root.put("rewardAccounts", JSONArray().apply {
            rewardDao.getAccounts().sortedWith(compareBy({ it.sortOrder }, { it.id })).forEach { ra ->
                put(JSONObject().apply {
                    put("id", ra.id)
                    put("name", ra.name)
                    put("sortOrder", ra.sortOrder)
                })
            }
        })
        root.put("rewardCards", JSONArray().apply {
            rewardDao.getCards().sortedWith(compareBy({ it.accountId }, { it.id })).forEach { rc ->
                put(JSONObject().apply {
                    put("id", rc.id)
                    put("accountId", rc.accountId)
                    put("name", rc.name)
                    put("type", rc.type)
                    rc.last4?.let { put("last4", it) }
                })
            }
        })
        root.put("rewardOffers", JSONArray().apply {
            rewardDao.getAllOffers().sortedWith(compareBy({ it.cardId }, { it.id })).forEach { ro ->
                put(JSONObject().apply {
                    put("id", ro.id)
                    put("cardId", ro.cardId)
                    put("title", ro.title)
                    put("frequency", ro.frequency)
                    ro.customIntervalMonths?.let { put("customIntervalMonths", it) }
                    put("cycleBasis", ro.cycleBasis)
                    ro.anchorDate?.let { put("anchorDate", it) }
                    ro.valueInr?.let { put("valueInr", it) }
                    put("notes", ro.notes)
                    put("isActive", ro.isActive)
                    ro.createdAtEpochDay?.let { put("createdAtEpochDay", it) }
                })
            }
        })
        val encryptedCodesPayload = linkedMapOf<String, String>()
        root.put("rewardRedemptions", JSONArray().apply {
            rewardDao.getAllRedemptions().sortedBy { it.id }.forEach { rr ->
                put(JSONObject().apply {
                    put("id", rr.id)
                    put("offerId", rr.offerId)
                    put("cycleKey", rr.cycleKey)
                    put("redeemedOn", rr.redeemedOn)
                    rr.valueInr?.let { put("valueInr", it) }
                    put("isCodeUsed", rr.isCodeUsed)
                    rr.codeExpiry?.let { put("codeExpiry", it) }
                    if (includeRewardCodes && !rr.codeEncrypted.isNullOrBlank()) {
                        val decrypted = rewardCodeVault.decryptCode(rr.codeEncrypted)
                        if (!decrypted.isNullOrBlank()) {
                            if (cleanPassphrase != null) {
                                encryptedCodesPayload[rr.id.toString()] = decrypted
                                put("hasEncryptedCode", true)
                            } else {
                                put("codePlaintext", decrypted)
                            }
                        }
                    }
                })
            }
        })
        if (encryptedCodesPayload.isNotEmpty() && cleanPassphrase != null) {
            root.put("rewardCodesEncrypted", BackupCrypto.encryptMap(encryptedCodesPayload, cleanPassphrase))
            root.put("encryptedRewardCodesCount", encryptedCodesPayload.size)
        }

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, "xTrack_backup_${DateUtils.formatIsoDate(DateUtils.todayEpochDay())}.json")
        file.writeText(root.toString(2), Charsets.UTF_8)
        prefs.setLastBackupMillis(System.currentTimeMillis())
        return file
    }

    suspend fun importFromJson(
        rawJson: String,
        replaceAll: Boolean,
        codesPassphrase: String? = null
    ): ImportResult {
        val cleaned = rawJson.trim().removePrefix("\uFEFF")
        val root = JSONObject(cleaned)

        val hasKnownSection = knownSectionKeys.any { root.optJSONArray(it) != null }
        if (!hasKnownSection) {
            throw IllegalArgumentException("Not a valid xTrack backup file")
        }

        val decryptedCodesById: Map<String, String> = root.optJSONObject("rewardCodesEncrypted")?.let { encObj ->
            BackupCrypto.decryptMap(encObj, codesPassphrase.orEmpty())
        } ?: emptyMap()

        var importedCount = 0
        var skippedDuplicates = 0
        val accountIdMap = mutableMapOf<Long, Long>()
        val oldVaultRefsToDelete = if (replaceAll) {
            db.rewardDao().getAllRedemptions().mapNotNull { it.codeEncrypted }
        } else emptyList()
        val newlyCreatedVaultRefs = mutableListOf<String>()

        try {
        db.withTransaction {
            if (replaceAll) {
                db.rewardDao().deleteAllRedemptions()
                db.rewardDao().deleteAllOffers()
                db.rewardDao().deleteAllCards()
                db.rewardDao().deleteAllAccounts()
                db.expenseItemDao().deleteAll()
                db.transactionDao().deleteAll()
                db.ledgerEntryDao().deleteAll()
                db.recurringRuleDao().deleteAll()
                db.buyItemDao().deleteAll()
                db.todoDao().deleteAll()
                db.reminderDao().deleteAll()
                db.budgetDao().deleteAll()
                db.inboxDao().deleteAll()
                db.merchantMemoryDao().deleteAll()
                if (root.optJSONArray("parseTemplates") != null) {
                    db.parseTemplateDao().deleteAll()
                }
                db.personDao().deleteAll()
                db.categoryDao().deleteAll()
                db.accountDao().deleteAll()
            }

            // 1. Accounts
            val existingAccounts = db.accountDao().getAll().toMutableList()
            root.optJSONArray("accounts")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val oldId = o.optLong("id", 0L)
                    val name = o.optNullableString("name") ?: continue
                    val type = o.optNullableString("type") ?: AccountType.BANK
                    val incomingOpening = o.optLong("openingBalancePaise", 0L)
                    val incomingArchived = o.optBoolean("archived", false)
                    val incomingLimit = if (o.has("creditLimitPaise") && !o.isNull("creditLimitPaise")) o.optLong("creditLimitPaise").takeIf { it > 0L } else null
                    val incomingStmt = if (o.has("statementDay") && !o.isNull("statementDay")) o.optInt("statementDay").takeIf { it in 1..31 } else null
                    val incomingDue = if (o.has("dueDay") && !o.isNull("dueDay")) o.optInt("dueDay").takeIf { it in 1..31 } else null
                    val incomingLast4 = o.optNullableString("last4")
                        ?.filter { it.isDigit() }
                        ?.takeLast(4)
                        ?.takeIf { it.length == 4 }
                    val existing = if (!replaceAll) {
                        existingAccounts.firstOrNull {
                            it.name.trim().equals(name, ignoreCase = true) && it.type == type
                        } ?: existingAccounts.firstOrNull {
                            it.name.trim().equals(name, ignoreCase = true)
                        }
                    } else null

                    val newId = if (existing != null) {
                        val mergedAcc = existing.copy(
                            openingBalancePaise = if (existing.openingBalancePaise == 0L && incomingOpening != 0L) incomingOpening else existing.openingBalancePaise,
                            creditLimitPaise = existing.creditLimitPaise ?: incomingLimit,
                            statementDay = existing.statementDay ?: incomingStmt,
                            dueDay = existing.dueDay ?: incomingDue,
                            last4 = existing.last4 ?: incomingLast4
                        )
                        if (mergedAcc != existing) {
                            db.accountDao().update(mergedAcc)
                            val idx = existingAccounts.indexOfFirst { it.id == existing.id }
                            if (idx >= 0) existingAccounts[idx] = mergedAcc
                        }
                        existing.id
                    } else {
                        val entity = AccountEntity(
                            id = if (replaceAll && oldId > 0L) oldId else 0L,
                            name = name,
                            type = type,
                            openingBalancePaise = incomingOpening,
                            archived = incomingArchived,
                            creditLimitPaise = incomingLimit,
                            statementDay = incomingStmt,
                            dueDay = incomingDue,
                            last4 = incomingLast4
                        )
                        val insertedId = db.accountDao().insert(entity)
                        existingAccounts.add(entity.copy(id = insertedId))
                        insertedId
                    }
                    if (oldId > 0L) accountIdMap[oldId] = newId
                }
            }

            // Guarantee at least one real account exists before importing transactions/ledger
            val fallbackAcc = db.accountDao().getAll().firstOrNull { !it.archived }?.id
                ?: db.accountDao().getAll().firstOrNull()?.id
                ?: db.accountDao().insert(AccountEntity(name = "Bank", type = AccountType.BANK))

            // 2. Categories
            val categoryIdMap = mutableMapOf<Long, Long>()
            val existingCategories = db.categoryDao().getAll().toMutableList()
            root.optJSONArray("categories")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val oldId = o.optLong("id", 0L)
                    val name = o.optNullableString("name") ?: continue
                    val kind = o.optNullableString("kind") ?: "EXPENSE"
                    val existing = if (!replaceAll) {
                        existingCategories.firstOrNull {
                            it.name.trim().equals(name, ignoreCase = true) && it.kind == kind
                        }
                    } else null

                    val newId = if (existing != null) {
                        existing.id
                    } else {
                        val entity = CategoryEntity(
                            id = if (replaceAll && oldId > 0L) oldId else 0L,
                            name = name,
                            icon = o.optNullableString("icon") ?: "other",
                            colorHex = o.optNullableString("colorHex") ?: "#71717A",
                            kind = kind,
                            isDefault = o.optBoolean("isDefault", false)
                        )
                        val insertedId = db.categoryDao().insert(entity)
                        existingCategories.add(entity.copy(id = insertedId))
                        insertedId
                    }
                    if (oldId > 0L) categoryIdMap[oldId] = newId
                }
            }

            // 3. People (merge aliases in Merge mode so alias knowledge is never lost)
            val personIdMap = mutableMapOf<Long, Long>()
            val existingPeople = db.personDao().getAll().toMutableList()
            root.optJSONArray("people")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val oldId = o.optLong("id", 0L)
                    val name = o.optNullableString("name") ?: continue
                    val incomingAliases = o.optNullableString("aliases").orEmpty()
                    val existing = if (!replaceAll) {
                        existingPeople.firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
                    } else null

                    val newId = if (existing != null) {
                        val mergedAliases = mergeCommaList(existing.aliases, incomingAliases)
                        if (mergedAliases != existing.aliases) {
                            val updated = existing.copy(aliases = mergedAliases)
                            db.personDao().update(updated)
                            val idx = existingPeople.indexOfFirst { it.id == existing.id }
                            if (idx >= 0) existingPeople[idx] = updated
                        }
                        existing.id
                    } else {
                        val entity = PersonEntity(
                            id = if (replaceAll && oldId > 0L) oldId else 0L,
                            name = name,
                            aliases = incomingAliases
                        )
                        val insertedId = db.personDao().insert(entity)
                        existingPeople.add(entity.copy(id = insertedId))
                        insertedId
                    }
                    if (oldId > 0L) personIdMap[oldId] = newId
                }
            }

            // 3b. Inbox Items (imported before transactions/plan so sourceInboxId mappings stay valid)
            val inboxIdMap = mutableMapOf<Long, Long>()
            val existingInboxMap = if (!replaceAll) {
                db.inboxDao().getAll().associateBy { inboxFingerprint(it) }.toMutableMap()
            } else mutableMapOf()
            root.optJSONArray("inboxItems")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val rawText = o.optNullableString("rawText") ?: continue
                    val oldId = o.optLong("id", 0L)
                    val rawStatus = o.optNullableString("status") ?: InboxStatus.UNPARSED
                    val safeStatus = if (rawStatus == InboxStatus.PARSING) InboxStatus.UNPARSED else rawStatus
                    val candidate = InboxItemEntity(
                        id = if (replaceAll && oldId > 0L) oldId else 0L,
                        rawText = rawText,
                        inputType = o.optNullableString("inputType") ?: InboxInputType.TEXT,
                        status = safeStatus,
                        errorCode = o.optNullableString("errorCode"),
                        parsedJson = o.optNullableString("parsedJson"),
                        attempts = o.optInt("attempts", 0),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                        smsId = o.optNullableLong("smsId"),
                        confidence = if (o.has("confidence") && !o.isNull("confidence")) o.optInt("confidence") else null
                    )
                    val fp = inboxFingerprint(candidate)
                    val dup = if (!replaceAll) existingInboxMap[fp] else null
                    if (dup != null) {
                        if (oldId > 0L) inboxIdMap[oldId] = dup.id
                        skippedDuplicates++
                    } else {
                        val insertedId = db.inboxDao().insert(candidate)
                        if (oldId > 0L) inboxIdMap[oldId] = insertedId
                        existingInboxMap[fp] = candidate.copy(id = insertedId)
                        importedCount++
                    }
                }
            }

            // 4. Transactions (with exact deduplication in Merge mode)
            val txIdMap = mutableMapOf<Long, Long>()
            val skippedTxOldIds = mutableSetOf<Long>()
            val existingTxKeys = if (!replaceAll) {
                db.transactionDao().getAll().associateBy { txFingerprint(it) }.toMutableMap()
            } else mutableMapOf()

            root.optJSONArray("transactions")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val oldId = o.optLong("id", 0L)
                    val type = o.optNullableString("type") ?: continue
                    val mappedAcc = o.optNullableLong("accountId")?.let { accountIdMap[it] } ?: fallbackAcc
                    val mappedToAcc = o.optNullableLong("toAccountId")?.let { accountIdMap[it] }
                    val mappedCat = o.optNullableLong("categoryId")?.let { categoryIdMap[it] }
                    val mappedPerson = o.optNullableLong("personId")?.let { personIdMap[it] }
                    val mappedSourceInbox = o.optNullableLong("sourceInboxId")?.let { inboxIdMap[it] }
                    val candidate = TransactionEntity(
                        id = if (replaceAll && oldId > 0L) oldId else 0L,
                        type = type,
                        amountPaise = o.optLong("amountPaise", 0L),
                        accountId = mappedAcc,
                        toAccountId = mappedToAcc,
                        categoryId = mappedCat,
                        personId = mappedPerson,
                        payee = o.optNullableString("payee"),
                        note = o.optNullableString("note"),
                        dateEpochDay = o.optLong("dateEpochDay", DateUtils.todayEpochDay()),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        sourceInboxId = mappedSourceInbox,
                        source = o.optNullableString("source") ?: TransactionSource.MANUAL,
                        smsId = o.optNullableLong("smsId"),
                        upiRef = o.optNullableString("upiRef"),
                        confidence = if (o.has("confidence") && !o.isNull("confidence")) o.optInt("confidence", 100) else 100,
                        autoSaved = o.optBoolean("autoSaved", false),
                        refundedPaise = o.optLong("refundedPaise", 0L),
                        linkedBuyId = o.optNullableLong("linkedBuyId"),
                        voucherSavedPaise = o.optLong("voucherSavedPaise", 0L)
                    )
                    val fp = txFingerprint(candidate)
                    val dup = if (!replaceAll) existingTxKeys[fp] else null
                    if (dup != null) {
                        if (oldId > 0L) {
                            txIdMap[oldId] = dup.id
                            skippedTxOldIds.add(oldId)
                        }
                        skippedDuplicates++
                    } else {
                        val newId = db.transactionDao().insert(candidate)
                        if (oldId > 0L) txIdMap[oldId] = newId
                        existingTxKeys[fp] = candidate.copy(id = newId)
                        importedCount++
                    }
                }
            }

            // 5. Expense Line Items (deduplicated + skipped for already-present transactions)
            root.optJSONArray("expenseItems")?.let { arr ->
                val existingItemKeys = if (!replaceAll) {
                    db.expenseItemDao().getAll().mapTo(mutableSetOf()) {
                        "${it.transactionId}|${it.name.trim().lowercase()}|${it.amountPaise}"
                    }
                } else mutableSetOf()
                val toInsert = mutableListOf<ExpenseItemEntity>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val oldTxId = o.optLong("transactionId", 0L)
                    if (!replaceAll && oldTxId in skippedTxOldIds) continue
                    val mappedTxId = txIdMap[oldTxId] ?: continue
                    val name = o.optNullableString("name") ?: continue
                    val amountPaise = o.optLong("amountPaise", 0L)
                    val key = "$mappedTxId|${name.lowercase()}|$amountPaise"
                    if (!replaceAll && key in existingItemKeys) continue
                    existingItemKeys.add(key)
                    val oldId = o.optLong("id", 0L)
                    toInsert.add(
                        ExpenseItemEntity(
                            id = if (replaceAll && oldId > 0L) oldId else 0L,
                            transactionId = mappedTxId,
                            name = name,
                            amountPaise = amountPaise
                        )
                    )
                }
                if (toInsert.isNotEmpty()) db.expenseItemDao().insertAll(toInsert)
            }

            // 6. Ledger Entries (deduplicated in Merge mode)
            val existingLedgerKeys = if (!replaceAll) {
                db.ledgerEntryDao().getAll().mapTo(mutableSetOf()) { ledgerFingerprint(it) }
            } else mutableSetOf()
            root.optJSONArray("ledgerEntries")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val pid = o.optNullableLong("personId")?.let { personIdMap[it] } ?: continue
                    val kind = o.optNullableString("kind") ?: continue
                    val mappedAcc = o.optNullableLong("accountId")?.let { accountIdMap[it] } ?: fallbackAcc
                    val mappedSourceInbox = o.optNullableLong("sourceInboxId")?.let { inboxIdMap[it] }
                    val oldId = o.optLong("id", 0L)
                    val candidate = LedgerEntryEntity(
                        id = if (replaceAll && oldId > 0L) oldId else 0L,
                        personId = pid,
                        kind = kind,
                        amountPaise = o.optLong("amountPaise", 0L),
                        accountId = mappedAcc,
                        dateEpochDay = o.optLong("dateEpochDay", DateUtils.todayEpochDay()),
                        note = o.optNullableString("note"),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        sourceInboxId = mappedSourceInbox,
                        estimatedPricePaise = o.optNullableLong("estimatedPricePaise"),
                        impulseWaitUntilMillis = o.optNullableLong("impulseWaitUntilMillis"),
                        linkedOfferId = o.optNullableLong("linkedOfferId")
                    )
                    val fp = ledgerFingerprint(candidate)
                    if (!replaceAll && fp in existingLedgerKeys) {
                        skippedDuplicates++
                    } else {
                        db.ledgerEntryDao().insert(candidate)
                        existingLedgerKeys.add(fp)
                        importedCount++
                    }
                }
            }

            // 7. Buy Items (deduplicated in Merge mode)
            val existingBuyKeys = if (!replaceAll) {
                db.buyItemDao().getAll().mapTo(mutableSetOf()) { buyFingerprint(it) }
            } else mutableSetOf()
            root.optJSONArray("buyItems")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val name = o.optNullableString("name") ?: continue
                    val oldId = o.optLong("id", 0L)
                    val mappedSourceInbox = o.optNullableLong("sourceInboxId")?.let { inboxIdMap[it] }
                    val candidate = BuyItemEntity(
                        id = if (replaceAll && oldId > 0L) oldId else 0L,
                        name = name,
                        dueType = o.optNullableString("dueType") ?: "NONE",
                        dueEpochDay = o.optNullableLong("dueEpochDay"),
                        done = o.optBoolean("done", false),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        sourceInboxId = mappedSourceInbox,
                        estimatedPricePaise = o.optNullableLong("estimatedPricePaise"),
                        impulseWaitUntilMillis = o.optNullableLong("impulseWaitUntilMillis"),
                        linkedOfferId = o.optNullableLong("linkedOfferId")
                    )
                    val fp = buyFingerprint(candidate)
                    if (!replaceAll && fp in existingBuyKeys) {
                        skippedDuplicates++
                    } else {
                        db.buyItemDao().insert(candidate)
                        existingBuyKeys.add(fp)
                        importedCount++
                    }
                }
            }

            // 8. To-dos (deduplicated in Merge mode)
            val existingTodoKeys = if (!replaceAll) {
                db.todoDao().getAll().mapTo(mutableSetOf()) { todoFingerprint(it) }
            } else mutableSetOf()
            root.optJSONArray("todos")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val title = o.optNullableString("title") ?: continue
                    val oldId = o.optLong("id", 0L)
                    val mappedSourceInbox = o.optNullableLong("sourceInboxId")?.let { inboxIdMap[it] }
                    val candidate = TodoEntity(
                        id = if (replaceAll && oldId > 0L) oldId else 0L,
                        title = title,
                        dueEpochDay = o.optNullableLong("dueEpochDay"),
                        done = o.optBoolean("done", false),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        sourceInboxId = mappedSourceInbox
                    )
                    val fp = todoFingerprint(candidate)
                    if (!replaceAll && fp in existingTodoKeys) {
                        skippedDuplicates++
                    } else {
                        db.todoDao().insert(candidate)
                        existingTodoKeys.add(fp)
                        importedCount++
                    }
                }
            }

            // 9. Reminders (normalized 24h time + deduplicated in Merge mode)
            val existingRemKeys = if (!replaceAll) {
                db.reminderDao().getAll().mapTo(mutableSetOf()) { reminderFingerprint(it) }
            } else mutableSetOf()
            root.optJSONArray("reminders")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val title = o.optNullableString("title") ?: continue
                    val oldId = o.optLong("id", 0L)
                    val mappedSourceInbox = o.optNullableLong("sourceInboxId")?.let { inboxIdMap[it] }
                    val cleanTime = DateUtils.normalizeTimeTo24h(o.optNullableString("timeOfDay")) ?: "09:00"
                    val epochDay = o.optLong("epochDay", DateUtils.todayEpochDay())
                    val anchorDay = o.optInt("anchorDay", 0).takeIf { it in 1..31 }
                        ?: DateUtils.epochDayToYmd(epochDay).third
                    val candidate = ReminderEntity(
                        id = if (replaceAll && oldId > 0L) oldId else 0L,
                        title = title,
                        epochDay = epochDay,
                        timeOfDay = cleanTime,
                        repeat = o.optNullableString("repeat") ?: "NONE",
                        note = o.optNullableString("note"),
                        done = o.optBoolean("done", false),
                        notifyDayBefore = o.optBoolean("notifyDayBefore", true),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        sourceInboxId = mappedSourceInbox,
                        anchorDay = anchorDay,
                        completedAt = o.optNullableLong("completedAt")
                    )
                    val fp = reminderFingerprint(candidate)
                    if (!replaceAll && fp in existingRemKeys) {
                        skippedDuplicates++
                    } else {
                        db.reminderDao().insert(candidate)
                        existingRemKeys.add(fp)
                        importedCount++
                    }
                }
            }

            // 10. Budgets (upsert per mapped category)
            root.optJSONArray("budgets")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val cid = o.optNullableLong("categoryId")?.let { categoryIdMap[it] } ?: continue
                    val limit = o.optLong("monthlyLimitPaise", 0L)
                    if (limit <= 0L) continue
                    val existing = db.budgetDao().getForCategory(cid)
                    if (!replaceAll && existing != null && existing.monthlyLimitPaise == limit) {
                        skippedDuplicates++
                    } else {
                        val oldId = o.optLong("id", 0L)
                        db.budgetDao().upsert(
                            BudgetEntity(
                                id = existing?.id ?: if (replaceAll && oldId > 0L) oldId else 0L,
                                categoryId = cid,
                                monthlyLimitPaise = limit
                            )
                        )
                        importedCount++
                    }
                }
            }

            // 11. Recurring Rules (deduplicated in Merge mode)
            val existingRuleKeys = if (!replaceAll) {
                db.recurringRuleDao().getAll().mapTo(mutableSetOf()) { recurringFingerprint(it) }
            } else mutableSetOf()
            root.optJSONArray("recurringRules")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val cid = o.optNullableLong("categoryId")?.let { categoryIdMap[it] } ?: continue
                    val title = o.optNullableString("title") ?: continue
                    val oldId = o.optLong("id", 0L)
                    val candidate = RecurringRuleEntity(
                        id = if (replaceAll && oldId > 0L) oldId else 0L,
                        title = title,
                        amountPaise = o.optLong("amountPaise", 0L),
                        accountId = o.optNullableLong("accountId")?.let { accountIdMap[it] } ?: fallbackAcc,
                        categoryId = cid,
                        frequency = o.optNullableString("frequency") ?: "MONTHLY",
                        dayOfPeriod = o.optInt("dayOfPeriod", 1),
                        nextDueEpochDay = o.optLong("nextDueEpochDay", DateUtils.todayEpochDay()),
                        active = o.optBoolean("active", true)
                    )
                    val fp = recurringFingerprint(candidate)
                    if (!replaceAll && fp in existingRuleKeys) {
                        skippedDuplicates++
                    } else {
                        db.recurringRuleDao().insert(candidate)
                        existingRuleKeys.add(fp)
                        importedCount++
                    }
                }
            }

            // 11c. Rewards (Accounts -> Cards -> Offers -> Redemptions; re-encrypt any exported codes immediately)
            val rewardDao = db.rewardDao()
            val rewardAccountIdMap = mutableMapOf<Long, Long>()
            val existingRewardAccounts = rewardDao.getAccounts().toMutableList()
            root.optJSONArray("rewardAccounts")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val oldId = o.optLong("id", 0L)
                    val name = o.optNullableString("name") ?: continue
                    val sortOrder = o.optInt("sortOrder", existingRewardAccounts.size)
                    val existing = if (!replaceAll) {
                        existingRewardAccounts.firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
                    } else null
                    val newId = if (existing != null) {
                        existing.id
                    } else {
                        val entity = RewardAccountEntity(
                            id = if (replaceAll && oldId > 0L) oldId else 0L,
                            name = name,
                            sortOrder = sortOrder
                        )
                        val insertedId = rewardDao.insertAccount(entity)
                        existingRewardAccounts.add(entity.copy(id = insertedId))
                        importedCount++
                        insertedId
                    }
                    if (oldId > 0L) rewardAccountIdMap[oldId] = newId
                }
            }

            val rewardCardIdMap = mutableMapOf<Long, Long>()
            val existingRewardCards = rewardDao.getCards().toMutableList()
            root.optJSONArray("rewardCards")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val oldId = o.optLong("id", 0L)
                    val oldAccId = o.optLong("accountId", 0L)
                    val mappedAccId = rewardAccountIdMap[oldAccId] ?: continue
                    val name = o.optNullableString("name") ?: continue
                    val type = o.optNullableString("type") ?: RewardCardType.CREDIT
                    val last4 = o.optNullableString("last4")
                    val existing = if (!replaceAll) {
                        existingRewardCards.firstOrNull {
                            it.accountId == mappedAccId &&
                                it.name.trim().equals(name, ignoreCase = true) &&
                                it.type == type &&
                                (it.last4.orEmpty() == last4.orEmpty())
                        }
                    } else null
                    val newId = if (existing != null) {
                        existing.id
                    } else {
                        val entity = RewardCardEntity(
                            id = if (replaceAll && oldId > 0L) oldId else 0L,
                            accountId = mappedAccId,
                            name = name,
                            type = type,
                            last4 = last4
                        )
                        val insertedId = rewardDao.insertCard(entity)
                        existingRewardCards.add(entity.copy(id = insertedId))
                        importedCount++
                        insertedId
                    }
                    if (oldId > 0L) rewardCardIdMap[oldId] = newId
                }
            }

            val rewardOfferIdMap = mutableMapOf<Long, Long>()
            val existingRewardOffers = rewardDao.getAllOffers().toMutableList()
            root.optJSONArray("rewardOffers")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val oldId = o.optLong("id", 0L)
                    val oldCardId = o.optLong("cardId", 0L)
                    val mappedCardId = rewardCardIdMap[oldCardId] ?: continue
                    val title = o.optNullableString("title") ?: continue
                    val frequency = o.optNullableString("frequency") ?: RewardFrequency.MONTHLY
                    val customMonths = if (o.has("customIntervalMonths") && !o.isNull("customIntervalMonths")) {
                        o.optInt("customIntervalMonths").takeIf { it > 0 }
                    } else null
                    val cycleBasis = o.optNullableString("cycleBasis") ?: RewardCycleBasis.CALENDAR
                    val anchorDate = o.optNullableLong("anchorDate")
                    val valueInr = o.optNullableLong("valueInr")
                    val notes = o.optString("notes", "").trim()
                    val isActive = o.optBoolean("isActive", true)
                    val createdAtEpochDay = o.optNullableLong("createdAtEpochDay")

                    val existing = if (!replaceAll) {
                        existingRewardOffers.firstOrNull {
                            it.cardId == mappedCardId &&
                                it.title.trim().equals(title, ignoreCase = true) &&
                                it.frequency == frequency &&
                                it.cycleBasis == cycleBasis
                        }
                    } else null
                    val newId = if (existing != null) {
                        val merged = existing.copy(
                            anchorDate = existing.anchorDate ?: anchorDate,
                            valueInr = existing.valueInr ?: valueInr,
                            notes = existing.notes.ifBlank { notes },
                            createdAtEpochDay = existing.createdAtEpochDay ?: createdAtEpochDay
                        )
                        if (merged != existing) {
                            rewardDao.updateOffer(merged)
                            val idx = existingRewardOffers.indexOfFirst { it.id == existing.id }
                            if (idx >= 0) existingRewardOffers[idx] = merged
                        }
                        existing.id
                    } else {
                        val entity = RewardOfferEntity(
                            id = if (replaceAll && oldId > 0L) oldId else 0L,
                            cardId = mappedCardId,
                            title = title,
                            frequency = frequency,
                            customIntervalMonths = customMonths,
                            cycleBasis = cycleBasis,
                            anchorDate = anchorDate,
                            valueInr = valueInr,
                            notes = notes,
                            isActive = isActive,
                            createdAtEpochDay = createdAtEpochDay
                        )
                        val insertedId = rewardDao.insertOffer(entity)
                        existingRewardOffers.add(entity.copy(id = insertedId))
                        importedCount++
                        insertedId
                    }
                    if (oldId > 0L) rewardOfferIdMap[oldId] = newId
                }
            }

            root.optJSONArray("rewardRedemptions")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val oldId = o.optLong("id", 0L)
                    val oldOfferId = o.optLong("offerId", 0L)
                    val mappedOfferId = rewardOfferIdMap[oldOfferId] ?: continue
                    val cycleKey = o.optNullableString("cycleKey") ?: continue
                    val redeemedOn = o.optLong("redeemedOn", DateUtils.todayEpochDay())
                    val valueInr = o.optNullableLong("valueInr")
                    val isCodeUsed = o.optBoolean("isCodeUsed", false)
                    val codeExpiry = o.optNullableLong("codeExpiry")
                    val plaintextCode = decryptedCodesById[oldId.toString()]?.takeIf { it.isNotBlank() }
                        ?: o.optNullableString("codePlaintext")

                    val existing = if (!replaceAll) {
                        rewardDao.getRedemptionForCycle(mappedOfferId, cycleKey)
                    } else null

                    if (existing != null) {
                        val newCodeRef = if (existing.codeEncrypted.isNullOrBlank() && !plaintextCode.isNullOrBlank()) {
                            rewardCodeVault.storeCode(plaintextCode)?.also { newlyCreatedVaultRefs.add(it) }
                        } else {
                            existing.codeEncrypted
                        }
                        val merged = existing.copy(
                            codeEncrypted = newCodeRef,
                            isCodeUsed = existing.isCodeUsed || isCodeUsed,
                            codeExpiry = existing.codeExpiry ?: codeExpiry,
                            valueInr = existing.valueInr ?: valueInr
                        )
                        if (merged != existing) {
                            rewardDao.updateRedemption(merged)
                            importedCount++
                        } else {
                            skippedDuplicates++
                        }
                    } else {
                        val encryptedRef = if (!plaintextCode.isNullOrBlank()) {
                            rewardCodeVault.storeCode(plaintextCode)?.also { newlyCreatedVaultRefs.add(it) }
                        } else null
                        rewardDao.upsertRedemption(
                            RewardRedemptionEntity(
                                id = if (replaceAll && oldId > 0L) oldId else 0L,
                                offerId = mappedOfferId,
                                cycleKey = cycleKey,
                                redeemedOn = redeemedOn,
                                valueInr = valueInr,
                                codeEncrypted = encryptedRef,
                                isCodeUsed = isCodeUsed,
                                codeExpiry = codeExpiry
                            )
                        )
                        importedCount++
                    }
                }
            }

            // 11d. Merchant Memory & Parse Templates (SMS auto-capture learning)
            val existingMemKeys = if (!replaceAll) {
                db.merchantMemoryDao().getAll().mapTo(mutableSetOf()) { it.merchantKey }
            } else mutableSetOf()
            root.optJSONArray("merchantMemories")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val mKey = o.optNullableString("merchantKey") ?: continue
                    val dName = o.optNullableString("displayName") ?: mKey
                    val cat = o.optNullableString("category").orEmpty()
                    val mType = o.optNullableString("type") ?: MerchantMemoryType.EXPENSE
                    if (!replaceAll && mKey in existingMemKeys) {
                        skippedDuplicates++
                    } else {
                        db.merchantMemoryDao().upsert(
                            MerchantMemoryEntity(
                                merchantKey = mKey,
                                displayName = dName,
                                category = cat,
                                type = mType
                            )
                        )
                        existingMemKeys.add(mKey)
                        importedCount++
                    }
                }
            }

            val existingTplKeys = db.parseTemplateDao().getAll()
                .mapTo(mutableSetOf()) { "${it.senderPattern.trim().uppercase()}|${it.regex}" }
            root.optJSONArray("parseTemplates")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val sPat = o.optNullableString("senderPattern") ?: continue
                    val rx = o.optNullableString("regex") ?: continue
                    val fMap = o.optNullableString("fieldMap") ?: continue
                    val createdBy = o.optNullableString("createdBy") ?: TemplateCreator.USER
                    val fp = "${sPat.trim().uppercase()}|$rx"
                    if (fp in existingTplKeys) {
                        if (!replaceAll) skippedDuplicates++
                    } else {
                        val oldId = o.optLong("id", 0L)
                        db.parseTemplateDao().insert(
                            ParseTemplateEntity(
                                id = if (replaceAll && oldId > 0L) oldId else 0L,
                                senderPattern = sPat,
                                regex = rx,
                                fieldMap = fMap,
                                createdBy = createdBy
                            )
                        )
                        existingTplKeys.add(fp)
                        importedCount++
                    }
                }
            }
            if (db.parseTemplateDao().count() == 0) {
                db.parseTemplateDao().insertAll(StarterSmsTemplates.defaults())
            }
        }
        } catch (t: Throwable) {
            // Rollback any newly written vault files if the DB transaction aborted
            newlyCreatedVaultRefs.forEach { rewardCodeVault.deleteCode(it) }
            throw t
        }
        // Transaction succeeded; safely clean up old vault files from replaced redemptions
        oldVaultRefsToDelete.forEach { rewardCodeVault.deleteCode(it) }

        // 12. Restore or merge AI learned habits
        root.optJSONObject("habits")?.let { habitsObj ->
            val importedHabits = UserHabits.fromJsonString(habitsObj.toString())
            if (replaceAll) {
                prefs.saveHabits(importedHabits)
            } else {
                val current = prefs.getHabits()
                prefs.saveHabits(
                    UserHabits(
                        personToType = importedHabits.personToType + current.personToType,
                        wordToCategory = importedHabits.wordToCategory + current.wordToCategory,
                        merchantToCategory = importedHabits.merchantToCategory + current.merchantToCategory,
                        categoryToLastAccount = importedHabits.categoryToLastAccount + current.categoryToLastAccount
                    )
                )
            }
        }

        // 13. Restore safe preferences on replaceAll & always ensure defaultAccountId stays valid
        val importedPrefsObj = root.optJSONObject("preferences")
        val allAccountsNow = db.accountDao().getAll()
        val currentDefaultAccId = prefs.getCurrent().defaultAccountId
        val mappedDefaultFromBackup = importedPrefsObj?.optNullableLong("defaultAccountId")?.let { accountIdMap[it] }
        val validDefaultAccountId = when {
            replaceAll && mappedDefaultFromBackup != null && allAccountsNow.any { it.id == mappedDefaultFromBackup } ->
                mappedDefaultFromBackup
            allAccountsNow.any { it.id == currentDefaultAccId } -> currentDefaultAccId
            else -> allAccountsNow.firstOrNull { !it.archived }?.id ?: allAccountsNow.firstOrNull()?.id ?: 0L
        }
        if (validDefaultAccountId > 0L) {
            prefs.setDefaultAccountId(validDefaultAccountId)
        }

        if (replaceAll && importedPrefsObj != null) {
            importedPrefsObj.optNullableString("defaultReminderTime")?.let { t ->
                DateUtils.normalizeTimeTo24h(t)?.let { prefs.setDefaultReminderTime(it) }
            }
            if (importedPrefsObj.has("defaultNotifyDayBefore") && !importedPrefsObj.isNull("defaultNotifyDayBefore")) {
                prefs.setDefaultNotifyDayBefore(importedPrefsObj.optBoolean("defaultNotifyDayBefore", true))
            }
            if (importedPrefsObj.has("budgetAlertsEnabled") && !importedPrefsObj.isNull("budgetAlertsEnabled")) {
                prefs.setBudgetAlertsEnabled(importedPrefsObj.optBoolean("budgetAlertsEnabled", true))
            }
            if (importedPrefsObj.has("repeatPendingAlertsEnabled") && !importedPrefsObj.isNull("repeatPendingAlertsEnabled")) {
                prefs.setRepeatPendingAlertsEnabled(importedPrefsObj.optBoolean("repeatPendingAlertsEnabled", true))
            }
            importedPrefsObj.optNullableString("timeZoneMode")?.let { tzName ->
                runCatching { AppTimeZoneMode.valueOf(tzName) }.getOrNull()?.let { mode ->
                    prefs.setTimeZoneMode(mode)
                    DateUtils.setTimeZoneId(mode.zoneId)
                }
            }
            importedPrefsObj.optNullableString("themeMode")?.let { modeName ->
                runCatching { ThemeMode.valueOf(modeName) }.getOrNull()?.let { prefs.setThemeMode(it) }
            }
            importedPrefsObj.optNullableString("appColorTheme")?.let { ctName ->
                runCatching { com.example.ui.theme.AppColorTheme.valueOf(ctName) }.getOrNull()?.let { prefs.setAppColorTheme(it) }
            }
            importedPrefsObj.optNullableString("colorThemeMode")?.let { ctmName ->
                runCatching { com.example.ui.theme.ColorThemeMode.valueOf(ctmName) }.getOrNull()?.let { prefs.setColorThemeMode(it) }
            }
            importedPrefsObj.optNullableString("appFont")?.let { fontName ->
                runCatching { AppFont.valueOf(fontName) }.getOrNull()?.let { prefs.setAppFont(it) }
            }
            importedPrefsObj.optNullableString("appFontSize")?.let { sizeName ->
                runCatching { AppFontSize.valueOf(sizeName) }.getOrNull()?.let { prefs.setAppFontSize(it) }
            }
            if (importedPrefsObj.has("aiQuickSaveEnabled") && !importedPrefsObj.isNull("aiQuickSaveEnabled")) {
                prefs.setAiQuickSaveEnabled(importedPrefsObj.optBoolean("aiQuickSaveEnabled", false))
            }
            if (importedPrefsObj.has("aiHybridLocalEnabled") && !importedPrefsObj.isNull("aiHybridLocalEnabled")) {
                prefs.setAiHybridLocalEnabled(importedPrefsObj.optBoolean("aiHybridLocalEnabled", true))
            }
            importedPrefsObj.optNullableString("aiModelTier")?.let { tierName ->
                runCatching { AiModelTier.valueOf(tierName) }.getOrNull()?.let { prefs.setAiModelTier(it) }
            }
            importedPrefsObj.optNullableString("customAiModelId")?.let { customId ->
                prefs.setCustomAiModelId(customId)
            }
            if (importedPrefsObj.has("permissionsPromptShown") && !importedPrefsObj.isNull("permissionsPromptShown")) {
                prefs.setPermissionsPromptShown(importedPrefsObj.optBoolean("permissionsPromptShown", false))
            }
            if (importedPrefsObj.has("smsAutoCaptureEnabled") && !importedPrefsObj.isNull("smsAutoCaptureEnabled")) {
                prefs.setSmsAutoCaptureEnabled(importedPrefsObj.optBoolean("smsAutoCaptureEnabled", false))
            }
            if (importedPrefsObj.has("smsAutoSaveThreshold") && !importedPrefsObj.isNull("smsAutoSaveThreshold")) {
                prefs.setSmsAutoSaveThreshold(importedPrefsObj.optInt("smsAutoSaveThreshold", 85))
            }
            importedPrefsObj.optNullableString("smsTrackedSendersJson")?.let { rulesJson ->
                prefs.setSmsTrackedSendersJson(rulesJson)
            }
            importedPrefsObj.optNullableString("smsEditRulesJson")?.let { editRulesJson ->
                prefs.setSmsEditRulesJson(editRulesJson)
            }
            if (importedPrefsObj.has("offlineOnlyMode") && !importedPrefsObj.isNull("offlineOnlyMode")) {
                prefs.setOfflineOnlyMode(importedPrefsObj.optBoolean("offlineOnlyMode", false))
            }
            importedPrefsObj.optNullableString("voiceLanguageTag")?.let { langTag ->
                prefs.setVoiceLanguageTag(langTag)
            }
            if (importedPrefsObj.has("monthlyIncomeHintPaise") && !importedPrefsObj.isNull("monthlyIncomeHintPaise")) {
                prefs.setMonthlyIncomeHintPaise(importedPrefsObj.optLong("monthlyIncomeHintPaise", 0L))
            }
            importedPrefsObj.optNullableString("notificationAllowlistPackages")?.let { csv ->
                prefs.setNotificationAllowlistPackages(csv)
            }
        }

        return ImportResult(importedCount = importedCount, skippedDuplicates = skippedDuplicates)
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key, "").trim().ifBlank { null }
    }

    private fun JSONObject.optNullableLong(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        return optLong(key)
    }

    private fun mergeCommaList(existing: String, incoming: String): String {
        val seen = LinkedHashMap<String, String>()
        (existing.split(",") + incoming.split(",")).forEach { raw ->
            val clean = raw.trim()
            if (clean.isNotEmpty()) {
                val key = clean.lowercase()
                if (!seen.containsKey(key)) seen[key] = clean
            }
        }
        return seen.values.joinToString(", ")
    }

    private fun txFingerprint(t: TransactionEntity): String = listOf(
        t.type,
        t.amountPaise,
        t.accountId,
        t.toAccountId ?: "",
        t.categoryId ?: "",
        t.personId ?: "",
        t.dateEpochDay,
        t.createdAt,
        t.payee?.trim()?.lowercase().orEmpty(),
        t.note?.trim()?.lowercase().orEmpty()
    ).joinToString("|")

    private fun ledgerFingerprint(le: LedgerEntryEntity): String = listOf(
        le.personId,
        le.kind,
        le.amountPaise,
        le.accountId,
        le.dateEpochDay,
        le.createdAt,
        le.note?.trim()?.lowercase().orEmpty()
    ).joinToString("|")

    private fun buyFingerprint(b: BuyItemEntity): String = listOf(
        b.name.trim().lowercase(),
        b.dueType,
        b.dueEpochDay ?: "",
        b.done,
        b.createdAt
    ).joinToString("|")

    private fun todoFingerprint(t: TodoEntity): String = listOf(
        t.title.trim().lowercase(),
        t.dueEpochDay ?: "",
        t.done,
        t.createdAt
    ).joinToString("|")

    private fun reminderFingerprint(r: ReminderEntity): String = listOf(
        r.title.trim().lowercase(),
        r.epochDay,
        r.timeOfDay,
        r.repeat,
        r.done,
        r.completedAt ?: "",
        r.createdAt
    ).joinToString("|")

    private fun recurringFingerprint(r: RecurringRuleEntity): String = listOf(
        r.title.trim().lowercase(),
        r.amountPaise,
        r.accountId,
        r.categoryId,
        r.frequency,
        r.dayOfPeriod
    ).joinToString("|")

    private fun inboxFingerprint(item: InboxItemEntity): String = listOf(
        item.rawText.trim().lowercase(),
        item.status,
        item.createdAt
    ).joinToString("|")
}
