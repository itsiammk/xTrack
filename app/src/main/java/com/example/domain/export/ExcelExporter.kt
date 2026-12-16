package com.example.domain.export

import android.content.Context
import com.example.data.local.BuyDueType
import com.example.data.local.LedgerKind
import com.example.data.local.ReminderRepeat
import com.example.data.local.TransactionType
import com.example.data.local.XTrackDatabase
import com.example.domain.util.DateUtils
import com.example.rewards.RewardCardType
import com.example.rewards.RewardCycleCalculator
import com.example.rewards.RewardFrequency
import com.example.rewards.RewardOfferStatus
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Generates a cleanly formatted, multi-sheet OOXML .xlsx workbook with:
 * - Calibri typography, deep navy-slate headers, zebra row striping, crisp borders
 * - Explicit column alignments (left text, center dates/tags/status, right INR currency)
 * - Auto-computed column widths, explicit row heights, frozen header row, auto-filter
 * - Live =SUM(...) totals rows on monetary sheets with cached numeric values
 */
class ExcelExporter(
    private val context: Context,
    private val db: XTrackDatabase
) {
    private enum class ColAlign { LEFT, CENTER, RIGHT }
    private enum class Tone { NEUTRAL, POSITIVE, NEGATIVE }

    private sealed interface Cell {
        data class Header(val v: String, val align: ColAlign = ColAlign.LEFT) : Cell
        data class Text(
            val v: String,
            val align: ColAlign = ColAlign.LEFT,
            val tone: Tone = Tone.NEUTRAL
        ) : Cell
        data class MoneyRupees(
            val paise: Long,
            val tone: Tone = Tone.NEUTRAL
        ) : Cell
        data class ExcelDate(val epochDay: Long) : Cell
        data class TotalLabel(val v: String) : Cell
        data class TotalMoney(val paise: Long, val formula: String? = null) : Cell
        data object TotalBlank : Cell
    }

    private data class ColumnSpec(
        val title: String,
        val align: ColAlign = ColAlign.LEFT,
        val minWidth: Int = 12,
        val maxWidth: Int = 42
    )

    private data class SheetData(
        val name: String,
        val columns: List<ColumnSpec>,
        val dataRows: List<List<Cell>>,
        val totalRow: List<Cell>? = null
    )

    suspend fun export(startEpochDay: Long?, endEpochDay: Long?): File {
        val accounts = db.accountDao().getAll().associateBy { it.id }
        val categories = db.categoryDao().getAll().associateBy { it.id }
        val people = db.personDao().getAll().associateBy { it.id }
        val allTx = if (startEpochDay != null && endEpochDay != null) {
            db.transactionDao().getInRange(startEpochDay, endEpochDay)
        } else {
            db.transactionDao().getAll()
        }
        val allExpenseItems = db.expenseItemDao().getAll().groupBy { it.transactionId }
        val ledger = if (startEpochDay != null && endEpochDay != null) {
            db.ledgerEntryDao().getInRange(startEpochDay, endEpochDay)
        } else {
            db.ledgerEntryDao().getAll()
        }
        val allLedgerForBalances = db.ledgerEntryDao().getAll()
        val buyItems = db.buyItemDao().getAll()
        val todos = db.todoDao().getAll()
        val reminders = db.reminderDao().getAll()
        val rewardAccounts = db.rewardDao().getAccounts().associateBy { it.id }
        val rewardCards = db.rewardDao().getCards().associateBy { it.id }
        val rewardOffers = db.rewardDao().getAllOffers()
        val rewardRedemptions = db.rewardDao().getAllRedemptions()

        // 1. Expenses
        val expenseCols = listOf(
            ColumnSpec("Date", ColAlign.CENTER, minWidth = 14, maxWidth = 16),
            ColumnSpec("Category", ColAlign.LEFT, minWidth = 16, maxWidth = 24),
            ColumnSpec("Item / Payee", ColAlign.LEFT, minWidth = 22, maxWidth = 36),
            ColumnSpec("Amount (INR)", ColAlign.RIGHT, minWidth = 17, maxWidth = 22),
            ColumnSpec("Account", ColAlign.LEFT, minWidth = 16, maxWidth = 24),
            ColumnSpec("Note", ColAlign.LEFT, minWidth = 20, maxWidth = 44)
        )
        val expenseRows = mutableListOf<List<Cell>>()
        var expenseTotalPaise = 0L
        allTx.filter { it.type == TransactionType.EXPENSE }.forEach { tx ->
            val items = allExpenseItems[tx.id].orEmpty()
            val cat = categories[tx.categoryId]?.name ?: "Uncategorized"
            val acc = accounts[tx.accountId]?.name ?: ""
            if (items.isEmpty()) {
                expenseTotalPaise += tx.amountPaise
                expenseRows.add(
                    listOf(
                        Cell.ExcelDate(tx.dateEpochDay),
                        Cell.Text(cat),
                        Cell.Text(tx.payee ?: tx.note ?: cat),
                        Cell.MoneyRupees(tx.amountPaise),
                        Cell.Text(acc),
                        Cell.Text(tx.note.orEmpty())
                    )
                )
            } else {
                items.forEach { li ->
                    expenseTotalPaise += li.amountPaise
                    expenseRows.add(
                        listOf(
                            Cell.ExcelDate(tx.dateEpochDay),
                            Cell.Text(cat),
                            Cell.Text(li.name),
                            Cell.MoneyRupees(li.amountPaise),
                            Cell.Text(acc),
                            Cell.Text(tx.note.orEmpty())
                        )
                    )
                }
            }
        }
        val expenseTotalRow = if (expenseRows.isNotEmpty()) {
            listOf(
                Cell.TotalLabel("Total (${expenseRows.size})"),
                Cell.TotalBlank,
                Cell.TotalBlank,
                Cell.TotalMoney(expenseTotalPaise, sumFormula(3, expenseRows.size)),
                Cell.TotalBlank,
                Cell.TotalBlank
            )
        } else null

        // 2. Income
        val incomeCols = listOf(
            ColumnSpec("Date", ColAlign.CENTER, minWidth = 14, maxWidth = 16),
            ColumnSpec("Category", ColAlign.LEFT, minWidth = 16, maxWidth = 26),
            ColumnSpec("Amount (INR)", ColAlign.RIGHT, minWidth = 17, maxWidth = 22),
            ColumnSpec("Account", ColAlign.LEFT, minWidth = 16, maxWidth = 24),
            ColumnSpec("Note", ColAlign.LEFT, minWidth = 20, maxWidth = 44)
        )
        val incomeRows = mutableListOf<List<Cell>>()
        var incomeTotalPaise = 0L
        allTx.filter { it.type == TransactionType.INCOME }.forEach { tx ->
            incomeTotalPaise += tx.amountPaise
            incomeRows.add(
                listOf(
                    Cell.ExcelDate(tx.dateEpochDay),
                    Cell.Text(categories[tx.categoryId]?.name ?: "Income"),
                    Cell.MoneyRupees(tx.amountPaise, Tone.POSITIVE),
                    Cell.Text(accounts[tx.accountId]?.name ?: ""),
                    Cell.Text(tx.note.orEmpty())
                )
            )
        }
        val incomeTotalRow = if (incomeRows.isNotEmpty()) {
            listOf(
                Cell.TotalLabel("Total (${incomeRows.size})"),
                Cell.TotalBlank,
                Cell.TotalMoney(incomeTotalPaise, sumFormula(2, incomeRows.size)),
                Cell.TotalBlank,
                Cell.TotalBlank
            )
        } else null

        // 3. Transfers
        val transferCols = listOf(
            ColumnSpec("Date", ColAlign.CENTER, minWidth = 14, maxWidth = 16),
            ColumnSpec("From Account", ColAlign.LEFT, minWidth = 18, maxWidth = 26),
            ColumnSpec("To Account", ColAlign.LEFT, minWidth = 18, maxWidth = 26),
            ColumnSpec("Amount (INR)", ColAlign.RIGHT, minWidth = 17, maxWidth = 22),
            ColumnSpec("Note", ColAlign.LEFT, minWidth = 20, maxWidth = 44)
        )
        val transferRows = mutableListOf<List<Cell>>()
        var transferTotalPaise = 0L
        allTx.filter { it.type == TransactionType.TRANSFER }.forEach { tx ->
            transferTotalPaise += tx.amountPaise
            transferRows.add(
                listOf(
                    Cell.ExcelDate(tx.dateEpochDay),
                    Cell.Text(accounts[tx.accountId]?.name ?: ""),
                    Cell.Text(accounts[tx.toAccountId]?.name ?: ""),
                    Cell.MoneyRupees(tx.amountPaise),
                    Cell.Text(tx.note.orEmpty())
                )
            )
        }
        val transferTotalRow = if (transferRows.isNotEmpty()) {
            listOf(
                Cell.TotalLabel("Total (${transferRows.size})"),
                Cell.TotalBlank,
                Cell.TotalBlank,
                Cell.TotalMoney(transferTotalPaise, sumFormula(3, transferRows.size)),
                Cell.TotalBlank
            )
        } else null

        // 4. Ledger
        val ledgerCols = listOf(
            ColumnSpec("Date", ColAlign.CENTER, minWidth = 14, maxWidth = 16),
            ColumnSpec("Person", ColAlign.LEFT, minWidth = 18, maxWidth = 26),
            ColumnSpec("Type", ColAlign.CENTER, minWidth = 16, maxWidth = 20),
            ColumnSpec("Amount (INR)", ColAlign.RIGHT, minWidth = 17, maxWidth = 22),
            ColumnSpec("Account", ColAlign.LEFT, minWidth = 16, maxWidth = 24),
            ColumnSpec("Note", ColAlign.LEFT, minWidth = 20, maxWidth = 44)
        )
        val ledgerRows = ledger.map { le ->
            val (kindLabel, tone) = when (le.kind) {
                LedgerKind.LEND -> "Lent" to Tone.POSITIVE
                LedgerKind.BORROW -> "Borrowed" to Tone.NEGATIVE
                LedgerKind.REPAY_RECEIVED -> "Repaid to me" to Tone.POSITIVE
                LedgerKind.REPAY_PAID -> "I repaid" to Tone.NEUTRAL
                else -> le.kind to Tone.NEUTRAL
            }
            listOf(
                Cell.ExcelDate(le.dateEpochDay),
                Cell.Text(people[le.personId]?.name ?: "Unknown"),
                Cell.Text(kindLabel, ColAlign.CENTER, tone),
                Cell.MoneyRupees(le.amountPaise),
                Cell.Text(accounts[le.accountId]?.name ?: ""),
                Cell.Text(le.note.orEmpty())
            )
        }

        // 5. People Balances
        val balances = mutableMapOf<Long, Long>()
        allLedgerForBalances.forEach { le ->
            val delta = when (le.kind) {
                LedgerKind.LEND, LedgerKind.REPAY_PAID -> le.amountPaise
                LedgerKind.BORROW, LedgerKind.REPAY_RECEIVED -> -le.amountPaise
                else -> 0L
            }
            balances[le.personId] = (balances[le.personId] ?: 0L) + delta
        }
        val peopleCols = listOf(
            ColumnSpec("Person", ColAlign.LEFT, minWidth = 20, maxWidth = 28),
            ColumnSpec("Net Balance (INR)", ColAlign.RIGHT, minWidth = 20, maxWidth = 24),
            ColumnSpec("Status", ColAlign.CENTER, minWidth = 15, maxWidth = 18)
        )
        var netPeopleTotalPaise = 0L
        val peopleRows = people.values.sortedBy { it.name.lowercase() }.map { p ->
            val bal = balances[p.id] ?: 0L
            netPeopleTotalPaise += bal
            val (status, tone) = when {
                bal > 0L -> "Owes you" to Tone.POSITIVE
                bal < 0L -> "You owe" to Tone.NEGATIVE
                else -> "Settled" to Tone.NEUTRAL
            }
            listOf(
                Cell.Text(p.name),
                Cell.MoneyRupees(bal, tone),
                Cell.Text(status, ColAlign.CENTER, tone)
            )
        }
        val peopleTotalRow = if (peopleRows.isNotEmpty()) {
            listOf(
                Cell.TotalLabel("Net Total"),
                Cell.TotalMoney(netPeopleTotalPaise, sumFormula(1, peopleRows.size)),
                Cell.TotalBlank
            )
        } else null

        // 6. Buy List
        val buyCols = listOf(
            ColumnSpec("Item", ColAlign.LEFT, minWidth = 24, maxWidth = 40),
            ColumnSpec("Target", ColAlign.CENTER, minWidth = 15, maxWidth = 18),
            ColumnSpec("Due Date", ColAlign.CENTER, minWidth = 14, maxWidth = 16),
            ColumnSpec("Status", ColAlign.CENTER, minWidth = 13, maxWidth = 16)
        )
        val buyRows = buyItems.map { b ->
            val dueLabel = when (b.dueType) {
                BuyDueType.TODAY -> "Today"
                BuyDueType.WEEK -> "This week"
                BuyDueType.MONTH -> "This month"
                BuyDueType.DATE -> "Specific date"
                else -> "Anytime"
            }
            listOf(
                Cell.Text(b.name),
                Cell.Text(dueLabel, ColAlign.CENTER),
                b.dueEpochDay?.let { Cell.ExcelDate(it) } ?: Cell.Text("—", ColAlign.CENTER),
                Cell.Text(
                    if (b.done) "Done" else "Pending",
                    ColAlign.CENTER,
                    if (b.done) Tone.POSITIVE else Tone.NEUTRAL
                )
            )
        }

        // 7. To-do
        val todoCols = listOf(
            ColumnSpec("Task", ColAlign.LEFT, minWidth = 28, maxWidth = 44),
            ColumnSpec("Due Date", ColAlign.CENTER, minWidth = 14, maxWidth = 16),
            ColumnSpec("Status", ColAlign.CENTER, minWidth = 13, maxWidth = 16)
        )
        val todoRows = todos.map { t ->
            listOf(
                Cell.Text(t.title),
                t.dueEpochDay?.let { Cell.ExcelDate(it) } ?: Cell.Text("—", ColAlign.CENTER),
                Cell.Text(
                    if (t.done) "Done" else "Pending",
                    ColAlign.CENTER,
                    if (t.done) Tone.POSITIVE else Tone.NEUTRAL
                )
            )
        }

        // 8. Reminders (Active schedule + Completed history)
        val remCols = listOf(
            ColumnSpec("Title", ColAlign.LEFT, minWidth = 24, maxWidth = 36),
            ColumnSpec("Date", ColAlign.CENTER, minWidth = 14, maxWidth = 16),
            ColumnSpec("Time", ColAlign.CENTER, minWidth = 12, maxWidth = 15),
            ColumnSpec("Repeat", ColAlign.CENTER, minWidth = 14, maxWidth = 18),
            ColumnSpec("Status", ColAlign.CENTER, minWidth = 12, maxWidth = 15),
            ColumnSpec("Completed At", ColAlign.CENTER, minWidth = 18, maxWidth = 22),
            ColumnSpec("Note", ColAlign.LEFT, minWidth = 20, maxWidth = 42)
        )
        val sortedReminders = reminders.sortedWith(
            compareBy<com.example.data.local.ReminderEntity> { it.done }
                .thenBy { if (!it.done) it.epochDay else -(it.completedAt ?: it.createdAt) }
        )
        val remRows = sortedReminders.map { r ->
            val anchor = if (r.anchorDay in 1..31) r.anchorDay else DateUtils.epochDayToYmd(r.epochDay).third
            val repeatLabel = when (r.repeat) {
                ReminderRepeat.DAILY -> "Daily"
                ReminderRepeat.WEEKLY -> "Weekly (${DateUtils.dayOfWeekShortName(r.epochDay)})"
                ReminderRepeat.MONTHLY -> "Monthly (${DateUtils.formatOrdinalDay(anchor)})"
                ReminderRepeat.YEARLY -> "Yearly"
                else -> "Once"
            }
            val completedLabel = if (r.done) {
                DateUtils.formatDateTimeMillis(r.completedAt ?: r.createdAt)
            } else {
                "—"
            }
            listOf(
                Cell.Text(r.title),
                Cell.ExcelDate(r.epochDay),
                Cell.Text(DateUtils.formatTime12h(r.timeOfDay), ColAlign.CENTER),
                Cell.Text(repeatLabel, ColAlign.CENTER),
                Cell.Text(
                    if (r.done) "Done" else "Active",
                    ColAlign.CENTER,
                    if (r.done) Tone.POSITIVE else Tone.NEUTRAL
                ),
                Cell.Text(completedLabel, ColAlign.CENTER),
                Cell.Text(r.note.orEmpty())
            )
        }

        // 9. Monthly Summary
        val summaryCols = listOf(
            ColumnSpec("Month", ColAlign.CENTER, minWidth = 14, maxWidth = 18),
            ColumnSpec("Category", ColAlign.LEFT, minWidth = 18, maxWidth = 28),
            ColumnSpec("Type", ColAlign.CENTER, minWidth = 13, maxWidth = 16),
            ColumnSpec("Total (INR)", ColAlign.RIGHT, minWidth = 18, maxWidth = 22)
        )
        val grouped = allTx.filter { it.type != TransactionType.TRANSFER }
            .groupBy {
                Triple(
                    DateUtils.formatMonthKey(it.dateEpochDay),
                    categories[it.categoryId]?.name ?: "Other",
                    it.type
                )
            }
            .entries.sortedWith(compareBy({ it.key.first }, { it.key.third }, { it.key.second }))
        var summaryNetTotalPaise = 0L
        val summaryRows = grouped.map { (key, list) ->
            val sum = list.sumOf { it.amountPaise }
            val isIncome = key.third == TransactionType.INCOME
            summaryNetTotalPaise += if (isIncome) sum else -sum
            listOf(
                Cell.Text(key.first, ColAlign.CENTER),
                Cell.Text(key.second),
                Cell.Text(
                    if (isIncome) "Income" else "Expense",
                    ColAlign.CENTER,
                    if (isIncome) Tone.POSITIVE else Tone.NEGATIVE
                ),
                Cell.MoneyRupees(sum, if (isIncome) Tone.POSITIVE else Tone.NEUTRAL)
            )
        }
        val summaryTotalRow = if (summaryRows.isNotEmpty()) {
            listOf(
                Cell.TotalLabel("Net Cashflow"),
                Cell.TotalBlank,
                Cell.TotalBlank,
                Cell.TotalMoney(summaryNetTotalPaise)
            )
        } else null

        // 10. Rewards Status (Current cycle status for every reward offer; codes remain masked)
        val rewardToday = RewardCycleCalculator.todayEpochDay()
        val redemptionsByOffer = rewardRedemptions.groupBy { it.offerId }
        val rewardsStatusCols = listOf(
            ColumnSpec("Account", ColAlign.LEFT, minWidth = 16, maxWidth = 24),
            ColumnSpec("Card", ColAlign.LEFT, minWidth = 18, maxWidth = 28),
            ColumnSpec("Type", ColAlign.CENTER, minWidth = 11, maxWidth = 14),
            ColumnSpec("Last 4", ColAlign.CENTER, minWidth = 10, maxWidth = 12),
            ColumnSpec("Offer", ColAlign.LEFT, minWidth = 22, maxWidth = 36),
            ColumnSpec("Frequency", ColAlign.CENTER, minWidth = 14, maxWidth = 18),
            ColumnSpec("Offer State", ColAlign.CENTER, minWidth = 12, maxWidth = 15),
            ColumnSpec("Current Cycle", ColAlign.CENTER, minWidth = 16, maxWidth = 24),
            ColumnSpec("Cycle Ends", ColAlign.CENTER, minWidth = 14, maxWidth = 16),
            ColumnSpec("Days Left", ColAlign.CENTER, minWidth = 11, maxWidth = 14),
            ColumnSpec("Status", ColAlign.CENTER, minWidth = 15, maxWidth = 20),
            ColumnSpec("Prev Cycle Missed", ColAlign.CENTER, minWidth = 16, maxWidth = 18),
            ColumnSpec("Value (INR)", ColAlign.RIGHT, minWidth = 15, maxWidth = 20),
            ColumnSpec("Redeemed On", ColAlign.CENTER, minWidth = 14, maxWidth = 16),
            ColumnSpec("Code Status", ColAlign.CENTER, minWidth = 14, maxWidth = 16),
            ColumnSpec("Code Expiry", ColAlign.CENTER, minWidth = 14, maxWidth = 16),
            ColumnSpec("Notes", ColAlign.LEFT, minWidth = 20, maxWidth = 40)
        )
        var rewardsActiveValuePaise = 0L
        val sortedOffers = rewardOffers.sortedWith(
            compareBy<com.example.rewards.RewardOfferEntity> {
                val card = rewardCards[it.cardId]
                rewardAccounts[card?.accountId]?.sortOrder ?: Int.MAX_VALUE
            }
                .thenBy { rewardCards[it.cardId]?.name?.lowercase().orEmpty() }
                .thenBy { it.title.lowercase() }
        )
        val rewardsStatusRows = sortedOffers.map { offer ->
            val card = rewardCards[offer.cardId]
            val acc = card?.let { rewardAccounts[it.accountId] }
            val reds = redemptionsByOffer[offer.id].orEmpty()
            val redeemedKeys = reds.map { it.cycleKey }.toSet()
            val cycle = RewardCycleCalculator.currentCycle(offer, rewardToday)
            val daysLeft = RewardCycleCalculator.daysLeft(cycle, rewardToday).coerceAtLeast(0)
            val derived = RewardCycleCalculator.deriveCurrentStatus(offer, rewardToday, redeemedKeys)
            val prevMissed = offer.isActive && RewardCycleCalculator.isPreviousCycleMissed(offer, rewardToday, redeemedKeys)
            val currentRed = reds.firstOrNull { it.cycleKey == cycle.cycleKey }

            val (statusLabel, statusTone) = when {
                !offer.isActive -> "Paused" to Tone.NEUTRAL
                derived == RewardOfferStatus.REDEEMED -> "Redeemed" to Tone.POSITIVE
                derived == RewardOfferStatus.EXPIRING_SOON -> "Expiring Soon" to Tone.NEGATIVE
                else -> "Available" to Tone.NEUTRAL
            }
            val (codeStatusLabel, codeStatusTone) = when {
                currentRed == null || currentRed.codeEncrypted.isNullOrBlank() -> "None" to Tone.NEUTRAL
                currentRed.isCodeUsed -> "Used" to Tone.POSITIVE
                currentRed.codeExpiry != null && currentRed.codeExpiry < rewardToday -> "Expired" to Tone.NEGATIVE
                else -> "Unused" to Tone.NEUTRAL
            }
            val valuePaise = ((currentRed?.valueInr ?: offer.valueInr) ?: 0L) * 100L
            if (offer.isActive) rewardsActiveValuePaise += valuePaise

            listOf(
                Cell.Text(acc?.name ?: "Rewards"),
                Cell.Text(card?.name ?: "Card"),
                Cell.Text(if (card?.type == RewardCardType.DEBIT) "Debit" else "Credit", ColAlign.CENTER),
                Cell.Text(card?.last4?.takeIf { it.isNotBlank() } ?: "—", ColAlign.CENTER),
                Cell.Text(offer.title),
                Cell.Text(RewardFrequency.label(offer.frequency, offer.customIntervalMonths), ColAlign.CENTER),
                Cell.Text(if (offer.isActive) "Active" else "Paused", ColAlign.CENTER, if (offer.isActive) Tone.POSITIVE else Tone.NEUTRAL),
                Cell.Text(cycle.cycleKey, ColAlign.CENTER),
                Cell.ExcelDate(cycle.cycleEnd),
                Cell.Text(if (offer.isActive) "${daysLeft}d" else "—", ColAlign.CENTER),
                Cell.Text(statusLabel, ColAlign.CENTER, statusTone),
                Cell.Text(if (prevMissed) "Yes" else "No", ColAlign.CENTER, if (prevMissed) Tone.NEGATIVE else Tone.NEUTRAL),
                Cell.MoneyRupees(valuePaise, if (derived == RewardOfferStatus.REDEEMED) Tone.POSITIVE else Tone.NEUTRAL),
                currentRed?.let { Cell.ExcelDate(it.redeemedOn) } ?: Cell.Text("—", ColAlign.CENTER),
                Cell.Text(codeStatusLabel, ColAlign.CENTER, codeStatusTone),
                currentRed?.codeExpiry?.let { Cell.ExcelDate(it) } ?: Cell.Text("—", ColAlign.CENTER),
                Cell.Text(offer.notes)
            )
        }
        val rewardsStatusTotalRow = if (rewardsStatusRows.isNotEmpty()) {
            listOf(
                Cell.TotalLabel("Total (${rewardsStatusRows.size})"),
                Cell.TotalBlank,
                Cell.TotalBlank,
                Cell.TotalBlank,
                Cell.TotalBlank,
                Cell.TotalBlank,
                Cell.TotalBlank,
                Cell.TotalBlank,
                Cell.TotalBlank,
                Cell.TotalBlank,
                Cell.TotalBlank,
                Cell.TotalBlank,
                Cell.TotalMoney(rewardsActiveValuePaise, sumFormula(12, rewardsStatusRows.size)),
                Cell.TotalBlank,
                Cell.TotalBlank,
                Cell.TotalBlank,
                Cell.TotalBlank
            )
        } else null

        // 11. Reward History (All redeemed cycles)
        val offersById = rewardOffers.associateBy { it.id }
        val filteredRedemptions = if (startEpochDay != null && endEpochDay != null) {
            rewardRedemptions.filter { it.redeemedOn in startEpochDay..endEpochDay }
        } else {
            rewardRedemptions
        }
        val rewardHistoryCols = listOf(
            ColumnSpec("Redeemed On", ColAlign.CENTER, minWidth = 14, maxWidth = 16),
            ColumnSpec("Account", ColAlign.LEFT, minWidth = 16, maxWidth = 24),
            ColumnSpec("Card", ColAlign.LEFT, minWidth = 18, maxWidth = 28),
            ColumnSpec("Offer", ColAlign.LEFT, minWidth = 22, maxWidth = 36),
            ColumnSpec("Cycle", ColAlign.CENTER, minWidth = 16, maxWidth = 24),
            ColumnSpec("Value (INR)", ColAlign.RIGHT, minWidth = 15, maxWidth = 20),
            ColumnSpec("Code Status", ColAlign.CENTER, minWidth = 14, maxWidth = 16),
            ColumnSpec("Code Expiry", ColAlign.CENTER, minWidth = 14, maxWidth = 16)
        )
        var rewardHistoryTotalPaise = 0L
        val rewardHistoryRows = filteredRedemptions.sortedByDescending { it.redeemedOn }.map { r ->
            val offer = offersById[r.offerId]
            val card = offer?.let { rewardCards[it.cardId] }
            val acc = card?.let { rewardAccounts[it.accountId] }
            val valPaise = ((r.valueInr ?: offer?.valueInr) ?: 0L) * 100L
            rewardHistoryTotalPaise += valPaise
            val (codeStatusLabel, codeStatusTone) = when {
                r.codeEncrypted.isNullOrBlank() -> "None" to Tone.NEUTRAL
                r.isCodeUsed -> "Used" to Tone.POSITIVE
                r.codeExpiry != null && r.codeExpiry < rewardToday -> "Expired" to Tone.NEGATIVE
                else -> "Unused" to Tone.NEUTRAL
            }
            listOf(
                Cell.ExcelDate(r.redeemedOn),
                Cell.Text(acc?.name ?: "Rewards"),
                Cell.Text(card?.name ?: "Card"),
                Cell.Text(offer?.title ?: "Offer"),
                Cell.Text(r.cycleKey, ColAlign.CENTER),
                Cell.MoneyRupees(valPaise, Tone.POSITIVE),
                Cell.Text(codeStatusLabel, ColAlign.CENTER, codeStatusTone),
                r.codeExpiry?.let { Cell.ExcelDate(it) } ?: Cell.Text("—", ColAlign.CENTER)
            )
        }
        val rewardHistoryTotalRow = if (rewardHistoryRows.isNotEmpty()) {
            listOf(
                Cell.TotalLabel("Total (${rewardHistoryRows.size})"),
                Cell.TotalBlank,
                Cell.TotalBlank,
                Cell.TotalBlank,
                Cell.TotalBlank,
                Cell.TotalMoney(rewardHistoryTotalPaise, sumFormula(5, rewardHistoryRows.size)),
                Cell.TotalBlank,
                Cell.TotalBlank
            )
        } else null

        val sheets = listOf(
            SheetData("Expenses", expenseCols, expenseRows, expenseTotalRow),
            SheetData("Income", incomeCols, incomeRows, incomeTotalRow),
            SheetData("Transfers", transferCols, transferRows, transferTotalRow),
            SheetData("Ledger", ledgerCols, ledgerRows),
            SheetData("People Balances", peopleCols, peopleRows, peopleTotalRow),
            SheetData("Buy List", buyCols, buyRows),
            SheetData("To-do", todoCols, todoRows),
            SheetData("Reminders", remCols, remRows),
            SheetData("Monthly Summary", summaryCols, summaryRows, summaryTotalRow),
            SheetData("Rewards Status", rewardsStatusCols, rewardsStatusRows, rewardsStatusTotalRow),
            SheetData("Reward History", rewardHistoryCols, rewardHistoryRows, rewardHistoryTotalRow)
        )

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val fileName = "xTrack_${DateUtils.formatIsoDate(DateUtils.todayEpochDay())}.xlsx"
        val outFile = File(exportDir, fileName)
        writeWorkbook(outFile, sheets)
        return outFile
    }

    private fun sumFormula(colIdx: Int, dataRowCount: Int): String {
        val col = colLetter(colIdx)
        val endRow = dataRowCount + 1
        return "SUM(${col}2:${col}$endRow)"
    }

    private fun writeWorkbook(outFile: File, sheets: List<SheetData>) {
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zip ->
            zipEntry(zip, "[Content_Types].xml", contentTypesXml(sheets.size))
            zipEntry(zip, "_rels/.rels", rootRelsXml())
            zipEntry(zip, "xl/workbook.xml", workbookXml(sheets))
            zipEntry(zip, "xl/_rels/workbook.xml.rels", workbookRelsXml(sheets.size))
            zipEntry(zip, "xl/styles.xml", stylesXml())
            sheets.forEachIndexed { idx, sheet ->
                zipEntry(zip, "xl/worksheets/sheet${idx + 1}.xml", sheetXml(sheet, isFirst = idx == 0))
            }
        }
    }

    private fun zipEntry(zip: ZipOutputStream, path: String, content: String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun contentTypesXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..sheetCount) {
            append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("</Types>")
    }

    private fun rootRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
            """</Relationships>"""

    private fun workbookXml(sheets: List<SheetData>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        append("<sheets>")
        sheets.forEachIndexed { idx, s ->
            append("""<sheet name="${escapeXml(s.name)}" sheetId="${idx + 1}" r:id="rId${idx + 1}"/>""")
        }
        append("</sheets></workbook>")
    }

    private fun workbookRelsXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..sheetCount) {
            append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        append("""<Relationship Id="rId${sheetCount + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("</Relationships>")
    }

    private object StyleIdx {
        const val HEADER_LEFT = 0
        const val HEADER_CENTER = 1
        const val HEADER_RIGHT = 2
        const val TEXT_LEFT = 3
        const val TEXT_LEFT_ZEBRA = 4
        const val TEXT_CENTER = 5
        const val TEXT_CENTER_ZEBRA = 6
        const val MONEY_RIGHT = 7
        const val MONEY_RIGHT_ZEBRA = 8
        const val DATE_CENTER = 9
        const val DATE_CENTER_ZEBRA = 10
        const val TEXT_POS_CENTER = 11
        const val TEXT_POS_CENTER_ZEBRA = 12
        const val TEXT_NEG_CENTER = 13
        const val TEXT_NEG_CENTER_ZEBRA = 14
        const val MONEY_POS_RIGHT = 15
        const val MONEY_POS_RIGHT_ZEBRA = 16
        const val MONEY_NEG_RIGHT = 17
        const val MONEY_NEG_RIGHT_ZEBRA = 18
        const val TOTAL_LABEL = 19
        const val TOTAL_BLANK = 20
        const val TOTAL_MONEY = 21
    }

    private fun stylesXml(): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")

        // Number formats: 164 = INR Currency with negative sign, 165 = dd-mmm-yyyy
        append("""<numFmts count="2">""")
        append("""<numFmt numFmtId="164" formatCode="[${'$'}₹-en-IN] #,##0.00;-[${'$'}₹-en-IN] #,##0.00;[${'$'}₹-en-IN] 0.00"/>""")
        append("""<numFmt numFmtId="165" formatCode="dd-mmm-yyyy"/>""")
        append("""</numFmts>""")

        // Fonts (0=body, 1=header white bold, 2=total bold, 3=positive green bold, 4=negative red bold)
        append("""<fonts count="5">""")
        append("""<font><sz val="10.5"/><color rgb="FF1E293B"/><name val="Calibri"/></font>""")
        append("""<font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>""")
        append("""<font><b/><sz val="10.5"/><color rgb="FF0F172A"/><name val="Calibri"/></font>""")
        append("""<font><b/><sz val="10.5"/><color rgb="FF15803D"/><name val="Calibri"/></font>""")
        append("""<font><b/><sz val="10.5"/><color rgb="FFB91C1C"/><name val="Calibri"/></font>""")
        append("""</fonts>""")

        // Fills (0=none, 1=gray125 mandatory, 2=header navy, 3=zebra soft slate, 4=total band)
        append("""<fills count="5">""")
        append("""<fill><patternFill patternType="none"/></fill>""")
        append("""<fill><patternFill patternType="gray125"/></fill>""")
        append("""<fill><patternFill patternType="solid"><fgColor rgb="FF0F172A"/><bgColor indexed="64"/></patternFill></fill>""")
        append("""<fill><patternFill patternType="solid"><fgColor rgb="FFF8FAFC"/><bgColor indexed="64"/></patternFill></fill>""")
        append("""<fill><patternFill patternType="solid"><fgColor rgb="FFE2E8F0"/><bgColor indexed="64"/></patternFill></fill>""")
        append("""</fills>""")

        // Borders (0=none, 1=subtle data grid, 2=header crisp dark, 3=accounting totals top medium + bottom double)
        append("""<borders count="4">""")
        append("""<border><left/><right/><top/><bottom/><diagonal/></border>""")
        append(
            """<border>""" +
                """<left style="thin"><color rgb="FFE2E8F0"/></left>""" +
                """<right style="thin"><color rgb="FFE2E8F0"/></right>""" +
                """<top style="thin"><color rgb="FFE2E8F0"/></top>""" +
                """<bottom style="thin"><color rgb="FFE2E8F0"/></bottom>""" +
                """<diagonal/></border>"""
        )
        append(
            """<border>""" +
                """<left style="thin"><color rgb="FF1E293B"/></left>""" +
                """<right style="thin"><color rgb="FF1E293B"/></right>""" +
                """<top style="thin"><color rgb="FF0F172A"/></top>""" +
                """<bottom style="medium"><color rgb="FF0F172A"/></bottom>""" +
                """<diagonal/></border>"""
        )
        append(
            """<border>""" +
                """<left style="thin"><color rgb="FFCBD5E1"/></left>""" +
                """<right style="thin"><color rgb="FFCBD5E1"/></right>""" +
                """<top style="medium"><color rgb="FF0F172A"/></top>""" +
                """<bottom style="double"><color rgb="FF0F172A"/></bottom>""" +
                """<diagonal/></border>"""
        )
        append("""</borders>""")

        append("""<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""")

        append("""<cellXfs count="22">""")
        // 0..2 Headers
        append(xf(0, 1, 2, 2, "left", wrap = false))
        append(xf(0, 1, 2, 2, "center", wrap = false))
        append(xf(0, 1, 2, 2, "right", wrap = false))
        // 3..4 Body Text Left
        append(xf(0, 0, 0, 1, "left", wrap = true))
        append(xf(0, 0, 3, 1, "left", wrap = true))
        // 5..6 Body Text Center
        append(xf(0, 0, 0, 1, "center", wrap = false))
        append(xf(0, 0, 3, 1, "center", wrap = false))
        // 7..8 Body Money Right
        append(xf(164, 0, 0, 1, "right", wrap = false))
        append(xf(164, 0, 3, 1, "right", wrap = false))
        // 9..10 Body Date Center
        append(xf(165, 0, 0, 1, "center", wrap = false))
        append(xf(165, 0, 3, 1, "center", wrap = false))
        // 11..12 Positive Text Center
        append(xf(0, 3, 0, 1, "center", wrap = false))
        append(xf(0, 3, 3, 1, "center", wrap = false))
        // 13..14 Negative Text Center
        append(xf(0, 4, 0, 1, "center", wrap = false))
        append(xf(0, 4, 3, 1, "center", wrap = false))
        // 15..16 Positive Money Right
        append(xf(164, 3, 0, 1, "right", wrap = false))
        append(xf(164, 3, 3, 1, "right", wrap = false))
        // 17..18 Negative Money Right
        append(xf(164, 4, 0, 1, "right", wrap = false))
        append(xf(164, 4, 3, 1, "right", wrap = false))
        // 19..21 Totals Row
        append(xf(0, 2, 4, 3, "left", wrap = false))
        append(xf(0, 2, 4, 3, "center", wrap = false))
        append(xf(164, 2, 4, 3, "right", wrap = false))
        append("""</cellXfs>""")
        append("""</styleSheet>""")
    }

    private fun xf(
        numFmtId: Int,
        fontId: Int,
        fillId: Int,
        borderId: Int,
        horizontal: String,
        wrap: Boolean
    ): String {
        val wrapAttr = if (wrap) """ wrapText="1"""" else ""
        val applyNum = if (numFmtId != 0) """ applyNumberFormat="1"""" else ""
        return """<xf numFmtId="$numFmtId" fontId="$fontId" fillId="$fillId" borderId="$borderId" xfId="0"$applyNum applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="$horizontal" vertical="center"$wrapAttr/></xf>"""
    }

    private fun sheetXml(sheet: SheetData, isFirst: Boolean): String = buildString {
        val colCount = sheet.columns.size
        val colWidths = computeColumnWidths(sheet)
        val headerCells = sheet.columns.map { Cell.Header(it.title, it.align) }

        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")

        // 1. Frozen top header row
        val tabSelAttr = if (isFirst) """ tabSelected="1"""" else ""
        append("""<sheetViews><sheetView$tabSelAttr workbookViewId="0">""")
        append("""<pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>""")
        append("""<selection pane="bottomLeft" activeCell="A2" sqref="A2"/>""")
        append("""</sheetView></sheetViews>""")

        // 2. Default row height
        append("""<sheetFormatPr defaultRowHeight="22"/>""")

        // 3. Auto-computed column widths so nothing clips or shows ###
        append("<cols>")
        colWidths.forEachIndexed { idx, w ->
            val colIdx = idx + 1
            append("""<col min="$colIdx" max="$colIdx" width="$w" customWidth="1"/>""")
        }
        append("</cols>")

        // 4. Rows
        append("<sheetData>")

        // Header Row (Row 1)
        append("""<row r="1" ht="28" customHeight="1">""")
        headerCells.forEachIndexed { cIdx, cell ->
            val ref = "${colLetter(cIdx)}1"
            val style = when (cell.align) {
                ColAlign.LEFT -> StyleIdx.HEADER_LEFT
                ColAlign.CENTER -> StyleIdx.HEADER_CENTER
                ColAlign.RIGHT -> StyleIdx.HEADER_RIGHT
            }
            append(inlineStringCell(ref, style, cell.v))
        }
        append("</row>")

        // Data Rows (Row 2..N+1)
        sheet.dataRows.forEachIndexed { rIdx, row ->
            val rowNum = rIdx + 2
            val isZebra = (rIdx % 2 == 1)
            append("""<row r="$rowNum" ht="22" customHeight="1">""")
            row.forEachIndexed { cIdx, cell ->
                val ref = "${colLetter(cIdx)}$rowNum"
                when (cell) {
                    is Cell.Header -> append(inlineStringCell(ref, StyleIdx.HEADER_LEFT, cell.v))
                    is Cell.Text -> {
                        val style = when {
                            cell.tone == Tone.POSITIVE ->
                                if (isZebra) StyleIdx.TEXT_POS_CENTER_ZEBRA else StyleIdx.TEXT_POS_CENTER
                            cell.tone == Tone.NEGATIVE ->
                                if (isZebra) StyleIdx.TEXT_NEG_CENTER_ZEBRA else StyleIdx.TEXT_NEG_CENTER
                            cell.align == ColAlign.CENTER ->
                                if (isZebra) StyleIdx.TEXT_CENTER_ZEBRA else StyleIdx.TEXT_CENTER
                            else ->
                                if (isZebra) StyleIdx.TEXT_LEFT_ZEBRA else StyleIdx.TEXT_LEFT
                        }
                        append(inlineStringCell(ref, style, cell.v))
                    }
                    is Cell.MoneyRupees -> {
                        val style = when (cell.tone) {
                            Tone.POSITIVE -> if (isZebra) StyleIdx.MONEY_POS_RIGHT_ZEBRA else StyleIdx.MONEY_POS_RIGHT
                            Tone.NEGATIVE -> if (isZebra) StyleIdx.MONEY_NEG_RIGHT_ZEBRA else StyleIdx.MONEY_NEG_RIGHT
                            Tone.NEUTRAL -> if (isZebra) StyleIdx.MONEY_RIGHT_ZEBRA else StyleIdx.MONEY_RIGHT
                        }
                        val num = cell.paise / 100.0
                        append("""<c r="$ref" s="$style"><v>$num</v></c>""")
                    }
                    is Cell.ExcelDate -> {
                        val style = if (isZebra) StyleIdx.DATE_CENTER_ZEBRA else StyleIdx.DATE_CENTER
                        val serial = DateUtils.toExcelSerialDate(cell.epochDay)
                        append("""<c r="$ref" s="$style"><v>$serial</v></c>""")
                    }
                    else -> append(inlineStringCell(ref, StyleIdx.TEXT_LEFT, ""))
                }
            }
            append("</row>")
        }

        // Totals Row (optional)
        sheet.totalRow?.let { tot ->
            val rowNum = sheet.dataRows.size + 2
            append("""<row r="$rowNum" ht="26" customHeight="1">""")
            tot.forEachIndexed { cIdx, cell ->
                val ref = "${colLetter(cIdx)}$rowNum"
                when (cell) {
                    is Cell.TotalLabel -> append(inlineStringCell(ref, StyleIdx.TOTAL_LABEL, cell.v))
                    is Cell.TotalMoney -> {
                        val num = cell.paise / 100.0
                        if (cell.formula != null) {
                            append("""<c r="$ref" s="${StyleIdx.TOTAL_MONEY}"><f>${escapeXml(cell.formula)}</f><v>$num</v></c>""")
                        } else {
                            append("""<c r="$ref" s="${StyleIdx.TOTAL_MONEY}"><v>$num</v></c>""")
                        }
                    }
                    else -> append("""<c r="$ref" s="${StyleIdx.TOTAL_BLANK}"/>""")
                }
            }
            append("</row>")
        }

        append("</sheetData>")

        // 5. Auto-filter over header + data rows
        if (colCount > 0) {
            val lastCol = colLetter(colCount - 1)
            val lastDataRow = max(1, sheet.dataRows.size + 1)
            append("""<autoFilter ref="A1:${lastCol}$lastDataRow"/>""")
        }

        // 6. Clean print setup (landscape, fit all columns onto 1 page wide)
        append("""<pageMargins left="0.5" right="0.5" top="0.7" bottom="0.7" header="0.3" footer="0.3"/>""")
        append("""<pageSetup orientation="landscape" fitToWidth="1" fitToHeight="0"/>""")
        append("</worksheet>")
    }

    private fun computeColumnWidths(sheet: SheetData): List<Double> {
        return sheet.columns.mapIndexed { colIdx, spec ->
            var maxLen = spec.title.length + 4 // extra room for header filter arrow & bold font
            sheet.dataRows.forEach { row ->
                val cell = row.getOrNull(colIdx) ?: return@forEach
                val est = when (cell) {
                    is Cell.Text -> cell.v.length
                    is Cell.MoneyRupees -> 15
                    is Cell.ExcelDate -> 13
                    is Cell.Header -> cell.v.length + 4
                    else -> 10
                }
                if (est > maxLen) maxLen = est
            }
            sheet.totalRow?.getOrNull(colIdx)?.let { cell ->
                val est = when (cell) {
                    is Cell.TotalLabel -> cell.v.length + 2
                    is Cell.TotalMoney -> 16
                    else -> 0
                }
                if (est > maxLen) maxLen = est
            }
            val padded = min(spec.maxWidth, max(spec.minWidth, maxLen + 3))
            padded.toDouble()
        }
    }

    private fun inlineStringCell(ref: String, style: Int, value: String): String {
        val preserve = if (value.startsWith(" ") || value.endsWith(" ")) """ xml:space="preserve"""" else ""
        return """<c r="$ref" t="inlineStr" s="$style"><is><t$preserve>${escapeXml(value)}</t></is></c>"""
    }

    private fun colLetter(idx: Int): String {
        var n = idx
        val sb = StringBuilder()
        while (n >= 0) {
            sb.insert(0, ('A' + (n % 26)))
            n = n / 26 - 1
        }
        return sb.toString()
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
