package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.InboxItemEntity
import com.example.data.local.InboxStatus
import com.example.data.local.RecurringRuleEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.domain.HomeLayoutCodec
import com.example.domain.HomeSectionId
import com.example.domain.InboxSummary
import com.example.domain.SafeToSpendHealth
import com.example.domain.SmartInsightsEngine
import com.example.domain.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class HomeRedesignAndInboxSummaryTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `inbox summary separates ready waiting failed and ignores done items`() {
        val items = listOf(
            InboxItemEntity(id = 1, rawText = "Tea 20", inputType = "TEXT", status = InboxStatus.READY_TO_REVIEW),
            InboxItemEntity(id = 2, rawText = "SMS pending", inputType = "TEXT", status = InboxStatus.UNPARSED),
            InboxItemEntity(id = 3, rawText = "Parsing now", inputType = "TEXT", status = InboxStatus.PARSING),
            InboxItemEntity(id = 4, rawText = "Broken parse", inputType = "TEXT", status = InboxStatus.FAILED),
            InboxItemEntity(id = 5, rawText = "Already saved", inputType = "TEXT", status = InboxStatus.CONFIRMED),
            InboxItemEntity(id = 6, rawText = "Discarded", inputType = "TEXT", status = InboxStatus.DISCARDED)
        )

        val summary = InboxSummary.compute(items)

        assertEquals(1, summary.readyToReviewCount)
        assertEquals(2, summary.waitingCount)
        assertEquals(1, summary.failedCount)
        assertEquals(0, summary.needsManualCount)
        assertEquals(4, summary.totalActionableCount)
        assertTrue(summary.summaryDetail.contains("1 ready to review"))
        assertTrue(summary.summaryDetail.contains("2 waiting"))
        assertTrue(summary.summaryDetail.contains("1 failed"))
    }

    @Test
    fun `safe to spend computes honest health states and balance breakdown with buffer`() {
        val today = DateUtils.todayEpochDay()
        val bank = AccountEntity(id = 1, name = "HDFC Bank", type = AccountType.BANK)
        val card = AccountEntity(id = 2, name = "Axis Card", type = AccountType.CREDIT_CARD)

        // Incomplete accounts
        val incomplete = SmartInsightsEngine.computeSafeToSpend(
            accounts = emptyList(),
            accountBalances = emptyMap(),
            transactions = emptyList(),
            recurringRules = emptyList(),
            todayEpochDay = today
        )
        assertEquals(SafeToSpendHealth.INCOMPLETE_ACCOUNTS, incomplete.health)
        assertTrue(incomplete.suppressCelebration)

        // Healthy with buffer & upcoming bill
        val bill = RecurringRuleEntity(
            id = 10,
            title = "Internet",
            amountPaise = 100_000L, // ₹1,000
            accountId = 1,
            categoryId = 1,
            frequency = "MONTHLY",
            dayOfPeriod = 15,
            nextDueEpochDay = today + 3L,
            active = true
        )
        val healthy = SmartInsightsEngine.computeSafeToSpend(
            accounts = listOf(bank, card),
            accountBalances = mapOf(1L to 2_500_000L, 2L to -200_000L), // ₹25,000 - ₹2,000 = ₹23,000 net
            transactions = emptyList(),
            recurringRules = listOf(bill),
            todayEpochDay = today,
            minBalanceBufferPaise = 500_000L // ₹5,000 buffer
        )
        assertEquals(SafeToSpendHealth.HEALTHY, healthy.health)
        assertFalse(healthy.suppressCelebration)
        assertEquals(1_700_000L, healthy.safeToSpendPaise) // ₹23,000 - ₹1,000 - ₹5,000 = ₹17,000
        assertNotNull(healthy.breakdown)
        assertEquals(2_500_000L, healthy.breakdown?.bankAndCashPaise)
        assertEquals(200_000L, healthy.breakdown?.cardDuePaise)
        assertEquals(500_000L, healthy.breakdown?.minBalanceBufferPaise)
        assertEquals(1, healthy.breakdown?.upcomingBills?.size)

        // Negative shortfall
        val negative = SmartInsightsEngine.computeSafeToSpend(
            accounts = listOf(bank),
            accountBalances = mapOf(1L to 50_000L), // ₹500
            transactions = emptyList(),
            recurringRules = listOf(bill), // ₹1,000 due
            todayEpochDay = today
        )
        assertEquals(SafeToSpendHealth.NEGATIVE, negative.health)
        assertTrue(negative.suppressCelebration)
        assertTrue(negative.statusHeadline.contains("Shortfall", ignoreCase = true))

        // Pending inbox transactions
        val pending = SmartInsightsEngine.computeSafeToSpend(
            accounts = listOf(bank),
            accountBalances = mapOf(1L to 2_500_000L),
            transactions = emptyList(),
            recurringRules = emptyList(),
            todayEpochDay = today,
            pendingActionableCount = 3
        )
        assertEquals(SafeToSpendHealth.PENDING_TRANSACTIONS, pending.health)
        assertTrue(pending.suppressCelebration)

        // Unverified balances when transactions exist but balances are zero
        val unverified = SmartInsightsEngine.computeSafeToSpend(
            accounts = listOf(bank),
            accountBalances = mapOf(1L to 0L),
            transactions = listOf(
                TransactionEntity(
                    id = 99,
                    type = TransactionType.EXPENSE,
                    amountPaise = 25_000L,
                    accountId = 1,
                    dateEpochDay = today
                )
            ),
            recurringRules = emptyList(),
            todayEpochDay = today
        )
        assertEquals(SafeToSpendHealth.UNVERIFIED_BALANCES, unverified.health)
        assertTrue(unverified.suppressCelebration)
    }

    @Test
    fun `home layout codec normalizes order and protects required sections from hiding`() {
        val customOrder = listOf(HomeSectionId.RECENT_TX, HomeSectionId.OVERVIEW, HomeSectionId.RECENT_TX)
        val decodedOrder = HomeLayoutCodec.decodeOrder(HomeLayoutCodec.encodeOrder(customOrder))
        assertEquals(HomeSectionId.RECENT_TX, decodedOrder.first())
        assertEquals(HomeSectionId.DEFAULT_ORDER.size, decodedOrder.size)
        assertTrue(decodedOrder.containsAll(HomeSectionId.DEFAULT_ORDER))

        val decodedHidden = HomeLayoutCodec.decodeHidden("overview,needs_attention,insights,recent_tx")
        assertFalse(HomeSectionId.OVERVIEW in decodedHidden)
        assertFalse(HomeSectionId.NEEDS_ATTENTION in decodedHidden)
        assertTrue(HomeSectionId.INSIGHTS in decodedHidden)
        assertTrue(HomeSectionId.RECENT_TX in decodedHidden)
    }

    @Test
    fun `home opens balance breakdown sheet and customize home sheet`() {
        composeTestRule.waitForIdle()

        // Tap Financial Overview hero metric -> opens Balance Breakdown sheet
        composeTestRule.onNodeWithTag("home_safe_to_spend_cell").assertIsDisplayed().performClick()
        composeTestRule.mainClock.advanceTimeBy(300)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Balance breakdown").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_breakdown_open_accounts").performScrollTo().assertIsDisplayed()
        while (composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("popup_close_button")).fetchSemanticsNodes().isNotEmpty()) {
            val nodes = composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("popup_close_button"))
            nodes[nodes.fetchSemanticsNodes().lastIndex].performClick()
            composeTestRule.mainClock.advanceTimeBy(300)
            composeTestRule.waitForIdle()
        }

        // Scroll Home LazyColumn to Customize Home button -> opens Home Customization sheet
        composeTestRule.onNode(androidx.compose.ui.test.hasScrollToNodeAction())
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("home_customize_button"))
        composeTestRule.onNodeWithTag("home_customize_button").assertIsDisplayed().performClick()
        composeTestRule.mainClock.advanceTimeBy(300)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("customize_buffer_input").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("customize_reset_default").performScrollTo().assertIsDisplayed()
    }
}
