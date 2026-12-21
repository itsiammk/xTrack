package com.example.rewards

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RewardBlueprintCodecTest {

    private val sampleAccount = RewardAccountEntity(
        id = 1L,
        name = "HDFC",
        blueprintId = "XTRW-AB23-CD45"
    )
    private val sampleCards = listOf(
        RewardCardEntity(id = 10L, accountId = 1L, name = "Millennia", type = RewardCardType.CREDIT, last4 = "4821")
    )
    private val sampleOffers = mapOf(
        10L to listOf(
            RewardOfferEntity(
                id = 100L,
                cardId = 10L,
                title = "Quarterly Milestone Voucher",
                frequency = RewardFrequency.QUARTERLY,
                cycleBasis = RewardCycleBasis.CALENDAR,
                valueInr = 1000L,
                notes = "Spend 1L",
                isActive = true
            ),
            RewardOfferEntity(
                id = 101L,
                cardId = 10L,
                title = "Custom 2-Month Perk",
                frequency = RewardFrequency.CUSTOM,
                customIntervalMonths = 2,
                cycleBasis = RewardCycleBasis.ANNIVERSARY,
                anchorDate = 20100L,
                valueInr = 500L,
                isActive = false
            )
        )
    )

    @Test
    fun generateBlueprintId_matchesExpectedFormat() {
        repeat(20) {
            val id = RewardBlueprintCodec.generateBlueprintId()
            assertTrue("Expected XTRW-XXXX-XXXX, got $id", RewardBlueprintCodec.isShortBlueprintId(id))
        }
    }

    @Test
    fun encodeSingleAccount_roundTripsAndOmitsLast4ByDefault() {
        val export = RewardBlueprintCodec.encodeSingleAccount(
            account = sampleAccount,
            cards = sampleCards,
            offersByCard = sampleOffers,
            includeLast4 = false
        )

        assertEquals("XTRW-AB23-CD45", export.shortId)
        assertTrue(export.portableCode.startsWith(RewardBlueprintCodec.PREFIX))
        assertEquals(1, export.accountCount)
        assertEquals(1, export.cardCount)
        assertEquals(2, export.offerCount)

        val decoded = RewardBlueprintCodec.decode(export.portableCode)
        assertNotNull(decoded)
        assertEquals("XTRW-AB23-CD45", decoded!!.blueprintId)
        assertEquals(1, decoded.accounts.size)

        val acc = decoded.accounts.first()
        assertEquals("HDFC", acc.name)
        assertEquals("XTRW-AB23-CD45", acc.blueprintId)
        val card = acc.cards.first()
        assertEquals("Millennia", card.name)
        assertEquals(RewardCardType.CREDIT, card.type)
        assertNull("last4 must be omitted when includeLast4 is false", card.last4)

        assertEquals(2, card.offers.size)
        assertEquals("Quarterly Milestone Voucher", card.offers[0].title)
        assertEquals(1000L, card.offers[0].valueInr)
        assertTrue(card.offers[0].isActive)
        assertEquals(RewardFrequency.CUSTOM, card.offers[1].frequency)
        assertEquals(2, card.offers[1].customIntervalMonths)
        assertEquals(20100L, card.offers[1].anchorDate)
        assertFalse(card.offers[1].isActive)
    }

    @Test
    fun encodeSingleAccount_includesLast4WhenRequestedAndExcludesRedemptions() {
        val export = RewardBlueprintCodec.encodeSingleAccount(
            account = sampleAccount,
            cards = sampleCards,
            offersByCard = sampleOffers,
            includeLast4 = true
        )
        val decoded = RewardBlueprintCodec.decode(export.portableCode)!!
        assertEquals("4821", decoded.accounts.first().cards.first().last4)

        val rawJson = RewardBlueprintCodec.toJson(decoded)
        assertFalse(rawJson.contains("redeemed", ignoreCase = true))
        assertFalse(rawJson.contains("coupon", ignoreCase = true))
        assertFalse(rawJson.contains("codeEnc", ignoreCase = true))
    }

    @Test
    fun decode_handlesInvalidInputsGracefully() {
        assertNull(RewardBlueprintCodec.decode(""))
        assertNull(RewardBlueprintCodec.decode("XTRW1:!!!not-base64!!!"))
        assertNull(RewardBlueprintCodec.decode("{\"v\":1,\"id\":\"X\",\"accounts\":[]}"))
    }
}
