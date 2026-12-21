package com.example.domain.sms

import com.example.data.local.ParseTemplateEntity
import com.example.data.local.TemplateCreator

/**
 * Generates a verified positional-group [ParseTemplateEntity] from a Gemini fallback parse,
 * so future bank/UPI messages with the same SMS layout are handled 100% locally offline.
 */
object RegexTemplateSynthesizer {

    private data class CapturedSpan(
        val start: Int,
        val end: Int,
        val fieldKey: String,
        val pattern: String
    )

    fun synthesize(
        sender: String,
        body: String,
        receivedAtMillis: Long,
        parsed: ParsedSmsData,
        rawDateTimeSnippet: String? = null
    ): ParseTemplateEntity? {
        val cleanBody = body.trim()
        if (cleanBody.length < 15) return null

        val spans = mutableListOf<CapturedSpan>()

        fun overlaps(start: Int, end: Int): Boolean =
            spans.any { s -> start < s.end && end > s.start }

        // 1. Locate amount in body matching parsed.amountPaise — prefer currency-prefixed match (never Avl Bal)
        val amtCandidateRegex = Regex("(Rs\\.?|INR|₹)?\\s*([\\d,]+(?:\\.\\d{1,2})?)", RegexOption.IGNORE_CASE)
        val amtMatches = amtCandidateRegex.findAll(cleanBody).filter { m ->
            val v = SmsRegexEngine.parseInrAmountToPaise(m.groupValues[2])
            val startCtx = cleanBody.substring((m.range.first - 16).coerceAtLeast(0), m.range.first).lowercase()
            val looksLikeBalance = "bal" in startCtx || "lmt" in startCtx || "limit" in startCtx
            v == parsed.amountPaise && !looksLikeBalance
        }.toList()
        val amtMatch = amtMatches.firstOrNull { it.groupValues[1].isNotBlank() }
            ?: amtMatches.firstOrNull()
            ?: return null

        val amtNumGroup = amtMatch.groups[2] ?: return null
        spans.add(
            CapturedSpan(
                start = amtNumGroup.range.first,
                end = amtNumGroup.range.last + 1,
                fieldKey = "amount",
                pattern = "([\\d,]+(?:\\.\\d{1,2})?)"
            )
        )

        // 2. Locate direction keyword if present
        val dirRegex = Regex("\\b(debited|credited|spent|paid|sent|received|withdrawn)\\b", RegexOption.IGNORE_CASE)
        val dirMatch = dirRegex.findAll(cleanBody).firstOrNull { !overlaps(it.range.first, it.range.last + 1) }
        if (dirMatch != null) {
            spans.add(
                CapturedSpan(
                    start = dirMatch.range.first,
                    end = dirMatch.range.last + 1,
                    fieldKey = "direction",
                    pattern = "(debited|credited|spent|paid|sent|received|withdrawn)"
                )
            )
        }

        // 3. Locate account last 4 digits
        if (!parsed.accountLast4.isNullOrBlank()) {
            val accRegex = Regex("[Xx*]*(" + Regex.escape(parsed.accountLast4) + ")\\b")
            val m = accRegex.findAll(cleanBody).firstOrNull { !overlaps(it.range.first, it.range.last + 1) }
            val g = m?.groups?.get(1)
            if (g != null) {
                spans.add(
                    CapturedSpan(
                        start = g.range.first,
                        end = g.range.last + 1,
                        fieldKey = "accountLast4",
                        pattern = "(\\d{4})"
                    )
                )
            }
        }

        // 4. Locate UPI Ref if present
        if (!parsed.upiRef.isNullOrBlank() && parsed.upiRef.length >= 6) {
            val refRegex = Regex("\\b" + Regex.escape(parsed.upiRef) + "\\b")
            val m = refRegex.findAll(cleanBody).firstOrNull { !overlaps(it.range.first, it.range.last + 1) }
            if (m != null) {
                spans.add(
                    CapturedSpan(
                        start = m.range.first,
                        end = m.range.last + 1,
                        fieldKey = "upiRef",
                        pattern = "([A-Za-z0-9]{6,22})"
                    )
                )
            }
        }

        // 5. Locate date-time snippet if present
        val dateRegex = Regex(
            "(?:[0-9]{4}-[0-9]{2}-[0-9]{2}(?:[:\\s][0-9]{2}:[0-9]{2}:[0-9]{2})?|[0-9]{1,2}[/-][0-9A-Za-z]{2,3}[/-][0-9]{2,4}|[0-9]{1,2}[A-Za-z]{3}[0-9]{2,4})"
        )
        val rawDateCandidate = rawDateTimeSnippet?.trim()?.takeIf { it.length >= 5 }
        val dateMatch = if (rawDateCandidate != null) {
            Regex(Regex.escape(rawDateCandidate)).find(cleanBody)
                ?.takeUnless { overlaps(it.range.first, it.range.last + 1) }
        } else {
            dateRegex.findAll(cleanBody).firstOrNull { !overlaps(it.range.first, it.range.last + 1) }
        }
        if (dateMatch != null) {
            spans.add(
                CapturedSpan(
                    start = dateMatch.range.first,
                    end = dateMatch.range.last + 1,
                    fieldKey = "dateTime",
                    pattern = "([0-9A-Za-z:/-]{6,22})"
                )
            )
        }

        // 6. Locate merchant if unambiguous (>= 3 chars)
        val cleanMerchant = parsed.merchantRaw?.trim()?.takeIf { it.length >= 3 }
        if (cleanMerchant != null) {
            val merchMatch = Regex(Regex.escape(cleanMerchant), RegexOption.IGNORE_CASE)
                .findAll(cleanBody)
                .firstOrNull { !overlaps(it.range.first, it.range.last + 1) }
            if (merchMatch != null) {
                spans.add(
                    CapturedSpan(
                        start = merchMatch.range.first,
                        end = merchMatch.range.last + 1,
                        fieldKey = "merchant",
                        pattern = "([A-Za-z0-9 .@&*_-]{2,45}?)"
                    )
                )
            }
        }

        // Trim trailing variable text (e.g. balance / security callout) right after the last captured field
        val sorted = spans.sortedBy { it.start }
        if (sorted.isEmpty()) return null
        val maxSpanEnd = sorted.last().end
        // Keep up to 16 chars of static context after last span so lazy merchant capture terminates cleanly
        val tailLimit = (maxSpanEnd + 16).coerceAtMost(cleanBody.length)
        val activeSliceEnd = findNaturalBoundary(cleanBody, maxSpanEnd, tailLimit)

        val fieldMap = linkedMapOf<String, String>()
        val regexSb = StringBuilder("(?is)")
        var cursor = 0
        var groupIndex = 1

        for (span in sorted) {
            if (span.start > cursor) {
                regexSb.append(escapeStaticLiteral(cleanBody.substring(cursor, span.start)))
            }
            regexSb.append(span.pattern)
            fieldMap[span.fieldKey] = groupIndex.toString()
            groupIndex++
            cursor = span.end
        }
        if (activeSliceEnd > cursor) {
            regexSb.append(escapeStaticLiteral(cleanBody.substring(cursor, activeSliceEnd)))
        }

        val regexPattern = regexSb.toString()
        if (!SmsRegexEngine.isSafeRegexPattern(regexPattern)) return null

        val senderCore = SmsMessageFilter.extractSenderCore(sender)
        val bank = parsed.bankHint ?: SmsMessageFilter.inferBankDisplayName(sender, cleanBody) ?: senderCore
        fieldMap["fixedDirection"] = parsed.direction
        if (parsed.mode != "OTHER") fieldMap["fixedMode"] = parsed.mode
        fieldMap["bank"] = bank
        fieldMap["quality"] = "42"
        fieldMap["label"] = "Learned: $bank"

        val candidate = ParseTemplateEntity(
            senderPattern = senderCore.ifBlank { sender.trim().uppercase() },
            regex = regexPattern,
            fieldMap = SmsFieldMapCodec.encode(fieldMap),
            createdBy = TemplateCreator.GEMINI,
            version = 1,
            isEnabled = true,
            templateKey = "gemini:${senderCore.lowercase()}:${regexPattern.hashCode().toUInt().toString(16)}"
        )

        // Strict verification gate: generated regex MUST compile safely and reproduce amount, direction,
        // and any captured accountLast4 / upiRef.
        val reParsed = SmsRegexEngine.tryMatchTemplate(sender, cleanBody, receivedAtMillis, candidate)
            ?: return null
        if (reParsed.amountPaise != parsed.amountPaise || reParsed.direction != parsed.direction) {
            return null
        }
        if (!parsed.accountLast4.isNullOrBlank() && "accountLast4" in fieldMap && reParsed.accountLast4 != parsed.accountLast4) {
            return null
        }
        if (!parsed.upiRef.isNullOrBlank() && "upiRef" in fieldMap && reParsed.upiRef != parsed.upiRef) {
            return null
        }
        return candidate
    }

    private fun findNaturalBoundary(text: String, from: Int, maxEnd: Int): Int {
        if (from >= text.length) return text.length
        for (i in from until maxEnd) {
            val ch = text[i]
            if (ch == '.' || ch == '\n' || ch == ';') {
                return i + 1
            }
        }
        return maxEnd
    }

    private fun escapeStaticLiteral(segment: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < segment.length) {
            val ch = segment[i]
            if (ch.isWhitespace()) {
                while (i < segment.length && segment[i].isWhitespace()) i++
                sb.append("\\s+")
                continue
            }
            if (ch == 'X' || ch == 'x' || ch == '*') {
                val runStart = i
                while (i < segment.length && (segment[i] == 'X' || segment[i] == 'x' || segment[i] == '*')) i++
                if (i - runStart >= 2) {
                    sb.append("[Xx*]+")
                } else {
                    sb.append(Regex.escape(segment.substring(runStart, i)))
                }
                continue
            }
            // Replace volatile 4+ digit numbers inside surrounding text (like old card/bal/ref/date digits)
            if (ch.isDigit()) {
                val runStart = i
                while (i < segment.length && segment[i].isDigit()) i++
                val len = i - runStart
                if (len >= 6) {
                    sb.append("[A-Za-z0-9]+")
                } else if (len >= 3) {
                    sb.append("\\d{1,5}")
                } else {
                    sb.append("\\d{1,2}")
                }
                continue
            }
            sb.append(Regex.escape(ch.toString()))
            i++
        }
        return sb.toString()
    }
}
