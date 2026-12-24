package com.example.domain.util

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

object MoneyUtils {

    private fun safeAbsParts(paise: Long): Triple<Boolean, Long, Long> {
        if (paise == Long.MIN_VALUE) {
            val max = Long.MAX_VALUE
            return Triple(true, max / 100L, max % 100L)
        }
        val isNeg = paise < 0L
        val absPaise = abs(paise)
        return Triple(isNeg, absPaise / 100L, absPaise % 100L)
    }

    /**
     * Formats integer paise in INR with Indian digit grouping (e.g. 1,00,000).
     * Automatically appends decimals only when paise % 100 != 0 or [forceDecimals] is true.
     * Guards safely against [Long.MIN_VALUE].
     */
    fun formatInr(
        paise: Long,
        forceDecimals: Boolean = false,
        showPlus: Boolean = false,
        forceMinus: Boolean = false
    ): String {
        val (rawNeg, rupees, remPaise) = safeAbsParts(paise)
        val isNeg = rawNeg || forceMinus
        val nonZero = paise != 0L
        val grouped = groupIndian(rupees)
        val decPart = if (forceDecimals || remPaise != 0L) {
            ".${remPaise.toString().padStart(2, '0')}"
        } else {
            ""
        }
        val sign = when {
            isNeg && nonZero -> "-"
            showPlus && nonZero -> "+"
            else -> ""
        }
        return "${sign}₹$grouped$decPart"
    }

    fun formatExpense(paise: Long): String = formatInr(if (paise == Long.MIN_VALUE) Long.MAX_VALUE else abs(paise))

    fun formatIncome(paise: Long): String = formatInr(if (paise == Long.MIN_VALUE) Long.MAX_VALUE else abs(paise))

    fun formatRupeesPlain(paise: Long): String {
        val (_, rupees, rem) = safeAbsParts(paise)
        return if (rem == 0L) rupees.toString() else "$rupees.${rem.toString().padStart(2, '0')}"
    }

    fun groupIndian(number: Long): String {
        val str = if (number == Long.MIN_VALUE) Long.MAX_VALUE.toString() else abs(number).toString()
        if (str.length <= 3) return str
        val lastThree = str.substring(str.length - 3)
        var rest = str.substring(0, str.length - 3)
        val parts = mutableListOf<String>()
        while (rest.length > 2) {
            parts.add(0, rest.substring(rest.length - 2))
            rest = rest.substring(0, rest.length - 2)
        }
        if (rest.isNotEmpty()) parts.add(0, rest)
        return parts.joinToString(",") + "," + lastThree
    }

    private val numberWords = mapOf(
        "ek" to BigDecimal("1"), "one" to BigDecimal("1"),
        "do" to BigDecimal("2"), "two" to BigDecimal("2"),
        "teen" to BigDecimal("3"), "three" to BigDecimal("3"),
        "chaar" to BigDecimal("4"), "char" to BigDecimal("4"), "four" to BigDecimal("4"),
        "paanch" to BigDecimal("5"), "panch" to BigDecimal("5"), "five" to BigDecimal("5"),
        "chhe" to BigDecimal("6"), "che" to BigDecimal("6"), "six" to BigDecimal("6"),
        "saat" to BigDecimal("7"), "sat" to BigDecimal("7"), "seven" to BigDecimal("7"),
        "aath" to BigDecimal("8"), "ath" to BigDecimal("8"), "eight" to BigDecimal("8"),
        "nau" to BigDecimal("9"), "nine" to BigDecimal("9"),
        "das" to BigDecimal("10"), "ten" to BigDecimal("10"),
        "gyarah" to BigDecimal("11"), "barah" to BigDecimal("12"), "pandrah" to BigDecimal("15"),
        "bees" to BigDecimal("20"), "pachis" to BigDecimal("25"), "pachees" to BigDecimal("25"),
        "tees" to BigDecimal("30"), "chalis" to BigDecimal("40"), "pachas" to BigDecimal("50"),
        "saath" to BigDecimal("60"), "sattar" to BigDecimal("70"), "assi" to BigDecimal("80"), "nabbe" to BigDecimal("90"),
        "dedh" to BigDecimal("1.5"), "dhai" to BigDecimal("2.5"), "sadhe" to BigDecimal("0.5")
    )

    private val multipliers = mapOf(
        "sau" to BigDecimal("100"), "hundred" to BigDecimal("100"),
        "hazaar" to BigDecimal("1000"), "hazar" to BigDecimal("1000"), "thousand" to BigDecimal("1000"), "k" to BigDecimal("1000"),
        "lakh" to BigDecimal("100000"), "lakhs" to BigDecimal("100000"), "lac" to BigDecimal("100000"), "lacs" to BigDecimal("100000"), "l" to BigDecimal("100000"),
        "crore" to BigDecimal("10000000"), "crores" to BigDecimal("10000000"), "cr" to BigDecimal("10000000")
    )

    private val CURRENCY_WORD_REGEX = Regex("""(?i)\b(?:rupees|rupee|rupaye|rs\.?|inr)\b""")
    private val VALID_NUMBER_GROUP_REGEX = Regex("""^[+-]?(?:\d+(?:\.\d+)?|\d{1,3}(?:,\d{2})*,\d{3}(?:\.\d+)?|\d{1,3}(?:,\d{3})+(?:\.\d+)?)$""")
    private val DIRECT_AMOUNT_REGEX = Regex(
        """^([+-]?\d[\d,]*(?:\.\d+)?)\s*(k|lakh|lakhs|lac|lacs|cr|crore|crores|hazaar|hazar|thousand|sau|hundred|(?<=\d)l\b)?$""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Parses INR amounts in English or Hinglish using BigDecimal exact arithmetic and strict word boundaries:
     * "200", "5,500", "1,00,000", "20k", "1.5 lakh", "2 lac", "2L", "paanch hazaar", "dedh lakh".
     * Rejects malformed comma groupings ("1,23", "1,,2") and words containing "rs"/"inr" substrings ("cars").
     * Returns positive paise or null if invalid / <= 0 / overflow.
     */
    fun parseHinglishAmountToPaise(raw: String): Long? {
        val cleaned = raw.trim()
            .replace("₹", " ")
            .replace(CURRENCY_WORD_REGEX, " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleaned.isEmpty()) return null

        // Direct numeric with optional unit suffix (e.g. "20k", "1.5 lakh", "2L", "5,500")
        val match = DIRECT_AMOUNT_REGEX.matchEntire(cleaned)
        if (match != null) {
            val numToken = match.groupValues[1]
            if (!VALID_NUMBER_GROUP_REGEX.matches(numToken)) return null
            val base = numToken.replace(",", "").toBigDecimalOrNull() ?: return null
            if (base <= BigDecimal.ZERO) return null
            val unit = match.groupValues[2].lowercase()
            val mult = if (unit.isEmpty()) BigDecimal.ONE else (multipliers[unit] ?: BigDecimal.ONE)
            val paiseBd = base.multiply(mult).multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP)
            val paise = runCatching { paiseBd.longValueExact() }.getOrNull() ?: return null
            return if (paise > 0L) paise else null
        }

        // Word-based Hinglish amounts e.g. "paanch hazaar", "dedh lakh", "do hazaar paanch sau"
        val tokens = cleaned.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return null
        var total = BigDecimal.ZERO
        var current = BigDecimal.ZERO
        var matchedAny = false
        var i = 0
        while (i < tokens.size) {
            val t = tokens[i]
            val num = if (t.any { it.isDigit() }) {
                if (VALID_NUMBER_GROUP_REGEX.matches(t)) t.replace(",", "").toBigDecimalOrNull() else null
            } else {
                numberWords[t]
            }
            val mult = multipliers[t]
            when {
                t == "sadhe" && i + 1 < tokens.size -> {
                    val nextTok = tokens[i + 1]
                    val nextNum = numberWords[nextTok]
                        ?: if (VALID_NUMBER_GROUP_REGEX.matches(nextTok)) nextTok.replace(",", "").toBigDecimalOrNull() else null
                    if (nextNum != null) {
                        current = current.add(nextNum).add(BigDecimal("0.5"))
                        matchedAny = true
                        i++
                    } else {
                        return null
                    }
                }
                num != null -> {
                    current = current.add(num)
                    matchedAny = true
                }
                mult != null -> {
                    val base = if (current.compareTo(BigDecimal.ZERO) == 0) BigDecimal.ONE else current
                    total = total.add(base.multiply(mult))
                    current = BigDecimal.ZERO
                    matchedAny = true
                }
                else -> return null
            }
            i++
        }
        total = total.add(current)
        if (!matchedAny || total <= BigDecimal.ZERO) return null
        val paiseBd = total.multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP)
        val paise = runCatching { paiseBd.longValueExact() }.getOrNull() ?: return null
        return if (paise > 0L) paise else null
    }
}
