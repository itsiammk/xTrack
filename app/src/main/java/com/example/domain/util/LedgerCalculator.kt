package com.example.domain.util

import com.example.data.local.AccountEntity
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.LedgerKind
import com.example.data.local.PersonEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType

/**
 * Pure Kotlin financial math helpers for account balances and person udhaar balances.
 */
object LedgerCalculator {

    /** Account balances in paise: opening balance + credits - debits. */
    fun computeAccountBalances(
        accounts: List<AccountEntity>,
        transactions: List<TransactionEntity>,
        ledgerEntries: List<LedgerEntryEntity>
    ): Map<Long, Long> {
        val map = accounts.associate { it.id to it.openingBalancePaise }.toMutableMap()
        for (tx in transactions) {
            when (tx.type) {
                TransactionType.INCOME -> {
                    map[tx.accountId] = (map[tx.accountId] ?: 0L) + tx.amountPaise
                }
                TransactionType.EXPENSE -> {
                    map[tx.accountId] = (map[tx.accountId] ?: 0L) - tx.amountPaise
                }
                TransactionType.TRANSFER -> {
                    map[tx.accountId] = (map[tx.accountId] ?: 0L) - tx.amountPaise
                    tx.toAccountId?.let { toId ->
                        map[toId] = (map[toId] ?: 0L) + tx.amountPaise
                    }
                }
            }
        }
        for (le in ledgerEntries) {
            when (le.kind) {
                LedgerKind.REPAY_RECEIVED, LedgerKind.BORROW -> {
                    map[le.accountId] = (map[le.accountId] ?: 0L) + le.amountPaise
                }
                LedgerKind.LEND, LedgerKind.REPAY_PAID -> {
                    map[le.accountId] = (map[le.accountId] ?: 0L) - le.amountPaise
                }
            }
        }
        return map
    }

    /** Person balances in paise: positive = they owe me, negative = I owe them. */
    fun computePersonBalances(
        people: List<PersonEntity>,
        ledgerEntries: List<LedgerEntryEntity>
    ): Map<Long, Long> {
        val map = people.associate { it.id to 0L }.toMutableMap()
        for (le in ledgerEntries) {
            val delta = when (le.kind) {
                LedgerKind.LEND -> le.amountPaise
                LedgerKind.BORROW -> -le.amountPaise
                LedgerKind.REPAY_RECEIVED -> -le.amountPaise
                LedgerKind.REPAY_PAID -> le.amountPaise
                else -> 0L
            }
            map[le.personId] = (map[le.personId] ?: 0L) + delta
        }
        return map
    }
}
