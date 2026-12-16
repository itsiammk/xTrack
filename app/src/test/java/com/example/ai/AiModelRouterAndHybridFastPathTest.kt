package com.example.ai

import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryKind
import com.example.data.local.PersonEntity
import com.example.data.local.ReminderRepeat
import com.example.data.prefs.AiModelTier
import com.example.domain.util.DateUtils
import com.google.firebase.ai.type.ThinkingLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiModelRouterAndHybridFastPathTest {

    private val accounts = listOf(
        AccountEntity(id = 1L, name = "HDFC Bank", type = AccountType.BANK),
        AccountEntity(id = 2L, name = "UPI", type = AccountType.UPI),
        AccountEntity(id = 3L, name = "Cash", type = AccountType.CASH),
        AccountEntity(id = 4L, name = "Millennia Card", type = AccountType.CREDIT_CARD)
    )

    private val categories = listOf(
        CategoryEntity(id = 10L, name = "Food", icon = "food", colorHex = "#FF0000", kind = CategoryKind.EXPENSE),
        CategoryEntity(id = 11L, name = "Groceries", icon = "groceries", colorHex = "#00FF00", kind = CategoryKind.EXPENSE),
        CategoryEntity(id = 12L, name = "Bills", icon = "bills", colorHex = "#0000FF", kind = CategoryKind.EXPENSE)
    )

    private val people = listOf(
        PersonEntity(id = 100L, name = "Rahul Verma", aliases = "rahul, rahul v"),
        PersonEntity(id = 101L, name = "Priya", aliases = "")
    )

    @Test
    fun aiModelRouter_defaultsToFlashLiteFirstAndNeverSendsMinimalToHeavyModels() {
        val autoChain = AiModelRouter.buildAttemptChain(AiModelTier.AUTO_FAST, "", AiTaskKind.COMMAND_PARSE)
        assertEquals(
            listOf(AiModelRouter.MODEL_FLASH_LITE, AiModelRouter.MODEL_FLASH_38, AiModelRouter.MODEL_HYDROGEN_4),
            autoChain.map { it.modelName }
        )
        assertEquals(10_000L, autoChain[0].timeoutMs)
        assertEquals(ThinkingLevel.MINIMAL, autoChain[0].thinkingLevel)
        assertEquals("MINIMAL", autoChain[0].restThinkingLevel)
        assertEquals(ThinkingLevel.LOW, autoChain[1].thinkingLevel)
        assertEquals("LOW", autoChain[1].restThinkingLevel)
        assertEquals(ThinkingLevel.LOW, autoChain[2].thinkingLevel)
        assertEquals("LOW", autoChain[2].restThinkingLevel)

        val hydrogenChain = AiModelRouter.buildAttemptChain(AiModelTier.HYDROGEN_4, "", AiTaskKind.COMMAND_PARSE)
        assertEquals(AiModelRouter.MODEL_HYDROGEN_4, hydrogenChain.first().modelName)
        assertEquals(ThinkingLevel.LOW, hydrogenChain.first().thinkingLevel)
        assertEquals("LOW", hydrogenChain.first().restThinkingLevel)

        val flash38Chain = AiModelRouter.buildAttemptChain(AiModelTier.FLASH_38, "", AiTaskKind.QA_OR_BRIEF)
        assertEquals(AiModelRouter.MODEL_FLASH_38, flash38Chain.first().modelName)
        assertEquals(ThinkingLevel.LOW, flash38Chain.first().thinkingLevel)
        assertEquals("LOW", flash38Chain.first().restThinkingLevel)

        val customChain = AiModelRouter.buildAttemptChain(AiModelTier.CUSTOM, "gemini-2.0-flash", AiTaskKind.COMMAND_PARSE)
        assertEquals("gemini-2.0-flash", customChain.first().modelName)
        assertNull(customChain.first().thinkingLevel)
        assertNull(customChain.first().restThinkingLevel)
    }

    @Test
    fun aiModelRouter_autoFastUpgradeChecksConfidenceAndUnknownOnly() {
        val goodCmd = listOf(ProposedCommand(type = CommandType.EXPENSE, confidence = 0.92))
        val lowCmd = listOf(ProposedCommand(type = CommandType.EXPENSE, confidence = 0.55))
        val unknownCmd = listOf(ProposedCommand(type = CommandType.UNKNOWN, confidence = 0.90))

        assertFalse(AiModelRouter.shouldUpgradeAutoFastResult(AiModelTier.AUTO_FAST, AiModelRouter.MODEL_FLASH_LITE, goodCmd))
        assertTrue(AiModelRouter.shouldUpgradeAutoFastResult(AiModelTier.AUTO_FAST, AiModelRouter.MODEL_FLASH_LITE, lowCmd))
        assertTrue(AiModelRouter.shouldUpgradeAutoFastResult(AiModelTier.AUTO_FAST, AiModelRouter.MODEL_FLASH_LITE, unknownCmd))
        assertFalse(AiModelRouter.shouldUpgradeAutoFastResult(AiModelTier.FLASH_LITE, AiModelRouter.MODEL_FLASH_LITE, lowCmd))
        assertFalse(AiModelRouter.shouldUpgradeAutoFastResult(AiModelTier.AUTO_FAST, AiModelRouter.MODEL_FLASH_38, lowCmd))
    }

    @Test
    fun hybridLocalParser_handlesTransferAndCreditCardBillPaymentLocally() {
        val ccBill = HybridLocalParser.tryFastLocalParse(
            rawText = "paid 15000 credit card bill",
            accounts = accounts,
            categories = categories,
            habits = UserHabits(),
            people = people
        )
        assertNotNull(ccBill)
        assertEquals(CommandType.TRANSFER, ccBill!!.type)
        assertEquals(1_500_000L, ccBill.amountPaise)
        assertEquals(1L, ccBill.accountId)
        assertEquals(4L, ccBill.toAccountId)
        assertTrue(ccBill.isLocalFastDraft)

        val transfer = HybridLocalParser.tryFastLocalParse(
            rawText = "transfer 5000 from bank to upi",
            accounts = accounts,
            categories = categories,
            habits = UserHabits(),
            people = people
        )
        assertNotNull(transfer)
        assertEquals(CommandType.TRANSFER, transfer!!.type)
        assertEquals(500_000L, transfer.amountPaise)
        assertEquals(1L, transfer.accountId)
        assertEquals(2L, transfer.toAccountId)
    }

    @Test
    fun hybridLocalParser_handlesSimpleReminderAndDefersAmountBillsToGemini() {
        val rem = HybridLocalParser.tryFastLocalParse(
            rawText = "I have to pay credit card bill every month on 15th",
            accounts = accounts,
            categories = categories,
            habits = UserHabits(),
            people = people
        )
        assertNotNull(rem)
        assertEquals(CommandType.REMINDER, rem!!.type)
        assertEquals(ReminderRepeat.MONTHLY, rem.repeat)
        assertEquals(15, rem.dayOfPeriod)
        assertTrue(rem.isLocalFastDraft)

        val billWithAmount = HybridLocalParser.tryFastLocalParse(
            rawText = "electricity bill 1850 due 10th",
            accounts = accounts,
            categories = categories,
            habits = UserHabits(),
            people = people
        )
        assertNull(billWithAmount)
    }

    @Test
    fun hybridLocalParser_handlesKnownPersonLendRepayAndDefersUnknownPeople() {
        val lend = HybridLocalParser.tryFastLocalParse(
            rawText = "lent 500 to Rahul via UPI",
            accounts = accounts,
            categories = categories,
            habits = UserHabits(),
            people = people
        )
        assertNotNull(lend)
        assertEquals(CommandType.LEND, lend!!.type)
        assertEquals(50_000L, lend.amountPaise)
        assertEquals(100L, lend.personId)
        assertEquals(2L, lend.accountId)

        val repay = HybridLocalParser.tryFastLocalParse(
            rawText = "Rahul returned 500 gpay",
            accounts = accounts,
            categories = categories,
            habits = UserHabits(),
            people = people
        )
        assertNotNull(repay)
        assertEquals(CommandType.REPAYMENT_RECEIVED, repay!!.type)
        assertEquals(100L, repay.personId)

        val unknownPerson = HybridLocalParser.tryFastLocalParse(
            rawText = "lent 500 to Vikram via UPI",
            accounts = accounts,
            categories = categories,
            habits = UserHabits(),
            people = people
        )
        assertNull(unknownPerson)
    }

    @Test
    fun dateUtils_formatRelativeDayUsesPassedTodayWithoutClockDrift() {
        val today = DateUtils.ymdToEpochDay(2026, 5, 10)
        assertEquals("Today", DateUtils.formatRelativeDay(today, today))
        assertEquals("Tomorrow", DateUtils.formatRelativeDay(today + 1L, today))
        assertEquals("Yesterday", DateUtils.formatRelativeDay(today - 1L, today))
        assertEquals("15 May", DateUtils.formatRelativeDay(today + 5L, today))
        assertEquals("15 May 2027", DateUtils.formatRelativeDay(DateUtils.ymdToEpochDay(2027, 5, 15), today))
    }
}
