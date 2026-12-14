package com.example.ai

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryKind
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.data.local.XTrackDatabase
import com.example.data.prefs.PreferencesRepository
import com.example.domain.util.DateUtils
import com.example.rewards.RewardAccountEntity
import com.example.rewards.RewardCardEntity
import com.example.rewards.RewardCardType
import com.example.rewards.RewardCycleBasis
import com.example.rewards.RewardFrequency
import com.example.rewards.RewardOfferEntity
import com.example.ui.screens.AskYourDataSheet
import com.example.ui.theme.XTrackTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class, qualifiers = "w412dp-h915dp")
class AskAiCrashReproTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun renderAskYourDataSheet_idleAndLoadingAndAnswer_doesNotCrash() {
        composeTestRule.setContent {
            XTrackTheme {
                AskYourDataSheet(
                    initialQuery = "summarise whole month",
                    fromComposer = true,
                    isLoading = false,
                    answer = AiQueryAnswer(
                        headline = "You spent ₹1,200 this month",
                        bullets = listOf("Food: ₹1,200 (2 tx)"),
                        suggestedRoute = "money",
                        suggestedActionLabel = "Open Money"
                    ),
                    errorMessage = null,
                    onAsk = {},
                    onNavigateRoute = {},
                    onLogAsEntry = {},
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("ask_ai_input", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithTag("ask_ai_send_button", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithText("You spent ₹1,200 this month", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithText("Open Money", useUnmergedTree = true).assertExists()
    }

    @Test
    fun buildSnapshotJson_succeedsOnPopulatedDatabase() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, XTrackDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val accId = db.accountDao().insert(AccountEntity(name = "HDFC", type = AccountType.BANK, openingBalancePaise = 500000L))
            val catId = db.categoryDao().insert(CategoryEntity(name = "Food", icon = "food", colorHex = "#FF0000", kind = CategoryKind.EXPENSE))
            db.transactionDao().insert(
                TransactionEntity(
                    type = TransactionType.EXPENSE,
                    amountPaise = 45000L,
                    accountId = accId,
                    categoryId = catId,
                    payee = "Swiggy",
                    dateEpochDay = DateUtils.todayEpochDay()
                )
            )
            val rAcc = db.rewardDao().insertAccount(RewardAccountEntity(name = "Account 1", sortOrder = 0))
            val rCard = db.rewardDao().insertCard(RewardCardEntity(accountId = rAcc, name = "Millennia", type = RewardCardType.CREDIT))
            db.rewardDao().insertOffer(
                RewardOfferEntity(
                    cardId = rCard,
                    title = "Nykaa ₹500",
                    frequency = RewardFrequency.QUARTERLY,
                    cycleBasis = RewardCycleBasis.CALENDAR,
                    valueInr = 500L
                )
            )
            val json = LocalDataSnapshotBuilder.buildSnapshotJson(db)
            assertTrue(json.contains("\"this_month\""))
            assertTrue(json.contains("\"Swiggy\""))
            assertTrue(json.contains("\"rewards\""))
        } finally {
            db.close()
        }
    }

    @Test
    fun aiAssistant_allOperationsReturnResultFailureInsteadOfCrashing() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PreferencesRepository(ctx)
        val assistant = XTrackAiAssistant(prefs)

        val qaResult = assistant.askYourData("summarise whole month", "{}")
        assertNotNull(qaResult)
        assertTrue(qaResult.isFailure)

        val briefResult = assistant.generateMonthlyBrief("2026-12", "{}")
        assertNotNull(briefResult)
        assertTrue(briefResult.isFailure)

        val couponResult = assistant.extractRewardCoupon("Your voucher code is NYK123", null)
        assertNotNull(couponResult)
        assertTrue(couponResult.isFailure)
    }
}
