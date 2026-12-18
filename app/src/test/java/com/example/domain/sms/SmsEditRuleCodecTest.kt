package com.example.domain.sms

import com.example.ai.CommandType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SmsEditRuleCodecTest {

    @Test
    fun buildMessageSignature_normalizesVariableTokensAndKeepsMerchantWording() {
        val sig1 = SmsEditRuleCodec.buildMessageSignature(
            sender = "VM-HDFCBK",
            body = "Rs. 450.00 debited from A/c XX1234 on 12-03-26 14:22 to SWIGGY Ref 601234567890. Avl Bal Rs 15,240.50"
        )
        val sig2 = SmsEditRuleCodec.buildMessageSignature(
            sender = "AD-HDFCBK",
            body = "Rs 1,299.50 debited from A/c XX9988 on 25/08/2026 09:05 to SWIGGY Ref 998877665544. Avl Bal Rs 9,000.00"
        )
        val sigUber = SmsEditRuleCodec.buildMessageSignature(
            sender = "VM-HDFCBK",
            body = "Rs. 450.00 debited from A/c XX1234 on 12-03-26 14:22 to UBER Ref 601234567890. Avl Bal Rs 15,240.50"
        )

        assertEquals(sig1, sig2)
        assertNotEquals(sig1, sigUber)
    }

    @Test
    fun encodeAndDecode_roundTripsAllFields() {
        val rule = SmsEditRule(
            id = "msg:HDFCBK|SAMPLE",
            kind = SmsEditRuleKind.MESSAGE,
            signature = "HDFCBK|SAMPLE",
            targetCommandType = CommandType.TRANSFER,
            preferredPayee = "HDFC Card Bill",
            preferredCategoryName = "Bills & Utilities",
            preferredAccountId = 3L,
            preferredAccountName = "HDFC Savings",
            preferredToAccountId = 7L,
            preferredToAccountName = "HDFC Millennia",
            preferredPersonName = "Rahul",
            preferredNote = "Monthly card bill",
            sourceAccountLast4 = "1234",
            sampleSnippet = "Debited Rs 5000 toward card",
            hitCount = 4,
            updatedAtMillis = 1_750_000_000_000L
        )

        val encoded = SmsEditRuleCodec.encode(listOf(rule))
        val decoded = SmsEditRuleCodec.decode(encoded)

        assertEquals(1, decoded.size)
        val actual = decoded.first()
        assertEquals(rule.id, actual.id)
        assertEquals(rule.kind, actual.kind)
        assertEquals(rule.signature, actual.signature)
        assertEquals(rule.targetCommandType, actual.targetCommandType)
        assertEquals(rule.preferredPayee, actual.preferredPayee)
        assertEquals(rule.preferredCategoryName, actual.preferredCategoryName)
        assertEquals(rule.preferredAccountId, actual.preferredAccountId)
        assertEquals(rule.preferredAccountName, actual.preferredAccountName)
        assertEquals(rule.preferredToAccountId, actual.preferredToAccountId)
        assertEquals(rule.preferredToAccountName, actual.preferredToAccountName)
        assertEquals(rule.preferredPersonName, actual.preferredPersonName)
        assertEquals(rule.preferredNote, actual.preferredNote)
        assertEquals(rule.sourceAccountLast4, actual.sourceAccountLast4)
        assertEquals(rule.sampleSnippet, actual.sampleSnippet)
        assertEquals(4, actual.hitCount)
        assertEquals(1_750_000_000_000L, actual.updatedAtMillis)
    }

    @Test
    fun synthesizeMinimalParsedFromRule_extractsAmountDirectionLast4AndUpiRef() {
        val rule = SmsEditRule(
            id = "msg:UBOI|WEIRD",
            kind = SmsEditRuleKind.MESSAGE,
            signature = "UBOI|WEIRD",
            targetCommandType = CommandType.EXPENSE,
            preferredPayee = "Milkman"
        )
        val parsed = SmsEditRuleCodec.synthesizeMinimalParsedFromRule(
            sender = "VM-UBOI",
            body = "Alert: INR 1,450.25 spent from Card ending 4321 at local dairy. UPI Ref: 512345678901 Avl bal INR 8,500",
            receivedAtMillis = 1_750_000_000_000L,
            rule = rule
        )

        assertNotNull(parsed)
        assertEquals(145_025L, parsed!!.amountPaise)
        assertEquals(SmsDirection.DEBIT, parsed.direction)
        assertEquals("4321", parsed.accountLast4)
        assertEquals("512345678901", parsed.upiRef)
        assertEquals("Milkman", parsed.merchantRaw)
    }

    @Test
    fun findBestMatch_prioritizesExactMessageRuleBeforeMerchantRule() {
        val body = "Rs. 320.00 debited from A/c XX1234 on 02-04-26 to SWIGGY Ref 112233445566"
        val msgSig = SmsEditRuleCodec.buildMessageSignature("VM-HDFCBK", body)

        val merchantRule = SmsEditRule(
            id = "mer:swiggy",
            kind = SmsEditRuleKind.MERCHANT,
            signature = "swiggy",
            targetCommandType = CommandType.EXPENSE,
            preferredCategoryName = "Food & Dining"
        )
        val messageRule = SmsEditRule(
            id = "msg:$msgSig",
            kind = SmsEditRuleKind.MESSAGE,
            signature = msgSig,
            targetCommandType = CommandType.EXPENSE,
            preferredCategoryName = "Work Lunch",
            preferredPayee = "Swiggy Office"
        )

        val best = SmsEditRuleCodec.findBestMatch(
            rules = listOf(merchantRule, messageRule),
            sender = "AD-HDFCBK",
            body = body,
            merchantRaw = "SWIGGY INSTAMART 99"
        )
        assertEquals(messageRule.id, best?.id)

        val otherSenderBest = SmsEditRuleCodec.findBestMatch(
            rules = listOf(merchantRule, messageRule),
            sender = "VM-ICICIB",
            body = "Different ICICI wording to SWIGGY",
            merchantRaw = "SWIGGY LTD"
        )
        assertEquals(merchantRule.id, otherSenderBest?.id)

        val unmatched = SmsEditRuleCodec.findBestMatch(
            rules = listOf(merchantRule),
            sender = "VM-ICICIB",
            body = "Paid to unrelated vendor",
            merchantRaw = "ZEPTO"
        )
        assertNull(unmatched)
    }

    @Test
    fun findLearnedAccountRule_matchesExactAndCrossSenderLast4AndRejectsMismatch() {
        val hdfc4821Rule = SmsEditRule(
            id = "acc:HDFCBK|4821",
            kind = SmsEditRuleKind.ACCOUNT,
            signature = SmsEditRuleCodec.buildAccountLast4Signature("VM-HDFCBK", "4821"),
            targetCommandType = CommandType.EXPENSE,
            preferredAccountId = 11L,
            preferredAccountName = "HDFC Millennia",
            sourceAccountLast4 = "4821"
        )
        val unrelatedMsgRule = SmsEditRule(
            id = "msg:HDFCBK|SWIGGY",
            kind = SmsEditRuleKind.MESSAGE,
            signature = SmsEditRuleCodec.buildMessageSignature("VM-HDFCBK", "Rs 200 debited to SWIGGY"),
            targetCommandType = CommandType.EXPENSE,
            preferredAccountId = 99L,
            preferredAccountName = "Other Account",
            sourceAccountLast4 = "9999"
        )
        val senderFallbackRule = SmsEditRule(
            id = "acc:SND|UBOI",
            kind = SmsEditRuleKind.ACCOUNT,
            signature = SmsEditRuleCodec.buildAccountSenderSignature("AD-UBOI"),
            targetCommandType = CommandType.EXPENSE,
            preferredAccountId = 22L,
            preferredAccountName = "Union Savings"
        )

        val rules = listOf(unrelatedMsgRule, hdfc4821Rule, senderFallbackRule)

        // Exact sender + last4
        val hitExact = SmsEditRuleCodec.findLearnedAccountRule(
            rules = rules,
            sender = "AD-HDFCBK",
            body = "Spent Rs 500 on card 4821",
            last4 = "4821",
            merchantRaw = "AMAZON"
        )
        assertEquals(11L, hitExact?.preferredAccountId)

        // Same 4 digits reported under different bank sender header still matches ACCOUNT rule
        val hitCrossHeader = SmsEditRuleCodec.findLearnedAccountRule(
            rules = rules,
            sender = "VK-HDFCCC",
            body = "Card ending 4821 spent Rs 850",
            last4 = "4821",
            merchantRaw = "UBER"
        )
        assertEquals(11L, hitCrossHeader?.preferredAccountId)

        // Different last4 (7777) must NOT match 4821 or 9999 rules
        val missDifferentLast4 = SmsEditRuleCodec.findLearnedAccountRule(
            rules = rules,
            sender = "VM-HDFCBK",
            body = "Rs 200 debited from 7777 to SWIGGY",
            last4 = "7777",
            merchantRaw = "SWIGGY"
        )
        assertNull(missDifferentLast4)

        // No last4 falls back to sender rule
        val hitSenderOnly = SmsEditRuleCodec.findLearnedAccountRule(
            rules = rules,
            sender = "AX-UBOI",
            body = "Rs 150 debited via UPI",
            last4 = null,
            merchantRaw = "CHAI"
        )
        assertEquals(22L, hitSenderOnly?.preferredAccountId)
    }
}
