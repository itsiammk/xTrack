package com.example.ai

import android.util.Log
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryKind
import com.example.data.local.SmsPaymentMode
import com.example.data.prefs.AiModelTier
import com.example.data.prefs.PreferencesRepository
import com.example.domain.sms.MerchantNormalizer
import com.example.domain.sms.ParsedSmsData
import com.example.domain.sms.SmsDirection
import com.example.domain.sms.SmsFilterDecision
import com.example.domain.sms.SmsMessageFilter
import com.example.domain.sms.SmsParseSource
import com.example.domain.sms.SmsPiiScrubber
import com.example.domain.sms.SmsRegexEngine
import com.example.domain.util.DateUtils
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

data class SmsAiFallbackResult(
    val parsed: ParsedSmsData,
    val suggestedCategoryName: String?,
    val isCategoryGuess: Boolean,
    val isLikelyPerson: Boolean,
    val geminiConfidence: Int,
    val rawDateTimeSnippet: String?
)

/**
 * Abstraction over Layer B Gemini SMS parsing & category suggestion so domain logic stays testable.
 */
interface SmsAiParser {
    suspend fun parseUnmatchedSms(
        sender: String,
        body: String,
        receivedAtMillis: Long,
        categories: List<CategoryEntity>
    ): SmsAiFallbackResult?

    suspend fun suggestCategoryForMerchant(
        merchantName: String,
        direction: String,
        categories: List<CategoryEntity>
    ): Pair<String?, Boolean>
}

private const val SMS_AI_TAG = "SmsGeminiFallback"

/**
 * Layer B Gemini fallback for bank/UPI SMS that no regex template matched.
 * PRIVACY: Only invoked AFTER [SmsMessageFilter] keeps the message (never called for OTPs,
 * promos, logins, or balance-only alerts).
 */
class SmsGeminiFallbackParser(
    private val prefs: PreferencesRepository
) : SmsAiParser {

    private val systemText = """
You parse a single Indian bank/UPI/card SMS (INR) when local regex templates didn't match.
Return ONLY strict JSON matching the schema. Never invent numbers not present in the SMS.
RULES:
1. Extract amount (positive INR number), direction ("DEBIT" or "CREDIT"), account_last4 (4 digits or null), merchant (shop/person/payee name cleanly, no UTR/ref codes), date_time_text (exact date/time snippet copied from SMS or null), upi_ref (exact reference/UTR number or null), mode ("UPI", "CARD", "NEFT", "IMPS", "ATM", "BANK", or "OTHER"), available_balance (INR number or null).
2. Pick suggested_category ONLY from CONTEXT.categories matching direction (EXPENSE for DEBIT, INCOME for CREDIT), or null.
3. Set is_category_guess = true unless the merchant clearly determines the category (e.g. Swiggy -> Food & Dining).
4. Set is_likely_person = true only if payee is an individual person's name/personal UPI rather than a business/shop/brand.
5. Set confidence (0..100): high (80-95) when amount, direction, and payee are explicit; lower (<75) when ambiguous.
6. Set is_atm_withdrawal / is_credit_card_bill / is_self_transfer / is_refund booleans accurately.
${PromptSanitizer.UNTRUSTED_DATA_RULE}
    """.trimIndent()

    private val schema = Schema.obj(
        properties = mapOf(
            "is_financial_txn" to Schema.boolean(description = "True if this is an actual completed debit/credit/transfer"),
            "amount" to Schema.double(description = "Positive INR amount", nullable = true),
            "direction" to Schema.enumeration(listOf("DEBIT", "CREDIT"), description = "DEBIT or CREDIT", nullable = true),
            "account_last4" to Schema.string(description = "4 digits of card/account", nullable = true),
            "merchant" to Schema.string(description = "Merchant, shop, or person name", nullable = true),
            "date_time_text" to Schema.string(description = "Exact date/time snippet copied verbatim from SMS", nullable = true),
            "upi_ref" to Schema.string(description = "UPI reference / UTR number", nullable = true),
            "mode" to Schema.enumeration(
                listOf(SmsPaymentMode.UPI, SmsPaymentMode.CARD, SmsPaymentMode.NEFT, SmsPaymentMode.IMPS, SmsPaymentMode.ATM, SmsPaymentMode.BANK, SmsPaymentMode.OTHER),
                description = "Payment mode"
            ),
            "available_balance" to Schema.double(description = "Available balance INR if mentioned", nullable = true),
            "suggested_category" to Schema.string(description = "Category name from CONTEXT.categories", nullable = true),
            "is_category_guess" to Schema.boolean(description = "True if category is uncertain"),
            "is_likely_person" to Schema.boolean(description = "True if payment is to/from an individual person"),
            "confidence" to Schema.integer(description = "Confidence score 0..100"),
            "is_atm_withdrawal" to Schema.boolean(description = "True if ATM cash withdrawal"),
            "is_credit_card_bill" to Schema.boolean(description = "True if credit card bill payment"),
            "is_self_transfer" to Schema.boolean(description = "True if transfer between user's own accounts"),
            "is_refund" to Schema.boolean(description = "True if refund or reversal credit")
        ),
        optionalProperties = listOf(
            "amount", "direction", "account_last4", "merchant", "date_time_text",
            "upi_ref", "available_balance", "suggested_category"
        )
    )

    private val categorySchema = Schema.obj(
        properties = mapOf(
            "suggested_category" to Schema.string(description = "Matching category from list", nullable = true),
            "is_guess" to Schema.boolean(description = "True if uncertain"),
            "is_likely_person" to Schema.boolean(description = "True if payee sounds like a person")
        ),
        optionalProperties = listOf("suggested_category")
    )

    private val restSchemaJson: JSONObject by lazy { buildRestSchemaJson() }
    private val restCatSchemaJson: JSONObject by lazy { buildRestCategorySchemaJson() }
    private val modelCache = ConcurrentHashMap<String, GenerativeModel>()

    private fun getModel(spec: ModelAttemptSpec): GenerativeModel {
        val levelKey = spec.restThinkingLevel ?: "NONE"
        return modelCache.getOrPut("SMS|${spec.modelName}|$levelKey") {
            Firebase.ai.generativeModel(
                modelName = spec.modelName,
                generationConfig = generationConfig {
                    temperature = 0f
                    responseMimeType = "application/json"
                    responseSchema = schema
                    maxOutputTokens = 1024
                    spec.thinkingLevel?.let { thinkingConfig = thinkingConfig { thinkingLevel = it } }
                },
                systemInstruction = content { text(systemText) }
            )
        }
    }

    private fun getCategoryModel(spec: ModelAttemptSpec): GenerativeModel {
        val levelKey = spec.restThinkingLevel ?: "NONE"
        return modelCache.getOrPut("CAT|${spec.modelName}|$levelKey") {
            Firebase.ai.generativeModel(
                modelName = spec.modelName,
                generationConfig = generationConfig {
                    temperature = 0f
                    responseMimeType = "application/json"
                    responseSchema = categorySchema
                    maxOutputTokens = 256
                    spec.thinkingLevel?.let { thinkingConfig = thinkingConfig { thinkingLevel = it } }
                }
            )
        }
    }

    override suspend fun parseUnmatchedSms(
        sender: String,
        body: String,
        receivedAtMillis: Long,
        categories: List<CategoryEntity>
    ): SmsAiFallbackResult? {
        // Hard safety guard: never let an OTP text hit Gemini even if caller forgot to filter
        if (SmsMessageFilter.evaluate(sender, body, emptyList(), receivedAtMillis) is SmsFilterDecision.Ignore) return null

        // Redact PII locally (balances, account digits, UTR/ref, phone numbers, VPAs) before calling Gemini
        val scrubbed = SmsPiiScrubber.redact(body)
        val catJson = JSONArray().apply {
            categories.forEach { c ->
                put(JSONObject().put("name", c.name).put("kind", c.kind))
            }
        }
        val contextObj = JSONObject().put("categories", catJson).toString()
        val prompt = buildString {
            appendLine(PromptSanitizer.wrapBlock("context_json", contextObj))
            appendLine(PromptSanitizer.wrapBlock("message", "Sender: $sender\nSMS: ${scrubbed.redactedText}"))
        }

        val jsonReply = executeStructuredPrompt(prompt, restSchemaJson) { spec -> getModel(spec) }
            ?: return null

        return runCatching {
            val obj = JSONObject(jsonReply)
            if (!obj.optBoolean("is_financial_txn", false)) return@runCatching null
            val amtDouble = obj.optDouble("amount", -1.0)
            if (amtDouble <= 0.0) return@runCatching null
            val amountPaise = Math.round(amtDouble * 100.0).takeIf { it > 0L } ?: return@runCatching null
            val dir = obj.optString("direction", "").uppercase().let {
                if (it == SmsDirection.CREDIT) SmsDirection.CREDIT else SmsDirection.DEBIT
            }
            val rawLast4 = scrubbed.restore(obj.optString("account_last4", "").takeIf { it.isNotBlank() && it != "null" })
            val last4 = rawLast4
                ?.filter { it.isDigit() }
                ?.takeLast(4)
                ?.takeIf { it.length == 4 }
            val merchant = scrubbed.restore(obj.optString("merchant", "").takeIf { it.isNotBlank() && it != "null" })
                ?.takeIf { it.isNotBlank() && !it.startsWith("<") }
            val rawDateSnippet = scrubbed.restore(obj.optString("date_time_text", "").takeIf { it.isNotBlank() && it != "null" })
            val upiRef = scrubbed.restore(obj.optString("upi_ref", "").takeIf { it.isNotBlank() && it != "null" })
                ?.takeIf { it.isNotBlank() && !it.startsWith("<") }
            val mode = obj.optString("mode", SmsPaymentMode.OTHER)
                .ifBlank { SmsPaymentMode.OTHER }
            val availBalPaise = if (obj.has("available_balance") && !obj.isNull("available_balance")) {
                val bal = obj.optDouble("available_balance", -1.0)
                if (bal >= 0.0) Math.round(bal * 100.0) else null
            } else {
                // Recover balance locally if scrubber replaced it with <BAL_AMT>
                scrubbed.replacements["<BAL_AMT>"]?.let { SmsRegexEngine.parseInrAmountToPaise(it) }
            }

            val parsedTs = SmsRegexEngine.parseSmsDateTimeMillis(rawDateSnippet, receivedAtMillis)
            val parsed = ParsedSmsData(
                amountPaise = amountPaise,
                direction = dir,
                accountLast4 = last4,
                merchantRaw = merchant,
                dateEpochDay = DateUtils.epochDayFromMillis(parsedTs),
                timestampMillis = parsedTs,
                upiRef = upiRef,
                mode = mode,
                availableBalancePaise = availBalPaise,
                bankHint = SmsMessageFilter.inferBankDisplayName(sender, body),
                templateId = null,
                templateLabel = "Gemini AI",
                templateQualityScore = 40,
                isRefundOrReversal = obj.optBoolean("is_refund", false),
                isAtmWithdrawal = obj.optBoolean("is_atm_withdrawal", false),
                isSelfTransferHint = obj.optBoolean("is_self_transfer", false),
                isCreditCardBillHint = obj.optBoolean("is_credit_card_bill", false),
                parseSource = SmsParseSource.GEMINI
            )
            SmsAiFallbackResult(
                parsed = parsed,
                suggestedCategoryName = obj.optString("suggested_category", "").takeIf { it.isNotBlank() && it != "null" },
                isCategoryGuess = obj.optBoolean("is_category_guess", true),
                isLikelyPerson = obj.optBoolean("is_likely_person", false) ||
                    MerchantNormalizer.isLikelyPersonName(merchant, mode, body),
                geminiConfidence = obj.optInt("confidence", 72).coerceIn(0, 100),
                rawDateTimeSnippet = rawDateSnippet
            )
        }.onFailure { e ->
            Log.w(SMS_AI_TAG, "Failed decoding SMS Gemini JSON", e)
        }.getOrNull()
    }

    override suspend fun suggestCategoryForMerchant(
        merchantName: String,
        direction: String,
        categories: List<CategoryEntity>
    ): Pair<String?, Boolean> {
        val kind = if (direction == SmsDirection.CREDIT) CategoryKind.INCOME else CategoryKind.EXPENSE
        val choices = categories.filter { it.kind == kind }.map { it.name }
        if (choices.isEmpty()) return null to true
        val prompt = """
Merchant/payee: "${PromptSanitizer.sanitizeText(merchantName, 80)}"
Direction: $direction
Allowed categories: ${choices.joinToString(", ")}
Pick the single best category from Allowed categories.
        """.trimIndent()

        val reply = executeStructuredPrompt(prompt, restCatSchemaJson) { spec -> getCategoryModel(spec) }
            ?: return null to true
        return runCatching {
            val obj = JSONObject(reply)
            val cat = obj.optString("suggested_category", "").takeIf { it.isNotBlank() && it != "null" }
            val isGuess = obj.optBoolean("is_guess", true)
            cat to isGuess
        }.getOrDefault(null to true)
    }

    private suspend fun executeStructuredPrompt(
        prompt: String,
        restSchema: JSONObject,
        modelFactory: (ModelAttemptSpec) -> GenerativeModel
    ): String? {
        val currentPrefs = runCatching { prefs.getCurrent() }.getOrNull()
        if (currentPrefs?.offlineOnlyMode == true) return null
        if (currentPrefs?.offlineOnlyMode == true) return null
        val tier = currentPrefs?.aiModelTier ?: AiModelTier.AUTO_FAST
        val chain = AiModelRouter.buildAttemptChain(
            tier = tier,
            customModelId = currentPrefs?.customAiModelId.orEmpty(),
            task = AiTaskKind.COMMAND_PARSE
        )
        val customKey = prefs.getCustomGeminiApiKey().trim()

        if (customKey.isNotEmpty()) {
            for (spec in chain) {
                val res = runCatching {
                    withTimeout(spec.timeoutMs) {
                        AiRestTransport.postGenerateContent(
                            apiKey = customKey,
                            modelName = spec.modelName,
                            thinkingLevel = spec.restThinkingLevel,
                            temperature = 0.0,
                            systemText = systemText,
                            promptText = prompt,
                            bitmap = null,
                            restSchema = restSchema,
                            timeoutMs = spec.timeoutMs.toInt()
                        )
                    }
                }.getOrNull()
                if (!res.isNullOrBlank()) return res
            }
            return null
        }

        val input = content { text(prompt) }
        for ((idx, spec) in chain.withIndex()) {
            val attempt = runCatching {
                withTimeout(spec.timeoutMs) {
                    modelFactory(spec).generateContent(input).text
                }
            }
            val text = attempt.getOrNull()
            if (!text.isNullOrBlank()) return text
            val errMsg = attempt.exceptionOrNull()?.message.orEmpty()
            if (("429" in errMsg || "quota" in errMsg.lowercase() || "rate" in errMsg.lowercase()) && idx < chain.lastIndex) {
                delay(700L * (idx + 1))
            }
        }
        return null
    }

    private fun buildRestSchemaJson(): JSONObject {
        fun str(nullable: Boolean = true) = JSONObject().put("type", "STRING").apply { if (nullable) put("nullable", true) }
        fun num(nullable: Boolean = true) = JSONObject().put("type", "NUMBER").apply { if (nullable) put("nullable", true) }
        fun bool() = JSONObject().put("type", "BOOLEAN")
        return JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("is_financial_txn", bool())
                put("amount", num(true))
                put("direction", JSONObject().put("type", "STRING").put("enum", JSONArray(listOf("DEBIT", "CREDIT"))).put("nullable", true))
                put("account_last4", str(true))
                put("merchant", str(true))
                put("date_time_text", str(true))
                put("upi_ref", str(true))
                put("mode", JSONObject().put("type", "STRING").put("enum", JSONArray(listOf(SmsPaymentMode.UPI, SmsPaymentMode.CARD, SmsPaymentMode.NEFT, SmsPaymentMode.IMPS, SmsPaymentMode.ATM, SmsPaymentMode.BANK, SmsPaymentMode.OTHER))))
                put("available_balance", num(true))
                put("suggested_category", str(true))
                put("is_category_guess", bool())
                put("is_likely_person", bool())
                put("confidence", JSONObject().put("type", "INTEGER"))
                put("is_atm_withdrawal", bool())
                put("is_credit_card_bill", bool())
                put("is_self_transfer", bool())
                put("is_refund", bool())
            })
            put("required", JSONArray(listOf("is_financial_txn", "mode", "is_category_guess", "is_likely_person", "confidence", "is_atm_withdrawal", "is_credit_card_bill", "is_self_transfer", "is_refund")))
        }
    }

    private fun buildRestCategorySchemaJson(): JSONObject = JSONObject().apply {
        put("type", "OBJECT")
        put("properties", JSONObject().apply {
            put("suggested_category", JSONObject().put("type", "STRING").put("nullable", true))
            put("is_guess", JSONObject().put("type", "BOOLEAN"))
            put("is_likely_person", JSONObject().put("type", "BOOLEAN"))
        })
        put("required", JSONArray(listOf("is_guess", "is_likely_person")))
    }
}
