package com.example.domain.util

import kotlin.math.abs
import kotlin.math.roundToLong

object MoneyUtils {

    /**
     * Formats integer paise in INR with Indian digit grouping (e.g. 1,00,000).
     * Automatically appends decimals only when paise % 100 != 0 or [forceDecimals] is true.
     */
    fun formatInr(
        paise: Long,
        forceDecimals: Boolean = false,
        showPlus: Boolean = false,
        forceMinus: Boolean = false
    ): String {
        val isNeg = paise < 0 || forceMinus
        val absPaise = abs(paise)
        val rupees = absPaise / 100L
        val remPaise = absPaise % 100L
        val grouped = groupIndian(rupees)
        val decPart = if (forceDecimals || remPaise != 0L) {
            ".${remPaise.toString().padStart(2, '0')}"
        } else {
            ""
        }
        val sign = when {
            isNeg && absPaise > 0L -> "-"
            showPlus && absPaise > 0L -> "+"
            else -> ""
        }
        return "${sign}₹$grouped$decPart"
    }

    fun formatExpense(paise: Long): String = formatInr(abs(paise), forceMinus = paise > 0L)

    fun formatIncome(paise: Long): String = formatInr(abs(paise), showPlus = paise > 0L)

    fun formatRupeesPlain(paise: Long): String {
        val absPaise = abs(paise)
        val rupees = absPaise / 100L
        val rem = absPaise % 100L
        return if (rem == 0L) rupees.toString() else "$rupees.${rem.toString().padStart(2, '0')}"
    }

    fun groupIndian(number: Long): String {
        val str = abs(number).toString()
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
        "ek" to 1.0, "one" to 1.0,
        "do" to 2.0, "two" to 2.0,
        "teen" to 3.0, "three" to 3.0,
        "chaar" to 4.0, "char" to 4.0, "four" to 4.0,
        "paanch" to 5.0, "panch" to 5.0, "five" to 5.0,
        "chhe" to 6.0, "che" to 6.0, "six" to 6.0,
        "saat" to 7.0, "sat" to 7.0, "seven" to 7.0,
        "aath" to 8.0, "ath" to 8.0, "eight" to 8.0,
        "nau" to 9.0, "nine" to 9.0,
        "das" to 10.0, "ten" to 10.0,
        "gyarah" to 11.0, "barah" to 12.0, "pandrah" to 15.0,
        "bees" to 20.0, "pachis" to 25.0, "pachees" to 25.0,
        "tees" to 30.0, "chalis" to 40.0, "pachas" to 50.0,
        "saath" to 60.0, "sattar" to 70.0, "assi" to 80.0, "nabbe" to 90.0,
        "dedh" to 1.5, "dhai" to 2.5, "sadhe" to 0.5
    )

    private val multipliers = mapOf(
        "sau" to 100.0, "hundred" to 100.0,
        "hazaar" to 1_000.0, "hazar" to 1_000.0, "thousand" to 1_000.0, "k" to 1_000.0,
        "lakh" to 100_000.0, "lakhs" to 100_000.0, "lac" to 100_000.0, "lacs" to 100_000.0, "l" to 100_000.0,
        "crore" to 10_000_000.0, "crores" to 10_000_000.0, "cr" to 10_000_000.0
    )

    /**
     * Parses INR amounts in English or Hinglish:
     * "200", "5,500", "20k", "1.5 lakh", "2 lac", "paanch hazaar", "dedh lakh".
     * Returns positive paise or null if invalid / <= 0.
     */
    fun parseHinglishAmountToPaise(raw: String): Long? {
        val cleaned = raw.trim()
            .replace("₹", "")
            .replace("rupees", "", ignoreCase = true)
            .replace("rupee", "", ignoreCase = true)
            .replace("rupaye", "", ignoreCase = true)
            .replace("rs.", "", ignoreCase = true)
            .replace("rs", "", ignoreCase = true)
            .replace("inr", "", ignoreCase = true)
            .trim()
        if (cleaned.isEmpty()) return null

        // Direct numeric with optional unit suffix (e.g. "20k", "1.5 lakh", "5,500")
        val regex = Regex("""^([+-]?\d[\d,]*(?:\.\d+)?)\s*(k|lakh|lakhs|lac|lacs|l|crore|crores|cr|hazaar|hazar|thousand|sau|hundred)?$""", RegexOption.IGNORE_CASE)
        val match = regex.matchEntire(cleaned)
        if (match != null) {
            val base = match.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
            if (base <= 0.0) return null
            val unit = match.groupValues[2].lowercase()
            val mult = if (unit.isEmpty()) 1.0 else (multipliers[unit] ?: 1.0)
            val paise = (base * mult * 100.0).roundToLong()
            return if (paise > 0L) paise else null
        }

        // Word-based Hinglish amounts e.g. "paanch hazaar", "dedh lakh", "do hazaar paanch sau"
        val tokens = cleaned.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return null
        var total = 0.0
        var current = 0.0
        var matchedAny = false
        var i = 0
        while (i < tokens.size) {
            val t = tokens[i]
            val num = t.replace(",", "").toDoubleOrNull() ?: numberWords[t]
            val mult = multipliers[t]
            when {
                t == "sadhe" && i + 1 < tokens.size -> {
                    val nextNum = numberWords[tokens[i + 1]] ?: tokens[i + 1].toDoubleOrNull()
                    if (nextNum != null) {
                        current += nextNum + 0.5
                        matchedAny = true
                        i++
                    }
                }
                num != null -> {
                    current += num
                    matchedAny = true
                }
                mult != null -> {
                    val base = if (current == 0.0) 1.0 else current
                    total += base * mult
                    current = 0.0
                    matchedAny = true
                }
            }
            i++
        }
        total += current
        if (!matchedAny || total <= 0.0) return null
        val paise = (total * 100.0).roundToLong()
        return if (paise > 0L) paise else null
    }
}
