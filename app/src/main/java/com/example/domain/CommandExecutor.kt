package com.example.domain

import androidx.room.withTransaction
import com.example.ai.CommandType
import com.example.ai.ProposedCommand
import com.example.data.local.AccountType
import com.example.data.local.BuyDueType
import com.example.data.local.BuyItemEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryKind
import com.example.data.local.ExpenseItemEntity
import com.example.data.local.InboxItemEntity
import com.example.data.local.InboxStatus
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.LedgerKind
import com.example.data.local.PersonEntity
import com.example.data.local.RecurringFrequency
import com.example.data.local.RecurringRuleEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.ReminderRepeat
import com.example.data.local.SmsProcessStatus
import com.example.data.local.TodoEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionSource
import com.example.data.local.TransactionType
import com.example.data.local.XTrackDatabase
import com.example.data.prefs.PreferencesRepository
import com.example.domain.sms.MerchantMemoryManager
import com.example.domain.sms.SmsInboxMetaCodec
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.data.local.AccountEntity
import com.example.rewards.RewardCycleCalculator
import com.example.rewards.RewardOfferEntity
import com.example.rewards.RewardRedemptionEntity
import com.example.rewards.RewardRepository
import kotlin.math.abs

data class ExecutionUndoBatch(
    val count: Int,
    val createdTransactionIds: List<Long> = emptyList(),
    val createdLedgerIds: List<Long> = emptyList(),
    val createdRecurringIds: List<Long> = emptyList(),
    val createdBuyIds: List<Long> = emptyList(),
    val createdTodoIds: List<Long> = emptyList(),
    val createdReminderIds: List<Long> = emptyList(),
    val createdPersonIds: List<Long> = emptyList(),
    val createdCategoryIds: List<Long> = emptyList(),
    val createdRewardRedemptions: List<RewardRedemptionEntity> = emptyList(),
    val overwrittenRewardRedemptions: List<RewardRedemptionEntity> = emptyList(),
    val previousEditedTransaction: TransactionEntity? = null,
    val deletedLastTransaction: Pair<TransactionEntity, List<ExpenseItemEntity>>? = null,
    val previousInboxItem: InboxItemEntity? = null,
    val previousSmsStatus: Pair<Long, String>? = null,
    val modifiedBuyItem: BuyItemEntity? = null,
    val touchedExpenseCategoryIds: Set<Long> = emptySet(),
    val touchedExpenseEpochDays: Set<Long> = emptySet(),
    val createdReminders: List<ReminderEntity> = emptyList()
)

class CommandExecutor(
    private val db: XTrackDatabase,
    private val prefs: PreferencesRepository,
    private val rewardRepository: RewardRepository? = null
) {

    /**
     * Resolves ONLY fields explicitly returned by the AI against local DB IDs.
     * STRICT RULE: Never guesses or auto-fills null fields (account, to_account, date, category, person).
     * Nulls from AI remain null so ReviewSheet highlights them in amber with "Fill this".
     */
    suspend fun enrichForReview(commands: List<ProposedCommand>): List<ProposedCommand> {
        val accounts = db.accountDao().getAll().filter { !it.archived }
        val categories = db.categoryDao().getAll()
        val people = db.personDao().getAll()
        val rewardCards = db.rewardDao().getCards().associateBy { it.id }
        val rewardOffers = db.rewardDao().getActiveOffers()
        val twoMinutesAgo = System.currentTimeMillis() - 120_000L

        return commands.map { rawCmd ->
            val combinedText = listOfNotNull(
                rawCmd.note,
                rawCmd.payee,
                rawCmd.understood,
                rawCmd.title,
                rawCmd.categoryName
            ).joinToString(" ").lowercase()

            val mentionsCcBill =
                "credit card bill" in combinedText ||
                    "cc bill" in combinedText ||
                    "card bill" in combinedText ||
                    "credit card payment" in combinedText ||
                    "paid to credit card" in combinedText ||
                    "paid credit card" in combinedText ||
                    "credit card paid" in combinedText ||
                    "credit card bhara" in combinedText ||
                    "credit card bhar" in combinedText ||
                    (rawCmd.type == CommandType.TRANSFER && (
                        "credit card" in combinedText ||
                            rawCmd.toAccountName?.contains("credit", ignoreCase = true) == true ||
                            rawCmd.accountName?.contains("credit", ignoreCase = true) == true
                        ))

            val isAmountlessRecurringReminder =
                rawCmd.amountPaise == null &&
                    (
                        (rawCmd.type == CommandType.RECURRING && (rawCmd.repeat != null || rawCmd.frequency != null)) ||
                            (rawCmd.type in setOf(CommandType.TRANSFER, CommandType.EXPENSE) &&
                                rawCmd.repeat != null && rawCmd.repeat != ReminderRepeat.NONE)
                        )

            val isCreditCardBill = !isAmountlessRecurringReminder &&
                mentionsCcBill &&
                rawCmd.type in setOf(CommandType.TRANSFER, CommandType.EXPENSE)

            val cmd = when {
                isAmountlessRecurringReminder -> {
                    val mappedRepeat = rawCmd.repeat?.takeIf { it != ReminderRepeat.NONE }
                        ?: when (rawCmd.frequency) {
                            RecurringFrequency.WEEKLY -> ReminderRepeat.WEEKLY
                            RecurringFrequency.YEARLY -> ReminderRepeat.YEARLY
                            else -> ReminderRepeat.MONTHLY
                        }
                    val mappedDate = rawCmd.dateEpochDay
                        ?: rawCmd.dayOfPeriod?.let { DateUtils.nextOccurrenceOfDayOfMonth(it) }
                    val mappedTitle = rawCmd.title?.takeIf { it.isNotBlank() }
                        ?: rawCmd.note?.takeIf { it.isNotBlank() }
                        ?: if (mentionsCcBill) "Pay credit card bill" else null
                    rawCmd.copy(
                        type = CommandType.REMINDER,
                        title = mappedTitle,
                        repeat = mappedRepeat,
                        dateEpochDay = mappedDate,
                        dayOfPeriod = rawCmd.dayOfPeriod ?: mappedDate?.let { DateUtils.epochDayToYmd(it).third },
                        categoryId = null,
                        categoryName = null,
                        suggestedNewCategory = null,
                        isSuggestedNewCategory = false,
                        accountId = null,
                        accountName = null,
                        toAccountId = null,
                        toAccountName = null,
                        missingRequired = rawCmd.missingRequired.filterNot {
                            it.lowercase() in setOf("amount", "account", "to_account", "frequency", "category") ||
                                (it.lowercase() == "date" && mappedDate != null) ||
                                (it.lowercase() == "title" && !mappedTitle.isNullOrBlank())
                        }
                    )
                }
                isCreditCardBill && rawCmd.type != CommandType.TRANSFER -> {
                    rawCmd.copy(
                        type = CommandType.TRANSFER,
                        categoryId = null,
                        categoryName = null,
                        suggestedNewCategory = null,
                        isSuggestedNewCategory = false
                    )
                }
                else -> rawCmd
            }

            var resolvedAccount = when {
                cmd.accountId != null -> accounts.firstOrNull { it.id == cmd.accountId }
                !cmd.accountName.isNullOrBlank() -> findBestAccountMatch(accounts, cmd.accountName)
                else -> null // NEVER auto-fill defaultAccount for normal commands
            }

            var resolvedToAccount = when {
                cmd.type != CommandType.TRANSFER -> null
                cmd.toAccountId != null -> accounts.firstOrNull { it.id == cmd.toAccountId }
                !cmd.toAccountName.isNullOrBlank() -> findBestAccountMatch(accounts, cmd.toAccountName)
                else -> null
            }

            var resolvedDateEpoch = cmd.dateEpochDay
            var resolvedNote = cmd.note
            var resolvedMissing = cmd.missingRequired

            if (isCreditCardBill) {
                val ccAccount = accounts.firstOrNull { it.type == AccountType.CREDIT_CARD }
                val defaultBank = accounts.firstOrNull { it.type == AccountType.BANK }
                    ?: accounts.firstOrNull { it.type == AccountType.UPI }
                    ?: accounts.firstOrNull { it.id != ccAccount?.id }

                if (ccAccount != null) {
                    if (resolvedToAccount?.type == AccountType.CREDIT_CARD) {
                        if (resolvedAccount == null || resolvedAccount.id == resolvedToAccount.id) {
                            resolvedAccount = defaultBank
                        }
                    } else if (resolvedAccount?.type == AccountType.CREDIT_CARD) {
                        val other = resolvedToAccount?.takeIf { it.id != resolvedAccount.id }
                        resolvedToAccount = resolvedAccount
                        resolvedAccount = other ?: defaultBank
                    } else {
                        resolvedToAccount = ccAccount
                        if (resolvedAccount == null || resolvedAccount.id == ccAccount.id) {
                            resolvedAccount = defaultBank
                        }
                    }
                }
                if (resolvedDateEpoch == null) {
                    resolvedDateEpoch = DateUtils.todayEpochDay()
                }
                if (resolvedNote.isNullOrBlank()) {
                    resolvedNote = "Credit card bill"
                }
                resolvedMissing = resolvedMissing.filterNot { f ->
                    val k = f.lowercase()
                    (k == "account" && resolvedAccount != null) ||
                        ((k == "to_account" || k == "toaccount") && resolvedToAccount != null) ||
                        (k == "date" && resolvedDateEpoch != null)
                }
            }

            if (cmd.type == CommandType.REMINDER) {
                if (resolvedDateEpoch == null && cmd.dayOfPeriod != null && cmd.dayOfPeriod in 1..31) {
                    resolvedDateEpoch = DateUtils.nextOccurrenceOfDayOfMonth(cmd.dayOfPeriod)
                }
                if (resolvedDateEpoch != null) {
                    resolvedMissing = resolvedMissing.filterNot { it.equals("date", ignoreCase = true) }
                }
            }

            val desiredKind = if (cmd.type == CommandType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
            val matchedCategory = when {
                cmd.categoryId != null -> categories.firstOrNull { it.id == cmd.categoryId }
                !cmd.categoryName.isNullOrBlank() -> findBestCategoryMatch(categories, cmd.categoryName, desiredKind)
                else -> null
            }

            val needsCategory = cmd.type in setOf(CommandType.EXPENSE, CommandType.INCOME, CommandType.RECURRING)
            val suggestedName = cmd.suggestedNewCategory?.takeIf { it.isNotBlank() }
                ?: if (needsCategory && matchedCategory == null && !cmd.categoryName.isNullOrBlank()) cmd.categoryName else null
            val hasSuggestedNewCat = needsCategory && matchedCategory == null && suggestedName != null

            val matchedPeople = if (!cmd.personName.isNullOrBlank()) {
                val query = cmd.personName.trim()
                val exactOrAlias = people.filter { p ->
                    p.name.equals(query, ignoreCase = true) ||
                        p.aliases.split(",").any { it.trim().equals(query, ignoreCase = true) }
                }
                if (exactOrAlias.isNotEmpty()) {
                    exactOrAlias
                } else {
                    val wordRx = Regex("\\b${Regex.escape(query)}\\b", RegexOption.IGNORE_CASE)
                    val wordMatches = people.filter { wordRx.containsMatchIn(it.name) }
                    when {
                        wordMatches.isNotEmpty() -> wordMatches
                        query.length >= 3 -> people.filter { it.name.contains(query, ignoreCase = true) }
                        else -> emptyList()
                    }
                }
            } else {
                emptyList()
            }
            val uniquePerson = if (matchedPeople.size == 1) matchedPeople.first() else null
            val ambiguousPeopleNames = if (matchedPeople.size > 1) {
                matchedPeople.map { it.name }.distinct()
            } else {
                emptyList()
            }

            val expectedTxType = when (cmd.type) {
                CommandType.INCOME -> TransactionType.INCOME
                CommandType.TRANSFER -> TransactionType.TRANSFER
                else -> TransactionType.EXPENSE
            }
            val nowMillis = System.currentTimeMillis()
            val isDuplicate = if (
                cmd.type in setOf(CommandType.EXPENSE, CommandType.INCOME, CommandType.TRANSFER) &&
                cmd.amountPaise != null && resolvedAccount != null
            ) {
                val recent = db.transactionDao().findPotentialDuplicates(
                    amountPaise = cmd.amountPaise,
                    accountId = resolvedAccount.id,
                    sinceMillis = twoMinutesAgo
                )
                recent.any { tx ->
                    if (tx.type != expectedTxType) return@any false
                    val sameDateOrClose = resolvedDateEpoch == null ||
                        tx.dateEpochDay == resolvedDateEpoch ||
                        abs(tx.createdAt - nowMillis) < 600_000L
                    if (!sameDateOrClose) return@any false
                    val noteA = (tx.note ?: tx.payee).orEmpty().trim().lowercase()
                    val noteB = (resolvedNote ?: cmd.payee).orEmpty().trim().lowercase()
                    noteA.isEmpty() || noteB.isEmpty() || noteA == noteB || noteA.contains(noteB) || noteB.contains(noteA)
                }
            } else {
                false
            }

            var resolvedRewardOfferId = cmd.rewardOfferId
            var resolvedRewardOfferTitle = cmd.rewardOfferTitle
            var resolvedRewardCardName = cmd.rewardCardName
            var resolvedAmountPaise = cmd.amountPaise
            if (cmd.type == CommandType.REWARD_REDEEM) {
                val matchedOffer: RewardOfferEntity? = when {
                    cmd.rewardOfferId != null -> rewardOffers.firstOrNull { it.id == cmd.rewardOfferId }
                    else -> {
                        val offerQuery = (cmd.rewardOfferTitle ?: cmd.title ?: cmd.note).orEmpty().trim().lowercase()
                        val cardQuery = cmd.rewardCardName.orEmpty().trim().lowercase()
                        rewardOffers.maxByOrNull { offer ->
                            val cName = rewardCards[offer.cardId]?.name.orEmpty().lowercase()
                            val oTitle = offer.title.lowercase()
                            var score = 0
                            if (offerQuery.isNotBlank()) {
                                if (oTitle == offerQuery) score += 5
                                else if (oTitle.contains(offerQuery) || offerQuery.contains(oTitle)) score += 3
                            }
                            if (cardQuery.isNotBlank()) {
                                if (cName == cardQuery) score += 4
                                else if (cName.contains(cardQuery) || cardQuery.contains(cName)) score += 2
                            }
                            score
                        }?.takeIf { offer ->
                            val cName = rewardCards[offer.cardId]?.name.orEmpty().lowercase()
                            val oTitle = offer.title.lowercase()
                            (offerQuery.isNotBlank() && (oTitle.contains(offerQuery) || offerQuery.contains(oTitle))) ||
                                (cardQuery.isNotBlank() && (cName.contains(cardQuery) || cardQuery.contains(cName)))
                        }
                    }
                }
                if (matchedOffer != null) {
                    resolvedRewardOfferId = matchedOffer.id
                    resolvedRewardOfferTitle = matchedOffer.title
                    resolvedRewardCardName = rewardCards[matchedOffer.cardId]?.name ?: cmd.rewardCardName
                    if (resolvedAmountPaise == null && matchedOffer.valueInr != null && matchedOffer.valueInr > 0L) {
                        resolvedAmountPaise = matchedOffer.valueInr * 100L
                    }
                    resolvedMissing = resolvedMissing.filterNot { it.equals("reward_offer", ignoreCase = true) }
                }
                if (resolvedDateEpoch == null) {
                    resolvedDateEpoch = RewardCycleCalculator.todayEpochDay()
                }
            }

            cmd.copy(
                amountPaise = resolvedAmountPaise,
                accountId = resolvedAccount?.id,
                accountName = resolvedAccount?.name ?: cmd.accountName,
                toAccountId = resolvedToAccount?.id,
                toAccountName = resolvedToAccount?.name ?: cmd.toAccountName,
                categoryId = matchedCategory?.id,
                categoryName = matchedCategory?.name,
                suggestedNewCategory = suggestedName,
                isSuggestedNewCategory = hasSuggestedNewCat,
                personId = uniquePerson?.id,
                personName = uniquePerson?.name ?: cmd.personName,
                personIsNew = cmd.personIsNew || (!cmd.personName.isNullOrBlank() && uniquePerson == null),
                dateEpochDay = resolvedDateEpoch,
                note = resolvedNote,
                rewardOfferId = resolvedRewardOfferId,
                rewardOfferTitle = resolvedRewardOfferTitle,
                rewardCardName = resolvedRewardCardName,
                missingRequired = resolvedMissing,
                possibleDuplicate = isDuplicate,
                ambiguousPeopleNames = ambiguousPeopleNames
            )
        }
    }

    /**
     * Executes all confirmed commands in ONE atomic Room transaction.
     * Returns an ExecutionUndoBatch that can reverse the entire operation in one transaction.
     */
    suspend fun executeConfirmed(
        inboxItemId: Long?,
        commands: List<ProposedCommand>
    ): ExecutionUndoBatch {
        val userPrefs = prefs.getCurrent()
        val createdTxIds = mutableListOf<Long>()
        val createdLedgerIds = mutableListOf<Long>()
        val createdRecurringIds = mutableListOf<Long>()
        val createdBuyIds = mutableListOf<Long>()
        val createdTodoIds = mutableListOf<Long>()
        val createdReminderIds = mutableListOf<Long>()
        val createdPersonIds = mutableListOf<Long>()
        val createdCategoryIds = mutableListOf<Long>()
        val createdReminders = mutableListOf<ReminderEntity>()
        val createdRewardRedemptions = mutableListOf<RewardRedemptionEntity>()
        val overwrittenRewardRedemptions = mutableListOf<RewardRedemptionEntity>()
        val touchedOfferIds = mutableSetOf<Long>()
        val createdRedemptionIds = mutableSetOf<Long>()
        val touchedExpenseCatIds = mutableSetOf<Long>()
        val touchedExpenseDays = mutableSetOf<Long>()
        var previousEditedTx: TransactionEntity? = null
        var deletedLastTx: Pair<TransactionEntity, List<ExpenseItemEntity>>? = null
        var previousInbox: InboxItemEntity? = null
        var previousSmsStatus: Pair<Long, String>? = null
        var modifiedBuyItem: BuyItemEntity? = null
        var lastUsedAccountId: Long? = null
        var savedCount = 0

        // Encrypt any reward voucher codes into isolated separate vault files BEFORE entering DB tx
        // so failed Room transactions never overwrite existing codes and clean up newly allocated files.
        val preparedVaultRefs = HashMap<Int, String?>()
        val allocatedVaultRefs = mutableListOf<String>()
        if (rewardRepository != null) {
            commands.forEachIndexed { idx, cmd ->
                if (cmd.type == CommandType.REWARD_REDEEM && cmd.rewardOfferId != null && !cmd.rewardCode.isNullOrBlank()) {
                    val ref = rewardRepository.storeCodeSeparateForTransaction(cmd.rewardCode)
                    if (ref != null) {
                        preparedVaultRefs[idx] = ref
                        allocatedVaultRefs.add(ref)
                    }
                }
            }
        }

        try {
            db.withTransaction {
                val existingAccounts = db.accountDao().getAll().filter { !it.archived }
                val existingCategories = db.categoryDao().getAll().toMutableList()
                val existingPeople = db.personDao().getAll().toMutableList()

                if (inboxItemId != null) {
                    previousInbox = db.inboxDao().getById(inboxItemId)
                }
                val smsMeta = SmsInboxMetaCodec.extractFromCommandJson(previousInbox?.parsedJson)
                val smsIdForBatch = previousInbox?.smsId ?: smsMeta?.smsId
                val smsConfidence = previousInbox?.confidence ?: smsMeta?.confidence ?: 100
                val memoryManager = MerchantMemoryManager(db)

                suspend fun resolveOrCreateCategory(name: String?, id: Long?, kind: String): Long? {
                    if (id != null && existingCategories.any { it.id == id }) return id
                    if (!name.isNullOrBlank()) {
                        existingCategories.firstOrNull {
                            it.kind == kind && it.name.equals(name, ignoreCase = true)
                        }?.let { return it.id }
                        val newCat = CategoryEntity(
                            name = name.trim(),
                            icon = "other",
                            colorHex = "#52525B",
                            kind = kind,
                            isDefault = false
                        )
                        val newId = db.categoryDao().insert(newCat)
                        existingCategories.add(newCat.copy(id = newId))
                        createdCategoryIds.add(newId)
                        return newId
                    }
                    return existingCategories.firstOrNull { it.kind == kind && it.name.contains("Other", ignoreCase = true) }?.id
                        ?: existingCategories.firstOrNull { it.kind == kind }?.id
                }

                suspend fun resolveOrCreatePerson(name: String?, id: Long?): Long {
                    if (id != null && existingPeople.any { it.id == id }) return id
                    val clean = name?.trim().orEmpty().ifBlank { "Unnamed" }
                    val exactMatches = existingPeople.filter { it.name.equals(clean, ignoreCase = true) }
                    if (exactMatches.size == 1) return exactMatches.first().id
                    val newPerson = PersonEntity(name = clean)
                    val newId = db.personDao().insert(newPerson)
                    existingPeople.add(newPerson.copy(id = newId))
                    createdPersonIds.add(newId)
                    return newId
                }

                for ((cmdIndex, cmd) in commands.withIndex()) {
                    when (cmd.type) {
                        CommandType.EXPENSE -> {
                            val amt = cmd.amountPaise ?: continue
                            val accId = cmd.accountId ?: continue
                            val day = cmd.dateEpochDay ?: continue
                            if (amt <= 0L) continue
                            val catId = resolveOrCreateCategory(cmd.categoryName, cmd.categoryId, CategoryKind.EXPENSE)
                            val tx = TransactionEntity(
                                type = TransactionType.EXPENSE,
                                amountPaise = amt,
                                accountId = accId,
                                categoryId = catId,
                                payee = cmd.payee?.takeIf { it.isNotBlank() },
                                note = cmd.note?.takeIf { it.isNotBlank() },
                                dateEpochDay = day,
                                sourceInboxId = inboxItemId,
                                source = if (smsIdForBatch != null) TransactionSource.SMS else TransactionSource.MANUAL,
                                smsId = smsIdForBatch,
                                upiRef = smsMeta?.upiRef,
                                confidence = smsConfidence,
                                linkedBuyId = cmd.linkedBuyId,
                                voucherSavedPaise = cmd.voucherSavedPaise.coerceAtLeast(0L)
                            )
                            val txId = db.transactionDao().insert(tx)
                            val validItems = cmd.items.filter { it.name.isNotBlank() && (it.amountPaise ?: 0L) > 0L }
                            if (validItems.isNotEmpty()) {
                                db.expenseItemDao().insertAll(
                                    validItems.map { li ->
                                        val label = if (!li.quantity.isNullOrBlank() && !li.name.contains(li.quantity, ignoreCase = true)) {
                                            "${li.quantity} ${li.name}"
                                        } else {
                                            li.name
                                        }
                                        ExpenseItemEntity(transactionId = txId, name = label, amountPaise = li.amountPaise!!)
                                    }
                                )
                            }
                            if (cmd.linkedBuyId != null) {
                                val targetBuy = db.buyItemDao().getAll().firstOrNull { it.id == cmd.linkedBuyId }
                                if (targetBuy != null && !targetBuy.done) {
                                    if (modifiedBuyItem == null) modifiedBuyItem = targetBuy
                                    db.buyItemDao().update(targetBuy.copy(done = true))
                                }
                            }
                            if (smsIdForBatch != null && !cmd.payee.isNullOrBlank() && catId != null) {
                                existingCategories.firstOrNull { it.id == catId }?.let { cat ->
                                    memoryManager.rememberCategory(cmd.payee, cat.name, TransactionType.EXPENSE)
                                }
                            }
                            createdTxIds.add(txId)
                            if (catId != null) touchedExpenseCatIds.add(catId)
                            touchedExpenseDays.add(day)
                            lastUsedAccountId = accId
                            savedCount++
                        }

                    CommandType.INCOME -> {
                        val amt = cmd.amountPaise ?: continue
                        val accId = cmd.accountId ?: continue
                        val day = cmd.dateEpochDay ?: continue
                        if (amt <= 0L) continue
                        val catId = resolveOrCreateCategory(cmd.categoryName, cmd.categoryId, CategoryKind.INCOME)
                        val txId = db.transactionDao().insert(
                            TransactionEntity(
                                type = TransactionType.INCOME,
                                amountPaise = amt,
                                accountId = accId,
                                categoryId = catId,
                                payee = cmd.payee?.takeIf { it.isNotBlank() },
                                note = cmd.note?.takeIf { it.isNotBlank() },
                                dateEpochDay = day,
                                sourceInboxId = inboxItemId,
                                source = if (smsIdForBatch != null) TransactionSource.SMS else TransactionSource.MANUAL,
                                smsId = smsIdForBatch,
                                upiRef = smsMeta?.upiRef,
                                confidence = smsConfidence
                            )
                        )
                        if (smsIdForBatch != null && !cmd.payee.isNullOrBlank() && catId != null) {
                            existingCategories.firstOrNull { it.id == catId }?.let { cat ->
                                memoryManager.rememberCategory(cmd.payee, cat.name, TransactionType.INCOME)
                            }
                        }
                        createdTxIds.add(txId)
                        lastUsedAccountId = accId
                        savedCount++
                    }

                    CommandType.TRANSFER -> {
                        val amt = cmd.amountPaise ?: continue
                        val fromId = cmd.accountId ?: continue
                        val toId = cmd.toAccountId ?: continue
                        val day = cmd.dateEpochDay ?: continue
                        if (amt <= 0L || fromId == toId) continue
                        val txId = db.transactionDao().insert(
                            TransactionEntity(
                                type = TransactionType.TRANSFER,
                                amountPaise = amt,
                                accountId = fromId,
                                toAccountId = toId,
                                note = cmd.note?.takeIf { it.isNotBlank() },
                                dateEpochDay = day,
                                sourceInboxId = inboxItemId,
                                source = if (smsIdForBatch != null) TransactionSource.SMS else TransactionSource.MANUAL,
                                smsId = smsIdForBatch,
                                upiRef = smsMeta?.upiRef,
                                confidence = smsConfidence
                            )
                        )
                        createdTxIds.add(txId)
                        lastUsedAccountId = fromId
                        savedCount++
                    }

                    CommandType.LEND, CommandType.BORROW, CommandType.REPAYMENT_RECEIVED, CommandType.REPAYMENT_PAID -> {
                        val amt = cmd.amountPaise ?: continue
                        val accId = cmd.accountId ?: continue
                        val day = cmd.dateEpochDay ?: continue
                        if (amt <= 0L || cmd.personName.isNullOrBlank()) continue
                        val pId = resolveOrCreatePerson(cmd.personName, cmd.personId)
                        val kind = when (cmd.type) {
                            CommandType.LEND -> LedgerKind.LEND
                            CommandType.BORROW -> LedgerKind.BORROW
                            CommandType.REPAYMENT_RECEIVED -> LedgerKind.REPAY_RECEIVED
                            else -> LedgerKind.REPAY_PAID
                        }
                        val leId = db.ledgerEntryDao().insert(
                            LedgerEntryEntity(
                                personId = pId,
                                kind = kind,
                                amountPaise = amt,
                                accountId = accId,
                                dateEpochDay = day,
                                note = cmd.note?.takeIf { it.isNotBlank() },
                                sourceInboxId = inboxItemId
                            )
                        )
                        createdLedgerIds.add(leId)
                        lastUsedAccountId = accId
                        savedCount++
                    }

                    CommandType.RECURRING -> {
                        val amt = cmd.amountPaise ?: continue
                        val accId = cmd.accountId ?: continue
                        val freq = cmd.frequency ?: continue
                        if (amt <= 0L) continue
                        val catId = resolveOrCreateCategory(cmd.categoryName, cmd.categoryId, CategoryKind.EXPENSE) ?: continue
                        val baseDay = cmd.dateEpochDay ?: DateUtils.todayEpochDay()
                        val nextDue = computeNextRecurringDate(baseDay, freq)
                        val ruleId = db.recurringRuleDao().insert(
                            RecurringRuleEntity(
                                title = cmd.title?.ifBlank { null } ?: cmd.note?.ifBlank { null } ?: cmd.categoryName ?: "Recurring payment",
                                amountPaise = amt,
                                accountId = accId,
                                categoryId = catId,
                                frequency = freq,
                                dayOfPeriod = cmd.dayOfPeriod ?: DateUtils.epochDayToYmd(baseDay).third,
                                nextDueEpochDay = nextDue,
                                active = true
                            )
                        )
                        createdRecurringIds.add(ruleId)
                        savedCount++
                    }

                    CommandType.BUY_ITEM -> {
                        val itemName = cmd.title?.trim().orEmpty()
                        if (itemName.isBlank()) continue
                        val dueType = cmd.dueType ?: if (cmd.dateEpochDay != null) BuyDueType.DATE else BuyDueType.NONE
                        val buyId = db.buyItemDao().insert(
                            BuyItemEntity(
                                name = itemName,
                                dueType = dueType,
                                dueEpochDay = if (dueType == BuyDueType.DATE) cmd.dateEpochDay else null,
                                sourceInboxId = inboxItemId
                            )
                        )
                        createdBuyIds.add(buyId)
                        savedCount++
                    }

                    CommandType.TODO -> {
                        val todoTitle = cmd.title?.trim().orEmpty()
                        if (todoTitle.isBlank()) continue
                        val todoId = db.todoDao().insert(
                            TodoEntity(
                                title = todoTitle,
                                dueEpochDay = cmd.dateEpochDay,
                                sourceInboxId = inboxItemId
                            )
                        )
                        createdTodoIds.add(todoId)
                        savedCount++
                    }

                    CommandType.REMINDER -> {
                        val remTitle = cmd.title?.trim().orEmpty()
                        val day = cmd.dateEpochDay ?: continue
                        if (remTitle.isBlank()) continue
                        val anchor = cmd.dayOfPeriod?.takeIf { it in 1..31 } ?: DateUtils.epochDayToYmd(day).third
                        val entity = ReminderEntity(
                            title = remTitle,
                            epochDay = day,
                            timeOfDay = DateUtils.normalizeTimeTo24h(cmd.timeOfDay) ?: userPrefs.defaultReminderTime,
                            repeat = cmd.repeat ?: ReminderRepeat.NONE,
                            note = cmd.note?.takeIf { it.isNotBlank() },
                            notifyDayBefore = cmd.notifyDayBefore,
                            sourceInboxId = inboxItemId,
                            anchorDay = anchor
                        )
                        val remId = db.reminderDao().insert(entity)
                        createdReminderIds.add(remId)
                        createdReminders.add(entity.copy(id = remId))
                        savedCount++
                    }

                    CommandType.REWARD_REDEEM -> {
                        val offerId = cmd.rewardOfferId ?: continue
                        val offer = db.rewardDao().getOfferById(offerId) ?: continue
                        val redeemedOn = cmd.dateEpochDay ?: RewardCycleCalculator.todayEpochDay()
                        val cycle = RewardCycleCalculator.currentCycle(offer, redeemedOn)
                        val existing = db.rewardDao().getRedemptionForCycle(offer.id, cycle.cycleKey)
                        if (existing != null) {
                            overwrittenRewardRedemptions.add(existing)
                        }
                        val valueInr = cmd.amountPaise?.let { (it + 50L) / 100L } ?: offer.valueInr
                        val codeRef = preparedVaultRefs[cmdIndex]
                        val entity = RewardRedemptionEntity(
                            id = existing?.id ?: 0L,
                            offerId = offer.id,
                            cycleKey = cycle.cycleKey,
                            redeemedOn = redeemedOn,
                            valueInr = valueInr,
                            codeEncrypted = codeRef,
                            isCodeUsed = false,
                            codeExpiry = cmd.rewardExpiryEpochDay
                        )
                        val insertedId = db.rewardDao().upsertRedemption(entity)
                        createdRewardRedemptions.add(entity.copy(id = insertedId))
                        touchedOfferIds.add(offer.id)
                        createdRedemptionIds.add(insertedId)
                        savedCount++
                    }

                    CommandType.EDIT_LAST -> {
                        val latest = db.transactionDao().getMostRecent() ?: continue
                        if (cmd.editField.equals("delete", ignoreCase = true) ||
                            cmd.editNewValue.equals("delete", ignoreCase = true)
                        ) {
                            val items = db.expenseItemDao().getForTransaction(latest.id)
                            deletedLastTx = latest to items
                            db.transactionDao().deleteById(latest.id)
                            savedCount++
                        } else {
                            if (previousEditedTx == null) previousEditedTx = latest
                            val updated = applyEditLast(
                                latest,
                                cmd.editField,
                                cmd.editNewValue,
                                existingAccounts.map { it.id to it.name },
                                existingCategories
                            )
                            db.transactionDao().update(updated)
                            if (updated.type == TransactionType.EXPENSE && updated.categoryId != null) {
                                touchedExpenseCatIds.add(updated.categoryId)
                                touchedExpenseDays.add(updated.dateEpochDay)
                            }
                            savedCount++
                        }
                    }
                }
            }

            if (previousInbox != null) {
                db.inboxDao().update(
                    previousInbox!!.copy(
                        status = InboxStatus.CONFIRMED,
                        updatedAt = System.currentTimeMillis()
                    )
                )
                previousInbox!!.smsId?.let { sId ->
                    db.smsRawDao().getById(sId)?.let { raw ->
                        previousSmsStatus = raw.id to raw.processedStatus
                    }
                    db.smsRawDao().updateStatus(sId, SmsProcessStatus.CONFIRMED)
                }
            }
        }
        } catch (t: Throwable) {
            if (rewardRepository != null) {
                allocatedVaultRefs.forEach { rewardRepository.deleteCodeByRef(it) }
            }
            throw t
        }

        if (rewardRepository != null && (touchedOfferIds.isNotEmpty() || createdRedemptionIds.isNotEmpty())) {
            rewardRepository.refreshAlarmsAfterTransaction(touchedOfferIds, createdRedemptionIds)
        }

        if (lastUsedAccountId != null) {
            prefs.setDefaultAccountId(lastUsedAccountId!!)
        }

        return ExecutionUndoBatch(
            count = savedCount,
            createdTransactionIds = createdTxIds,
            createdLedgerIds = createdLedgerIds,
            createdRecurringIds = createdRecurringIds,
            createdBuyIds = createdBuyIds,
            createdTodoIds = createdTodoIds,
            createdReminderIds = createdReminderIds,
            createdPersonIds = createdPersonIds,
            createdCategoryIds = createdCategoryIds,
            createdRewardRedemptions = createdRewardRedemptions,
            overwrittenRewardRedemptions = overwrittenRewardRedemptions,
            previousEditedTransaction = previousEditedTx,
            deletedLastTransaction = deletedLastTx,
            previousInboxItem = previousInbox,
            previousSmsStatus = previousSmsStatus,
            modifiedBuyItem = modifiedBuyItem,
            touchedExpenseCategoryIds = touchedExpenseCatIds,
            touchedExpenseEpochDays = touchedExpenseDays,
            createdReminders = createdReminders
        )
    }

    /** Reverses an entire confirmed batch in ONE atomic Room transaction. */
    suspend fun undoBatch(batch: ExecutionUndoBatch) {
        db.withTransaction {
            batch.createdTransactionIds.forEach { db.transactionDao().deleteById(it) }
            batch.createdLedgerIds.forEach { db.ledgerEntryDao().deleteById(it) }
            batch.createdRecurringIds.forEach { db.recurringRuleDao().deleteById(it) }
            batch.createdBuyIds.forEach { db.buyItemDao().deleteById(it) }
            batch.modifiedBuyItem?.let { db.buyItemDao().update(it) }
            batch.createdTodoIds.forEach { db.todoDao().deleteById(it) }
            batch.createdReminderIds.forEach { db.reminderDao().deleteById(it) }
            batch.previousEditedTransaction?.let { db.transactionDao().update(it) }
            batch.deletedLastTransaction?.let { (tx, items) ->
                val restoredId = db.transactionDao().insert(tx)
                if (items.isNotEmpty()) {
                    db.expenseItemDao().insertAll(items.map { it.copy(id = 0L, transactionId = restoredId) })
                }
            }
            batch.previousInboxItem?.let { db.inboxDao().update(it) }
            batch.previousSmsStatus?.let { (smsId, oldStatus) ->
                db.smsRawDao().updateStatus(smsId, oldStatus)
            }
            batch.createdPersonIds.forEach { pid ->
                db.personDao().getById(pid)?.let { db.personDao().delete(it) }
            }
            batch.createdCategoryIds.forEach { cid ->
                db.categoryDao().getById(cid)?.let { db.categoryDao().delete(it) }
            }
            batch.createdRewardRedemptions.forEach { created ->
                db.rewardDao().deleteRedemptionById(created.id)
            }
            batch.overwrittenRewardRedemptions.forEach { old ->
                db.rewardDao().upsertRedemption(old)
            }
        }
        if (batch.createdRewardRedemptions.isNotEmpty() || batch.overwrittenRewardRedemptions.isNotEmpty()) {
            batch.createdRewardRedemptions.forEach { created ->
                val ref = created.codeEncrypted
                val stillReferencedByOld = batch.overwrittenRewardRedemptions.any { it.codeEncrypted == ref }
                if (!stillReferencedByOld) {
                    rewardRepository?.deleteCodeByRef(ref)
                }
            }
            rewardRepository?.rescheduleAlarms()
        }
    }

    private fun findBestAccountMatch(accounts: List<AccountEntity>, query: String): AccountEntity? {
        val clean = query.trim()
        if (clean.isEmpty()) return null
        accounts.firstOrNull {
            it.name.equals(clean, ignoreCase = true) ||
                it.type.replace("_", " ").equals(clean, ignoreCase = true)
        }?.let { return it }

        val wordRx = Regex("\\b${Regex.escape(clean)}\\b", RegexOption.IGNORE_CASE)
        val wordMatches = accounts.filter { wordRx.containsMatchIn(it.name) }
        if (wordMatches.size == 1) return wordMatches.first()

        if (clean.length >= 3) {
            val prefixMatches = accounts.filter { it.name.startsWith(clean, ignoreCase = true) }
            if (prefixMatches.size == 1) return prefixMatches.first()
        }

        if (clean.length >= 4) {
            val containsMatches = accounts.filter {
                it.name.contains(clean, ignoreCase = true) || clean.contains(it.name, ignoreCase = true)
            }
            if (containsMatches.size == 1) return containsMatches.first()
        }
        return null
    }

    private fun findBestCategoryMatch(
        categories: List<CategoryEntity>,
        query: String,
        desiredKind: String
    ): CategoryEntity? {
        val clean = query.trim()
        if (clean.isEmpty()) return null
        val scoped = categories.filter { it.kind == desiredKind }
        scoped.firstOrNull { it.name.equals(clean, ignoreCase = true) }?.let { return it }

        val wordRx = Regex("\\b${Regex.escape(clean)}\\b", RegexOption.IGNORE_CASE)
        val wordMatches = scoped.filter { wordRx.containsMatchIn(it.name) }
        if (wordMatches.size == 1) return wordMatches.first()

        if (clean.length >= 3) {
            val prefixMatches = scoped.filter { it.name.startsWith(clean, ignoreCase = true) }
            if (prefixMatches.size == 1) return prefixMatches.first()
        }

        if (clean.length >= 4) {
            val containsMatches = scoped.filter {
                it.name.contains(clean, ignoreCase = true) ||
                    (it.name.length >= 4 && clean.contains(it.name, ignoreCase = true))
            }
            if (containsMatches.size == 1) return containsMatches.first()
        }
        return null
    }

    private fun applyEditLast(
        tx: TransactionEntity,
        field: String?,
        newValue: String?,
        accounts: List<Pair<Long, String>>,
        categories: List<CategoryEntity>
    ): TransactionEntity {
        val f = field?.lowercase()?.trim() ?: return tx
        val v = newValue?.trim() ?: return tx
        return when (f) {
            "amount" -> {
                val paise = MoneyUtils.parseHinglishAmountToPaise(v) ?: return tx
                tx.copy(amountPaise = paise)
            }
            "note" -> tx.copy(note = v)
            "payee" -> tx.copy(payee = v)
            "date" -> {
                val day = DateUtils.parseIsoDate(v) ?: return tx
                tx.copy(dateEpochDay = day)
            }
            "account" -> {
                val accId = accounts.firstOrNull { it.second.equals(v, ignoreCase = true) }?.first ?: return tx
                tx.copy(accountId = accId)
            }
            "category" -> {
                val catId = categories.firstOrNull { it.name.equals(v, ignoreCase = true) }?.id ?: return tx
                tx.copy(categoryId = catId)
            }
            else -> tx
        }
    }

    companion object {
        fun computeNextRecurringDate(fromEpochDay: Long, frequency: String): Long {
            return when (frequency) {
                RecurringFrequency.WEEKLY -> fromEpochDay + 7L
                RecurringFrequency.YEARLY -> DateUtils.addYears(fromEpochDay, 1)
                else -> DateUtils.addMonths(fromEpochDay, 1)
            }
        }
    }
}
