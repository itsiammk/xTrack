package com.example.ai

import com.example.data.local.BuyDueType
import com.example.data.local.RecurringFrequency
import com.example.data.local.ReminderRepeat
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToLong

object CommandType {
    const val EXPENSE = "expense"
    const val INCOME = "income"
    const val TRANSFER = "transfer"
    const val LEND = "lend"
    const val BORROW = "borrow"
    const val REPAYMENT_RECEIVED = "repayment_received"
    const val REPAYMENT_PAID = "repayment_paid"
    const val RECURRING = "recurring"
    const val BUY_ITEM = "buy_item"
    const val TODO = "todo"
    const val REMINDER = "reminder"
    const val REWARD_REDEEM = "reward_redeem"
    const val EDIT_LAST = "edit_last"
    const val UNKNOWN = "unknown"

    val allEditableTypes = listOf(
        EXPENSE,
        INCOME,
        TRANSFER,
        LEND,
        BORROW,
        REPAYMENT_RECEIVED,
        REPAYMENT_PAID,
        RECURRING,
        BUY_ITEM,
        TODO,
        REMINDER,
        REWARD_REDEEM,
        EDIT_LAST
    )

    fun displayLabel(type: String): String = when (type) {
        EXPENSE -> "Expense"
        INCOME -> "Income"
        TRANSFER -> "Transfer"
        LEND -> "Lend"
        BORROW -> "Borrow"
        REPAYMENT_RECEIVED -> "Repayment in"
        REPAYMENT_PAID -> "Repayment out"
        RECURRING -> "Recurring"
        BUY_ITEM -> "Buy item"
        TODO -> "To-do"
        REMINDER -> "Reminder"
        REWARD_REDEEM -> "Reward redeem"
        EDIT_LAST -> "Edit last"
        else -> "Unknown"
    }
}

data class DraftLineItem(
    val id: Long = System.nanoTime(),
    val name: String,
    val amountPaise: Long? = null,
    val quantity: String? = null
)

data class ProposedCommand(
    val localId: Long = System.nanoTime(),
    val type: String,
    val understood: String = "",
    val confidence: Double = 1.0,
    val reason: String? = null,
    val alternativeType: String? = null,
    val amountPaise: Long? = null,
    val accountName: String? = null,
    val accountId: Long? = null,
    val toAccountName: String? = null,
    val toAccountId: Long? = null,
    val categoryName: String? = null,
    val categoryId: Long? = null,
    val suggestedNewCategory: String? = null,
    val isSuggestedNewCategory: Boolean = false,
    val personName: String? = null,
    val personId: Long? = null,
    val personIsNew: Boolean = false,
    val payee: String? = null,
    val title: String? = null,
    val note: String? = null,
    val dateEpochDay: Long? = null,
    val timeOfDay: String? = null,
    val repeat: String? = null,
    val notifyDayBefore: Boolean = true,
    val dueType: String? = null,
    val frequency: String? = null,
    val dayOfPeriod: Int? = null,
    val items: List<DraftLineItem> = emptyList(),
    val editField: String? = null,
    val editNewValue: String? = null,
    val unknownText: String? = null,
    val rewardCardName: String? = null,
    val rewardOfferTitle: String? = null,
    val rewardOfferId: Long? = null,
    val rewardCode: String? = null,
    val rewardExpiryEpochDay: Long? = null,
    val isLocalFastDraft: Boolean = false,
    val missingRequired: List<String> = emptyList(),
    val possibleDuplicate: Boolean = false,
    val ambiguousPeopleNames: List<String> = emptyList(),
    val linkedBuyId: Long? = null,
    val voucherSavedPaise: Long = 0L,
    val splitPeopleNames: List<String> = emptyList()
) {
    /**
     * Computes currently missing required fields strictly from the command's current state
     * (never auto-filling or guessing).
     */
    fun computeEmptyRequiredFields(hasRecentTransaction: Boolean = true): List<String> {
        val missing = linkedSetOf<String>()
        when (type) {
            CommandType.EXPENSE, CommandType.INCOME -> {
                if ((amountPaise ?: 0L) <= 0L) missing.add("amount")
                if (accountId == null) missing.add("account")
                if (dateEpochDay == null) missing.add("date")
            }
            CommandType.TRANSFER -> {
                if ((amountPaise ?: 0L) <= 0L) missing.add("amount")
                if (accountId == null) missing.add("account")
                if (toAccountId == null || toAccountId == accountId) missing.add("to_account")
                if (dateEpochDay == null) missing.add("date")
            }
            CommandType.LEND, CommandType.BORROW, CommandType.REPAYMENT_RECEIVED, CommandType.REPAYMENT_PAID -> {
                if ((amountPaise ?: 0L) <= 0L) missing.add("amount")
                if (personName.isNullOrBlank()) missing.add("person")
                if (accountId == null) missing.add("account")
                if (dateEpochDay == null) missing.add("date")
            }
            CommandType.RECURRING -> {
                if (title.isNullOrBlank() && note.isNullOrBlank() && categoryName.isNullOrBlank()) missing.add("title")
                if ((amountPaise ?: 0L) <= 0L) missing.add("amount")
                if (accountId == null) missing.add("account")
                if (frequency.isNullOrBlank()) missing.add("frequency")
            }
            CommandType.BUY_ITEM -> {
                if (title.isNullOrBlank()) missing.add("title")
            }
            CommandType.TODO -> {
                if (title.isNullOrBlank()) missing.add("title")
            }
            CommandType.REMINDER -> {
                if (title.isNullOrBlank()) missing.add("title")
                if (dateEpochDay == null) missing.add("date")
            }
            CommandType.REWARD_REDEEM -> {
                if (rewardOfferId == null) missing.add("reward_offer")
            }
            CommandType.EDIT_LAST -> {
                if (!hasRecentTransaction) missing.add("edit_field")
                if (editField.isNullOrBlank()) missing.add("edit_field")
                if (!editField.equals("delete", ignoreCase = true) && editNewValue.isNullOrBlank()) {
                    missing.add("edit_value")
                }
            }
        }
        // Preserve any additional AI-flagged missing_required fields if those fields are still empty
        for (raw in missingRequired) {
            val k = raw.lowercase().trim()
            val stillEmpty = when (k) {
                "amount" -> (amountPaise ?: 0L) <= 0L
                "account", "from_account" -> accountId == null
                "to_account" -> toAccountId == null
                "category" -> categoryId == null && suggestedNewCategory.isNullOrBlank()
                "person" -> personName.isNullOrBlank()
                "title", "name" -> title.isNullOrBlank()
                "date" -> dateEpochDay == null
                "time" -> timeOfDay.isNullOrBlank()
                "frequency" -> frequency.isNullOrBlank()
                "reward_offer" -> rewardOfferId == null
                else -> false
            }
            if (stillEmpty) missing.add(if (k == "from_account") "account" else if (k == "name") "title" else k)
        }
        return missing.toList()
    }

    /**
     * Locally remaps fields when the user taps "Change type" or the one-tap alternative_type chip.
     * No AI call is made; unknown fields remain null.
     */
    fun remapToType(newType: String): ProposedCommand {
        if (newType == type) return this
        val inferredTitle = title?.takeIf { it.isNotBlank() }
            ?: note?.takeIf { it.isNotBlank() }
            ?: payee?.takeIf { it.isNotBlank() }
            ?: personName?.takeIf { it.isNotBlank() }
            ?: unknownText?.takeIf { it.isNotBlank() }

        val inferredNote = note?.takeIf { it.isNotBlank() }
            ?: title?.takeIf { it.isNotBlank() && newType !in setOf(CommandType.BUY_ITEM, CommandType.TODO, CommandType.REMINDER, CommandType.RECURRING) }

        val inferredPayee = when {
            newType == CommandType.EXPENSE && payee.isNullOrBlank() && !personName.isNullOrBlank() -> personName
            else -> payee
        }

        val inferredPerson = when {
            newType in setOf(CommandType.LEND, CommandType.BORROW, CommandType.REPAYMENT_RECEIVED, CommandType.REPAYMENT_PAID) &&
                personName.isNullOrBlank() && !payee.isNullOrBlank() -> payee
            else -> personName
        }

        val clearCategory = newType in setOf(
            CommandType.TRANSFER, CommandType.LEND, CommandType.BORROW,
            CommandType.REPAYMENT_RECEIVED, CommandType.REPAYMENT_PAID,
            CommandType.BUY_ITEM, CommandType.TODO, CommandType.REMINDER,
            CommandType.REWARD_REDEEM, CommandType.EDIT_LAST
        )

        return copy(
            type = newType,
            alternativeType = if (alternativeType == newType) type else alternativeType,
            title = if (newType in setOf(CommandType.BUY_ITEM, CommandType.TODO, CommandType.REMINDER, CommandType.RECURRING)) inferredTitle else title,
            note = inferredNote,
            payee = inferredPayee,
            personName = inferredPerson,
            categoryId = if (clearCategory) null else categoryId,
            categoryName = if (clearCategory) null else categoryName,
            suggestedNewCategory = if (clearCategory) null else suggestedNewCategory,
            isSuggestedNewCategory = if (clearCategory) false else isSuggestedNewCategory,
            toAccountId = if (newType == CommandType.TRANSFER) toAccountId else null,
            toAccountName = if (newType == CommandType.TRANSFER) toAccountName else null,
            missingRequired = emptyList()
        )
    }
}

object CommandJsonCodec {

    private val validTypes = setOf(
        CommandType.EXPENSE, CommandType.INCOME, CommandType.TRANSFER,
        CommandType.LEND, CommandType.BORROW, CommandType.REPAYMENT_RECEIVED,
        CommandType.REPAYMENT_PAID, CommandType.RECURRING, CommandType.BUY_ITEM,
        CommandType.TODO, CommandType.REMINDER, CommandType.REWARD_REDEEM,
        CommandType.EDIT_LAST, CommandType.UNKNOWN
    )

    fun encode(commands: List<ProposedCommand>): String {
        val arr = JSONArray()
        for (cmd in commands) {
            val o = JSONObject()
            o.put("type", cmd.type)
            o.put("understood", cmd.understood)
            o.put("confidence", cmd.confidence)
            cmd.reason?.let { o.put("reason", it) }
            cmd.alternativeType?.let { o.put("alternative_type", it) }
            cmd.amountPaise?.let { o.put("amount_paise", it) }
            cmd.accountName?.let { o.put("account", it) }
            cmd.toAccountName?.let { o.put("to_account", it) }
            cmd.categoryName?.let { o.put("category", it) }
            cmd.suggestedNewCategory?.let { o.put("suggested_new_category", it) }
            cmd.personName?.let { o.put("person", it) }
            o.put("person_is_new", cmd.personIsNew)
            cmd.payee?.let { o.put("payee", it) }
            cmd.title?.let { o.put("title", it) }
            cmd.note?.let { o.put("note", it) }
            cmd.dateEpochDay?.let { o.put("date", DateUtils.formatIsoDate(it)) }
            cmd.timeOfDay?.let { o.put("time", it) }
            cmd.repeat?.let { o.put("repeat", it) }
            o.put("notify_day_before", cmd.notifyDayBefore)
            cmd.dueType?.let { o.put("due", it) }
            cmd.frequency?.let { o.put("frequency", it) }
            cmd.dayOfPeriod?.let { o.put("day", it) }
            cmd.editField?.let { o.put("edit_field", it) }
            cmd.editNewValue?.let { o.put("edit_value", it) }
            cmd.unknownText?.let { o.put("text", it) }
            cmd.rewardCardName?.let { o.put("reward_card", it) }
            cmd.rewardOfferTitle?.let { o.put("reward_offer", it) }
            cmd.rewardOfferId?.let { o.put("reward_offer_id", it) }
            cmd.rewardCode?.let { o.put("reward_code", it) }
            cmd.rewardExpiryEpochDay?.let { o.put("reward_expiry", DateUtils.formatIsoDate(it)) }
            if (cmd.isLocalFastDraft) o.put("is_local_draft", true)
            cmd.linkedBuyId?.let { o.put("linked_buy_id", it) }
            if (cmd.voucherSavedPaise > 0L) o.put("voucher_saved_paise", cmd.voucherSavedPaise)
            if (cmd.missingRequired.isNotEmpty()) {
                o.put("missing_required", JSONArray(cmd.missingRequired))
            }
            if (cmd.items.isNotEmpty()) {
                val itemsArr = JSONArray()
                cmd.items.forEach { li ->
                    itemsArr.put(JSONObject().apply {
                        put("name", li.name)
                        li.amountPaise?.let { put("amount_paise", it) }
                        li.quantity?.let { put("quantity", it) }
                    })
                }
                o.put("items", itemsArr)
            }
            arr.put(o)
        }
        return JSONObject().put("commands", arr).toString()
    }

    /**
     * Strictly parses AI JSON (matching the required schema) or persisted normalized JSON.
     * Preserves nulls faithfully — NEVER invents dates, amounts, or accounts.
     * Returns null on invalid JSON, unknown types, negative/zero amounts, or malformed dates.
     */
    fun decodeStrict(jsonString: String): List<ProposedCommand>? {
        return try {
            val root = JSONObject(jsonString)
            if (!root.has("commands") || root.isNull("commands")) return null
            val arr = root.getJSONArray("commands")
            val result = mutableListOf<ProposedCommand>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val type = o.optString("type", "").lowercase().trim()
                if (type !in validTypes) return null

                val understood = o.optString("understood", "").trim()
                val confidence = o.optDouble("confidence", Double.NaN).let {
                    if (it.isNaN()) return null else it.coerceIn(0.0, 1.0)
                }

                val amountPaise: Long? = when {
                    o.has("amount_paise") && !o.isNull("amount_paise") -> {
                        val v = o.optLong("amount_paise", -1L)
                        if (v <= 0L) return null else v
                    }
                    o.has("amount") && !o.isNull("amount") -> {
                        val v = o.optDouble("amount", Double.NaN)
                        if (!v.isNaN()) {
                            if (v <= 0.0) return null
                            (v * 100.0).roundToLong().takeIf { it > 0L } ?: return null
                        } else {
                            MoneyUtils.parseHinglishAmountToPaise(o.optString("amount", "")) ?: return null
                        }
                    }
                    else -> null
                }

                val isPastRecordType = type in setOf(
                    CommandType.EXPENSE, CommandType.INCOME, CommandType.TRANSFER,
                    CommandType.LEND, CommandType.BORROW, CommandType.REPAYMENT_RECEIVED,
                    CommandType.REPAYMENT_PAID
                )
                val rawDate = optNullableString(o, "date")
                val dateEpoch: Long? = if (rawDate != null) {
                    DateUtils.parseFlexibleDate(rawDate, preferPast = isPastRecordType) ?: return null
                } else {
                    null
                }

                val rawDue = optNullableString(o, "due")
                var dueType: String? = null
                var resolvedDateEpoch = dateEpoch
                if (rawDue != null) {
                    val parsedDueDate = DateUtils.parseFlexibleDate(rawDue, preferPast = false)
                    if (parsedDueDate != null) {
                        dueType = BuyDueType.DATE
                        if (resolvedDateEpoch == null) resolvedDateEpoch = parsedDueDate
                    } else {
                        dueType = when (rawDue.uppercase()) {
                            "TODAY" -> BuyDueType.TODAY
                            "WEEK", "THIS_WEEK" -> BuyDueType.WEEK
                            "MONTH", "THIS_MONTH" -> BuyDueType.MONTH
                            "DATE" -> BuyDueType.DATE
                            "NONE" -> BuyDueType.NONE
                            else -> null
                        }
                    }
                } else if (resolvedDateEpoch != null && type == CommandType.BUY_ITEM) {
                    dueType = BuyDueType.DATE
                }

                val items = mutableListOf<DraftLineItem>()
                if (o.has("items") && !o.isNull("items")) {
                    val itemsArr = o.getJSONArray("items")
                    for (j in 0 until itemsArr.length()) {
                        val io = itemsArr.getJSONObject(j)
                        val itemName = io.optString("name", "").trim()
                        val itemPaise: Long? = when {
                            io.has("amount_paise") && !io.isNull("amount_paise") -> {
                                val v = io.optLong("amount_paise", -1L)
                                if (v <= 0L) null else v
                            }
                            io.has("amount") && !io.isNull("amount") -> {
                                val v = io.optDouble("amount", Double.NaN)
                                if (v.isNaN() || v <= 0.0) null else (v * 100.0).roundToLong().takeIf { it > 0L }
                            }
                            else -> null
                        }
                        val qty = optNullableString(io, "quantity")
                        if (itemName.isNotBlank()) {
                            items.add(DraftLineItem(name = itemName, amountPaise = itemPaise, quantity = qty))
                        }
                    }
                }

                val missingReq = mutableListOf<String>()
                if (o.has("missing_required") && !o.isNull("missing_required")) {
                    val mArr = o.getJSONArray("missing_required")
                    for (j in 0 until mArr.length()) {
                        val f = mArr.optString(j, "").trim()
                        if (f.isNotBlank()) missingReq.add(f)
                    }
                }

                val rawRepeat = optNullableString(o, "repeat")?.uppercase()
                var repeat = when (rawRepeat) {
                    "DAILY" -> ReminderRepeat.DAILY
                    "WEEKLY" -> ReminderRepeat.WEEKLY
                    "MONTHLY" -> ReminderRepeat.MONTHLY
                    "YEARLY" -> ReminderRepeat.YEARLY
                    "NONE" -> ReminderRepeat.NONE
                    else -> null
                }

                val rawFreq = optNullableString(o, "frequency")?.uppercase()
                val frequency = when (rawFreq) {
                    "WEEKLY" -> RecurringFrequency.WEEKLY
                    "MONTHLY" -> RecurringFrequency.MONTHLY
                    "YEARLY" -> RecurringFrequency.YEARLY
                    else -> null
                }

                if (type == CommandType.REMINDER && repeat == null && frequency != null) {
                    repeat = when (frequency) {
                        RecurringFrequency.WEEKLY -> ReminderRepeat.WEEKLY
                        RecurringFrequency.YEARLY -> ReminderRepeat.YEARLY
                        else -> ReminderRepeat.MONTHLY
                    }
                }

                val rawAltType = optNullableString(o, "alternative_type")?.lowercase()
                    ?.takeIf { it in validTypes && it != CommandType.UNKNOWN && it != type }

                val suggestedNewCat = optNullableString(o, "suggested_new_category")
                val categoryName = optNullableString(o, "category")

                val rawTime = optNullableString(o, "time")?.let { DateUtils.normalizeTimeTo24h(it) }

                val explicitDay = if (o.has("day") && !o.isNull("day")) {
                    o.optInt("day", -1).takeIf { it in 1..31 }
                } else null

                if (resolvedDateEpoch == null && explicitDay != null && type in setOf(CommandType.REMINDER, CommandType.RECURRING, CommandType.TODO)) {
                    resolvedDateEpoch = DateUtils.nextOccurrenceOfDayOfMonth(explicitDay)
                }

                val dayOfPeriod = explicitDay ?: resolvedDateEpoch?.let { DateUtils.epochDayToYmd(it).third }

                val editField = optNullableString(o, "edit_field") ?: optNullableString(o, "field")
                val editValue = optNullableString(o, "edit_value") ?: optNullableString(o, "new_value")
                val title = optNullableString(o, "title") ?: optNullableString(o, "name")
                val account = optNullableString(o, "account") ?: optNullableString(o, "from_account")

                val rewardOfferId = if (o.has("reward_offer_id") && !o.isNull("reward_offer_id")) {
                    o.optLong("reward_offer_id", -1L).takeIf { it > 0L }
                } else null
                val rawRewardExpiry = optNullableString(o, "reward_expiry")
                val rewardExpiryEpoch = rawRewardExpiry?.let { DateUtils.parseFlexibleDate(it, preferPast = false) }

                result.add(
                    ProposedCommand(
                        type = type,
                        understood = understood,
                        confidence = confidence,
                        reason = optNullableString(o, "reason"),
                        alternativeType = rawAltType,
                        amountPaise = amountPaise,
                        accountName = account,
                        toAccountName = optNullableString(o, "to_account"),
                        categoryName = categoryName,
                        suggestedNewCategory = suggestedNewCat,
                        isSuggestedNewCategory = suggestedNewCat != null && categoryName == null,
                        personName = optNullableString(o, "person"),
                        personIsNew = o.optBoolean("person_is_new", false),
                        payee = optNullableString(o, "payee"),
                        title = title,
                        note = optNullableString(o, "note"),
                        dateEpochDay = resolvedDateEpoch,
                        timeOfDay = rawTime,
                        repeat = repeat,
                        notifyDayBefore = o.optBoolean("notify_day_before", true),
                        dueType = dueType,
                        frequency = frequency,
                        dayOfPeriod = dayOfPeriod,
                        items = items,
                        editField = editField,
                        editNewValue = editValue,
                        unknownText = optNullableString(o, "text") ?: if (type == CommandType.UNKNOWN) understood else null,
                        rewardCardName = optNullableString(o, "reward_card"),
                        rewardOfferTitle = optNullableString(o, "reward_offer"),
                        rewardOfferId = rewardOfferId,
                        rewardCode = optNullableString(o, "reward_code"),
                        rewardExpiryEpochDay = rewardExpiryEpoch,
                        isLocalFastDraft = o.optBoolean("is_local_draft", false),
                        missingRequired = missingReq,
                        linkedBuyId = if (o.has("linked_buy_id") && !o.isNull("linked_buy_id")) {
                            o.optLong("linked_buy_id", -1L).takeIf { it > 0L }
                        } else null,
                        voucherSavedPaise = o.optLong("voucher_saved_paise", 0L).coerceAtLeast(0L)
                    )
                )
            }
            result
        } catch (_: Exception) {
            null
        }
    }

    private fun optNullableString(o: JSONObject, key: String): String? {
        if (!o.has(key) || o.isNull(key)) return null
        val s = o.optString(key, "").trim()
        return if (s.isBlank() || s.equals("null", ignoreCase = true)) null else s
    }
}
