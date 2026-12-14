package com.example.ai

import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class AiFeaturesUnitTest {

    private val sampleAccounts = listOf(
        AccountEntity(id = 1L, name = "HDFC Bank", type = AccountType.BANK),
        AccountEntity(id = 2L, name = "UPI", type = AccountType.UPI),
        AccountEntity(id = 3L, name = "Cash", type = AccountType.CASH),
        AccountEntity(id = 4L, name = "Millennia Card", type = AccountType.CREDIT_CARD)
    )

    private val sampleCategories = listOf(
        CategoryEntity(id = 10L, name = "Food", icon = "food", colorHex = "#FF0000", kind = CategoryKind.EXPENSE),
        CategoryEntity(id = 11L, name = "Groceries", icon = "groceries", colorHex = "#00FF00", kind = CategoryKind.EXPENSE),
        CategoryEntity(id = 12L, name = "Transport", icon = "transport", colorHex = "#0000FF", kind = CategoryKind.EXPENSE),
        CategoryEntity(id = 13L, name = "Salary", icon = "salary", colorHex = "#00AA00", kind = CategoryKind.INCOME)
    )

    @Test
    fun looksLikeDataQuestion_distinguishesQuestionsFromEntries() {
        assertTrue(HybridLocalParser.looksLikeDataQuestion("How much did I spend on food this month?"))
        assertTrue(HybridLocalParser.looksLikeDataQuestion("Who owes me money"))
        assertTrue(HybridLocalParser.looksLikeDataQuestion("Kitna kharch hua is mahine?"))
        assertTrue(HybridLocalParser.looksLikeDataQuestion("Which rewards are expiring soon?"))
        assertTrue(HybridLocalParser.looksLikeDataQuestion("Compare this month vs last month"))

        assertFalse(HybridLocalParser.looksLikeDataQuestion("200 chai upi"))
        assertFalse(HybridLocalParser.looksLikeDataQuestion("Paid 1200 dinner split with Rahul and Neha"))
        assertFalse(HybridLocalParser.looksLikeDataQuestion("Buy milk today"))
        assertFalse(HybridLocalParser.looksLikeDataQuestion("Remind me to pay rent tomorrow"))
    }

    @Test
    fun tryFastLocalParse_parsesSimpleExpenseWithExplicitAccount() {
        val cmd = HybridLocalParser.tryFastLocalParse(
            rawText = "150 chai upi",
            accounts = sampleAccounts,
            categories = sampleCategories,
            habits = UserHabits()
        )
        assertNotNull(cmd)
        assertEquals(CommandType.EXPENSE, cmd!!.type)
        assertEquals(15000L, cmd.amountPaise)
        assertEquals(2L, cmd.accountId)
        assertEquals(10L, cmd.categoryId)
        assertTrue(cmd.isLocalFastDraft)
    }

    @Test
    fun tryFastLocalParse_usesLearnedMerchantAccountHabit() {
        val habits = UserHabits(
            merchantToCategory = mapOf("zomato" to "Food"),
            merchantToAccount = mapOf("zomato" to "Millennia Card")
        )
        val cmd = HybridLocalParser.tryFastLocalParse(
            rawText = "zomato 420",
            accounts = sampleAccounts,
            categories = sampleCategories,
            habits = habits
        )
        assertNotNull(cmd)
        assertEquals(4L, cmd!!.accountId)
        assertEquals("Millennia Card", cmd.accountName)
        assertEquals(10L, cmd.categoryId)
        assertTrue(cmd.isLocalFastDraft)
    }

    @Test
    fun tryFastLocalParse_defersComplexOrMultiIntentOrSmsToGemini() {
        assertNull(
            HybridLocalParser.tryFastLocalParse(
                rawText = "Paid 1200 dinner split 3 ways with Rahul and Neha",
                accounts = sampleAccounts,
                categories = sampleCategories,
                habits = UserHabits()
            )
        )
        assertNull(
            HybridLocalParser.tryFastLocalParse(
                rawText = "Rs 850.00 debited from A/c XX4321 via UPI/Swiggy Ref 987654",
                accounts = sampleAccounts,
                categories = sampleCategories,
                habits = UserHabits()
            )
        )
        assertNull(
            HybridLocalParser.tryFastLocalParse(
                rawText = "Redeemed Nykaa 500 voucher code NYK99",
                accounts = sampleAccounts,
                categories = sampleCategories,
                habits = UserHabits()
            )
        )
    }

    @Test
    fun userHabits_learnsMerchantToAccountAndPersonAliasesWithBoundedCap() {
        val orig = ProposedCommand(
            localId = 1L,
            type = CommandType.LEND,
            personName = "rohit bhai",
            payee = "Swiggy",
            categoryName = "Other",
            accountName = "UPI"
        )
        val confirmed = orig.copy(
            personName = "Rohit Sharma",
            categoryName = "Food",
            accountName = "Millennia Card"
        )
        val learned = UserHabits.learnFromReview(
            current = UserHabits(),
            originalCommands = listOf(orig),
            confirmedCommands = listOf(confirmed),
            rawInputText = "swiggy 300 rohit bhai"
        )

        assertEquals("Food", learned.merchantToCategory["swiggy"])
        assertEquals("Millennia Card", learned.merchantToAccount["swiggy"])
        assertEquals("Rohit Sharma", learned.personAliases["rohit bhai"])
        assertEquals(CommandType.LEND, learned.personToType["Rohit Sharma"])

        // Ensure JSON round-trip preserves new buckets
        val restored = UserHabits.fromJsonString(learned.toJsonString())
        assertEquals("Millennia Card", restored.merchantToAccount["swiggy"])
        assertEquals("Rohit Sharma", restored.personAliases["rohit bhai"])
    }

    @Test
    fun commandJsonCodec_roundTripsRewardRedeemAndRequiredValidation() {
        val rewardCmd = ProposedCommand(
            localId = 7L,
            type = CommandType.REWARD_REDEEM,
            understood = "Redeem Nykaa quarterly voucher on HDFC Millennia",
            confidence = 0.96,
            amountPaise = 50000L,
            dateEpochDay = 20100L,
            rewardOfferId = 42L,
            rewardOfferTitle = "Nykaa ₹500 voucher",
            rewardCardName = "HDFC Millennia",
            rewardCode = "NYK-ABCD-1234",
            rewardExpiryEpochDay = 20190L,
            isLocalFastDraft = false
        )

        assertTrue(rewardCmd.computeEmptyRequiredFields(hasRecentTransaction = false).isEmpty())

        val missingOffer = rewardCmd.copy(rewardOfferId = null)
        assertTrue("reward_offer" in missingOffer.computeEmptyRequiredFields(hasRecentTransaction = false))

        val encoded = CommandJsonCodec.encode(listOf(rewardCmd))
        val decoded = CommandJsonCodec.decodeStrict(encoded)
        assertNotNull(decoded)
        assertEquals(1, decoded!!.size)
        val out = decoded.first()
        assertEquals(CommandType.REWARD_REDEEM, out.type)
        assertEquals(42L, out.rewardOfferId)
        assertEquals("Nykaa ₹500 voucher", out.rewardOfferTitle)
        assertEquals("HDFC Millennia", out.rewardCardName)
        assertEquals("NYK-ABCD-1234", out.rewardCode)
        assertEquals(20190L, out.rewardExpiryEpochDay)
    }
}
