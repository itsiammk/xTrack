package com.example.ai

import android.graphics.Bitmap

data class ContextAccount(
    val name: String,
    val type: String
)

data class ContextCategory(
    val name: String,
    val kind: String
)

data class ContextPerson(
    val name: String,
    val aliases: String,
    val balanceRupees: Double // positive = they owe me, negative = I owe them
)

data class ContextRecentEntry(
    val type: String,
    val amountRupees: Double?,
    val account: String?,
    val category: String?,
    val person: String?,
    val payee: String?,
    val note: String?,
    val date: String
)

data class ContextRewardOffer(
    val offerId: Long,
    val accountName: String,
    val cardName: String,
    val title: String,
    val valueInr: Long?
)

data class ParseInput(
    val text: String,
    val todayIsoDate: String,
    val weekday: String,
    val currentTime24h: String,
    val timezone: String = "Asia/Kolkata",
    val accounts: List<ContextAccount>,
    val categories: List<ContextCategory>,
    val people: List<ContextPerson>,
    val habits: UserHabits,
    val last5Confirmed: List<ContextRecentEntry>,
    val rewardOffers: List<ContextRewardOffer> = emptyList()
)

sealed interface ParseResult {
    data class Success(
        val commands: List<ProposedCommand>,
        val normalizedJson: String
    ) : ParseResult

    data class Failure(
        val code: String,
        val retryable: Boolean,
        val message: String
    ) : ParseResult
}

data class ApiKeyTestResult(
    val success: Boolean,
    val message: String
)

/**
 * Replaceable AI parser abstraction. App logic never depends on Gemini directly.
 */
interface CommandParser {
    suspend fun parse(input: ParseInput): ParseResult
    suspend fun parseImage(bitmap: Bitmap, input: ParseInput): ParseResult
    suspend fun testConnection(overrideApiKey: String? = null): ApiKeyTestResult
}
