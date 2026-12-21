package com.example.rewards

import com.example.domain.sms.SmsFieldMapCodec
import kotlin.random.Random

data class BlueprintOfferData(
    val title: String,
    val frequency: String = RewardFrequency.MONTHLY,
    val customIntervalMonths: Int? = null,
    val cycleBasis: String = RewardCycleBasis.CALENDAR,
    val anchorDate: Long? = null,
    val valueInr: Long? = null,
    val notes: String = "",
    val isActive: Boolean = true
)

data class BlueprintCardData(
    val name: String,
    val type: String = RewardCardType.CREDIT,
    val last4: String? = null,
    val offers: List<BlueprintOfferData> = emptyList()
)

data class BlueprintAccountData(
    val name: String,
    val blueprintId: String? = null,
    val cards: List<BlueprintCardData> = emptyList()
)

data class DecodedRewardBlueprint(
    val version: Int = 1,
    val blueprintId: String,
    val accounts: List<BlueprintAccountData>
) {
    val totalCards: Int get() = accounts.sumOf { it.cards.size }
    val totalOffers: Int get() = accounts.sumOf { a -> a.cards.sumOf { it.offers.size } }
}

data class BlueprintExport(
    val shortId: String,
    val portableCode: String,
    val title: String,
    val accountCount: Int,
    val cardCount: Int,
    val offerCount: Int
)

/**
 * Pure-Kotlin codec for shareable Rewards infrastructure Blueprints (`XTRW1:<base64url-json>`).
 * Intentionally omits all redemptions, redeemed dates, and encrypted coupon codes.
 * Uses pure-Kotlin Base64URL + JSON parsing so JVM unit tests run without Robolectric.
 */
object RewardBlueprintCodec {

    const val PREFIX = "XTRW1:"
    private const val ID_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // unambiguous (no 0/O/1/I)
    private val B64_URL_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".toCharArray()
    private val B64_URL_REV = IntArray(128) { -1 }.apply {
        B64_URL_CHARS.forEachIndexed { idx, c -> this[c.code] = idx }
        this['+'.code] = 62
        this['/'.code] = 63
    }
    private val SHORT_ID_REGEX = Regex("^XTRW-[A-Z0-9]{4}-[A-Z0-9]{4}$", RegexOption.IGNORE_CASE)

    fun generateBlueprintId(rng: Random = Random.Default): String {
        fun chunk(): String = buildString(4) {
            repeat(4) { append(ID_ALPHABET[rng.nextInt(ID_ALPHABET.length)]) }
        }
        return "XTRW-${chunk()}-${chunk()}"
    }

    fun isShortBlueprintId(raw: String): Boolean = SHORT_ID_REGEX.matches(raw.trim())

    fun normalizeShortId(raw: String): String = raw.trim().uppercase()

    fun encodeSingleAccount(
        account: RewardAccountEntity,
        cards: List<RewardCardEntity>,
        offersByCard: Map<Long, List<RewardOfferEntity>>,
        includeLast4: Boolean = false
    ): BlueprintExport {
        val shortId = account.blueprintId?.takeIf { it.isNotBlank() } ?: generateBlueprintId()
        val accData = toAccountData(account, cards, offersByCard, shortId, includeLast4)
        val payload = DecodedRewardBlueprint(
            version = 1,
            blueprintId = shortId,
            accounts = listOf(accData)
        )
        return BlueprintExport(
            shortId = shortId,
            portableCode = encode(payload),
            title = account.name,
            accountCount = 1,
            cardCount = payload.totalCards,
            offerCount = payload.totalOffers
        )
    }

    fun encodeAllAccounts(
        accounts: List<RewardAccountEntity>,
        cards: List<RewardCardEntity>,
        offers: List<RewardOfferEntity>,
        includeLast4: Boolean = false
    ): BlueprintExport {
        val cardsByAcc = cards.groupBy { it.accountId }
        val offersByCard = offers.groupBy { it.cardId }
        val shortId = generateBlueprintId()
        val accDataList = accounts.map { acc ->
            val accId = acc.blueprintId?.takeIf { it.isNotBlank() } ?: generateBlueprintId()
            toAccountData(acc, cardsByAcc[acc.id].orEmpty(), offersByCard, accId, includeLast4)
        }
        val payload = DecodedRewardBlueprint(
            version = 1,
            blueprintId = shortId,
            accounts = accDataList
        )
        return BlueprintExport(
            shortId = shortId,
            portableCode = encode(payload),
            title = "All Rewards (${accounts.size} accounts)",
            accountCount = accDataList.size,
            cardCount = payload.totalCards,
            offerCount = payload.totalOffers
        )
    }

    private fun toAccountData(
        account: RewardAccountEntity,
        cards: List<RewardCardEntity>,
        offersByCard: Map<Long, List<RewardOfferEntity>>,
        shortId: String,
        includeLast4: Boolean
    ): BlueprintAccountData = BlueprintAccountData(
        name = account.name.trim(),
        blueprintId = shortId,
        cards = cards.map { card ->
            BlueprintCardData(
                name = card.name.trim(),
                type = if (card.type == RewardCardType.DEBIT) RewardCardType.DEBIT else RewardCardType.CREDIT,
                last4 = if (includeLast4) card.last4 else null,
                offers = offersByCard[card.id].orEmpty().map { o ->
                    BlueprintOfferData(
                        title = o.title.trim(),
                        frequency = o.frequency,
                        customIntervalMonths = if (o.frequency == RewardFrequency.CUSTOM) o.customIntervalMonths else null,
                        cycleBasis = o.cycleBasis,
                        anchorDate = o.anchorDate,
                        valueInr = o.valueInr,
                        notes = o.notes.trim(),
                        isActive = o.isActive
                    )
                }
            )
        }
    )

    fun encode(blueprint: DecodedRewardBlueprint): String {
        val json = toJson(blueprint)
        return PREFIX + base64UrlEncode(json.encodeToByteArray())
    }

    fun decode(rawInput: String): DecodedRewardBlueprint? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        val json = when {
            trimmed.startsWith("{") && trimmed.endsWith("}") -> trimmed
            else -> {
                val idx = trimmed.indexOf(PREFIX, ignoreCase = true)
                if (idx < 0) return null
                val afterPrefix = trimmed.substring(idx + PREFIX.length)
                    .takeWhile { !it.isWhitespace() }
                    .trimEnd('.', ',', ';', ')', '"')
                val bytes = base64UrlDecode(afterPrefix) ?: return null
                bytes.decodeToString()
            }
        }
        return runCatching { parseJson(json) }.getOrNull()?.takeIf { it.accounts.isNotEmpty() }
    }

    fun toJson(blueprint: DecodedRewardBlueprint): String = buildString {
        append("{\"v\":").append(blueprint.version)
        append(",\"id\":\"").append(SmsFieldMapCodec.escapeJson(blueprint.blueprintId)).append("\"")
        append(",\"accounts\":[")
        blueprint.accounts.forEachIndexed { ai, acc ->
            if (ai > 0) append(',')
            append("{\"n\":\"").append(SmsFieldMapCodec.escapeJson(acc.name)).append("\"")
            acc.blueprintId?.let {
                append(",\"bid\":\"").append(SmsFieldMapCodec.escapeJson(it)).append("\"")
            }
            append(",\"cards\":[")
            acc.cards.forEachIndexed { ci, card ->
                if (ci > 0) append(',')
                append("{\"n\":\"").append(SmsFieldMapCodec.escapeJson(card.name)).append("\"")
                append(",\"t\":\"").append(SmsFieldMapCodec.escapeJson(card.type)).append("\"")
                card.last4?.let {
                    append(",\"l4\":\"").append(SmsFieldMapCodec.escapeJson(it)).append("\"")
                }
                append(",\"offers\":[")
                card.offers.forEachIndexed { oi, o ->
                    if (oi > 0) append(',')
                    append("{\"n\":\"").append(SmsFieldMapCodec.escapeJson(o.title)).append("\"")
                    append(",\"f\":\"").append(SmsFieldMapCodec.escapeJson(o.frequency)).append("\"")
                    o.customIntervalMonths?.let { append(",\"ci\":").append(it) }
                    append(",\"cb\":\"").append(SmsFieldMapCodec.escapeJson(o.cycleBasis)).append("\"")
                    o.anchorDate?.let { append(",\"ad\":").append(it) }
                    o.valueInr?.let { append(",\"val\":").append(it) }
                    if (o.notes.isNotBlank()) {
                        append(",\"nt\":\"").append(SmsFieldMapCodec.escapeJson(o.notes)).append("\"")
                    }
                    if (!o.isActive) append(",\"on\":false")
                    append('}')
                }
                append("]}")
            }
            append("]}")
        }
        append("]}")
    }

    // Minimal recursive-descent JSON parser (pure Kotlin, zero external dependencies)
    private fun parseJson(input: String): DecodedRewardBlueprint? {
        val root = JsonCursor(input).parseValue() as? Map<*, *> ?: return null
        val version = (root["v"] as? Number)?.toInt() ?: 1
        val bpId = (root["id"] as? String)?.takeIf { it.isNotBlank() } ?: generateBlueprintId()
        val rawAccounts = root["accounts"] as? List<*> ?: return null
        val validFreqs = setOf(
            RewardFrequency.MONTHLY,
            RewardFrequency.QUARTERLY,
            RewardFrequency.HALF_YEARLY,
            RewardFrequency.YEARLY,
            RewardFrequency.CUSTOM
        )
        val accounts = rawAccounts.mapNotNull { aAny ->
            val a = aAny as? Map<*, *> ?: return@mapNotNull null
            val name = (a["n"] as? String)?.trim().orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            val bid = (a["bid"] as? String)?.takeIf { it.isNotBlank() }
            val rawCards = (a["cards"] as? List<*>).orEmpty()
            val cards = rawCards.mapNotNull { cAny ->
                val c = cAny as? Map<*, *> ?: return@mapNotNull null
                val cName = (c["n"] as? String)?.trim().orEmpty()
                if (cName.isEmpty()) return@mapNotNull null
                val cType = if ((c["t"] as? String) == RewardCardType.DEBIT) RewardCardType.DEBIT else RewardCardType.CREDIT
                val l4 = (c["l4"] as? String)?.filter { it.isDigit() }?.takeLast(4)?.takeIf { it.length == 4 }
                val rawOffers = (c["offers"] as? List<*>).orEmpty()
                val offers = rawOffers.mapNotNull { oAny ->
                    val o = oAny as? Map<*, *> ?: return@mapNotNull null
                    val oTitle = (o["n"] as? String)?.trim().orEmpty()
                    if (oTitle.isEmpty()) return@mapNotNull null
                    val freqRaw = (o["f"] as? String).orEmpty()
                    val freq = if (freqRaw in validFreqs) freqRaw else RewardFrequency.MONTHLY
                    val cbRaw = (o["cb"] as? String).orEmpty()
                    val cb = if (cbRaw == RewardCycleBasis.ANNIVERSARY) RewardCycleBasis.ANNIVERSARY else RewardCycleBasis.CALENDAR
                    BlueprintOfferData(
                        title = oTitle,
                        frequency = freq,
                        customIntervalMonths = if (freq == RewardFrequency.CUSTOM) (o["ci"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 2 else null,
                        cycleBasis = cb,
                        anchorDate = (o["ad"] as? Number)?.toLong(),
                        valueInr = (o["val"] as? Number)?.toLong()?.takeIf { it >= 0L },
                        notes = (o["nt"] as? String).orEmpty().trim(),
                        isActive = (o["on"] as? Boolean) ?: true
                    )
                }
                BlueprintCardData(name = cName, type = cType, last4 = l4, offers = offers)
            }
            BlueprintAccountData(name = name, blueprintId = bid, cards = cards)
        }
        if (accounts.isEmpty()) return null
        return DecodedRewardBlueprint(version = version, blueprintId = bpId, accounts = accounts)
    }

    private class JsonCursor(private val s: String) {
        private var i = 0

        fun parseValue(): Any? {
            skipWs()
            if (i >= s.length) return null
            return when (s[i]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> if (s.startsWith("true", i)) { i += 4; true } else null
                'f' -> if (s.startsWith("false", i)) { i += 5; false } else null
                'n' -> if (s.startsWith("null", i)) { i += 4; null } else null
                '-', in '0'..'9' -> parseNumber()
                else -> null
            }
        }

        private fun parseObject(): Map<String, Any?> {
            i++ // skip {
            val map = linkedMapOf<String, Any?>()
            skipWs()
            if (i < s.length && s[i] == '}') { i++; return map }
            while (i < s.length) {
                skipWs()
                val key = parseString() ?: break
                skipWs()
                if (i >= s.length || s[i] != ':') break
                i++
                val value = parseValue()
                map[key] = value
                skipWs()
                if (i >= s.length) break
                if (s[i] == ',') { i++; continue }
                if (s[i] == '}') { i++; break }
                break
            }
            return map
        }

        private fun parseArray(): List<Any?> {
            i++ // skip [
            val list = mutableListOf<Any?>()
            skipWs()
            if (i < s.length && s[i] == ']') { i++; return list }
            while (i < s.length) {
                list.add(parseValue())
                skipWs()
                if (i >= s.length) break
                if (s[i] == ',') { i++; continue }
                if (s[i] == ']') { i++; break }
                break
            }
            return list
        }

        private fun parseString(): String? {
            if (i >= s.length || s[i] != '"') return null
            i++
            val sb = StringBuilder()
            while (i < s.length) {
                val c = s[i++]
                if (c == '\\' && i < s.length) {
                    when (val esc = s[i++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'b' -> sb.append('\b')
                        'u' -> {
                            if (i + 4 <= s.length) {
                                val hex = s.substring(i, i + 4)
                                sb.append(hex.toInt(16).toChar())
                                i += 4
                            }
                        }
                        else -> sb.append(esc)
                    }
                } else if (c == '"') {
                    return sb.toString()
                } else {
                    sb.append(c)
                }
            }
            return null
        }

        private fun parseNumber(): Long {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && s[i].isDigit()) i++
            val raw = s.substring(start, i)
            if (i < s.length && (s[i] == '.' || s[i] == 'e' || s[i] == 'E')) {
                while (i < s.length && (s[i].isDigit() || s[i] == '.' || s[i] == 'e' || s[i] == 'E' || s[i] == '+' || s[i] == '-')) i++
            }
            return raw.toLongOrNull() ?: 0L
        }

        private fun skipWs() {
            while (i < s.length && s[i].isWhitespace()) i++
        }
    }

    private fun base64UrlEncode(data: ByteArray): String {
        val out = StringBuilder((data.size * 4 + 2) / 3)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val b1 = if (i + 1 < data.size) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (i + 2 < data.size) data[i + 2].toInt() and 0xFF else 0
            out.append(B64_URL_CHARS[b0 ushr 2])
            out.append(B64_URL_CHARS[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            if (i + 1 < data.size) out.append(B64_URL_CHARS[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
            if (i + 2 < data.size) out.append(B64_URL_CHARS[b2 and 0x3F])
            i += 3
        }
        return out.toString()
    }

    private fun base64UrlDecode(text: String): ByteArray? {
        val clean = text.trimEnd('=')
        if (clean.isEmpty()) return null
        val out = ByteArray((clean.length * 3) / 4)
        var outIdx = 0
        var i = 0
        while (i < clean.length) {
            val c0 = clean[i].code.takeIf { it < 128 }?.let { B64_URL_REV[it] } ?: -1
            val c1 = if (i + 1 < clean.length) clean[i + 1].code.takeIf { it < 128 }?.let { B64_URL_REV[it] } ?: -1 else -1
            if (c0 < 0 || c1 < 0) return null
            out[outIdx++] = ((c0 shl 2) or (c1 ushr 4)).toByte()
            if (i + 2 < clean.length) {
                val c2 = clean[i + 2].code.takeIf { it < 128 }?.let { B64_URL_REV[it] } ?: -1
                if (c2 < 0) return null
                out[outIdx++] = (((c1 and 0x0F) shl 4) or (c2 ushr 2)).toByte()
                if (i + 3 < clean.length) {
                    val c3 = clean[i + 3].code.takeIf { it < 128 }?.let { B64_URL_REV[it] } ?: -1
                    if (c3 < 0) return null
                    out[outIdx++] = (((c2 and 0x03) shl 6) or c3).toByte()
                }
            }
            i += 4
        }
        return out.copyOf(outIdx)
    }
}
