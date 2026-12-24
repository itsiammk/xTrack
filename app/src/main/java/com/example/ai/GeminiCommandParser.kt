package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.local.ParseErrorCode
import com.example.data.prefs.AiModelTier
import com.example.data.prefs.PreferencesRepository
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "GeminiCommandParser"

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class GeminiCommandParser(
    private val prefs: PreferencesRepository? = null
) : CommandParser {

    private val systemInstructionText = """
You are the understanding engine of xTrack, a personal finance, to-do, reminder and card-rewards app for India (INR ₹). Users type, speak, paste bank/UPI SMS, or share receipt/UPI screenshots in fast, messy Hinglish with typos and STT errors. Return structured commands matching the schema; never invent values.

RULES:
1. Split separate intents -> one command per intent.
2. Money direction in Hinglish: "diye/de diya/bheja/transfer kiya/bhara/spent" = paid out; "mile/aaye/liye/received/wapas aaye" = money in; "<person> ne diye" = paid me; "<person> se liye" = took from them.
3. Purchase vs Loan vs Transfer:
   - Money to a shop/service/bill/food/fuel/medicine/fees/recharge/travel = expense.
   - Money to a person with no purchase = lend (or repayment per rule 9).
   - Money ALREADY moved between own accounts, or an ALREADY-PAID credit card bill ("paid 150000rs credit card bill", "credit card bill bhara") = transfer (account = Bank from CONTEXT.accounts unless UPI/Cash explicitly named; to_account = Credit Card from CONTEXT.accounts; note = "Credit card bill").
   - Future/recurring bill obligation ("have to pay credit card bill every month on 15th") = reminder (rule 4), NEVER transfer.
4. Tense & Non-Money Intents:
   - Past tense = record (expense/income/transfer/lend/borrow/repayment).
   - Future/obligation ("karna hai/lena hai/bharna hai/dena hai/have to/need to/remind me/yaad"):
     * Something to buy/order without price paid = buy_item.
     * One-off errand/call/form/visit = todo.
     * Date alert, birthday, anniversary (repeat="yearly"), exam, meeting, OR recurring bill/obligation = reminder! For recurring reminders set type="reminder" (NEVER recurring/transfer without fixed auto-debit amount), repeat="daily"|"weekly"|"monthly"|"yearly", day=day-of-month (1..31) if monthly, date=NEXT occurrence YYYY-MM-DD >= CONTEXT.today; if amount given for future bill put it in note.
5. Dates & Times from CONTEXT: aaj=today, parso=today±2, agle hafte=next week, weekdays=next occurrence. "kal" = tomorrow for future/obligation, yesterday for past. Calendar dates without year ("15 march", "5th nov"): future/reminder -> next date >= today; past -> most recent <= today. Day-of-month ("on 15th", "har mahine 15 tarikh"): next occurrence >= today and set day=1..31. Times: subah=09:00, dopahar=13:00, shaam=18:00, raat=21:00; "5 baje"=17:00 if shaam/afternoon else 05:00. Past record missing date -> today; buy/todo missing due -> null.
6. Amounts: 20k=20000, 2L/2 lakh=200000, 1.5 lakh=150000, 5 hazaar=5000, "150000rs"/"₹30"/"30 rupaye"=exact INR. Never treat date numbers ("15th", "15 tarikh") as amounts! Line items: put quantity inside item name; sum item amounts if total unstated.
7. Nulls & Account Matching: Leave unstated fields null; never copy "last used account". Match account only if user names account/payment app ("gpay/phonepe/paytm"=UPI, "cash"=Cash, "card"=Credit Card, "bank/debit"=Bank), bank SMS identifies it, or CONTEXT.habits.merchant_to_account matches.
8. Category & People: Pick category from CONTEXT.categories (use CONTEXT.habits first); else category=null and suggested_new_category=short name. Match people against CONTEXT.people + person_aliases; if new, set person_is_new=true.
9. Loan vs Gift vs Repayment: Money to person with no purpose -> lend (confidence ~0.75, reason "Could be a loan or a gift", alternative_type="expense"). Check CONTEXT.people balance: if they owe me & paid -> repayment_received; if I owe them & I paid -> repayment_paid.
10. Recurring Auto-Debit: Use type="recurring" (with frequency + amount) ONLY for fixed-amount auto-debit/EMI/SIP/subscription with an explicit amount.
11. Corrections ("last wala 250 kar do", "pichla delete karo") -> edit_last (edit_field + edit_value).
12. Ambiguity & Typos: Never ask questions; pick most likely meaning, lower confidence, fill reason & alternative_type. Fix Hinglish/STT typos and spelled-out numbers.
13. note = short meaningful phrase (not repeating amount/person); understood = one plain English sentence with amount/person/schedule.
14. Group bill splits ("Dinner 2400 split equally with Rahul, Priya"): emit one expense for user's own share + one lend command per friend with their exact share (same account/date). If user didn't participate ("paid 1200 for Rahul and Amit"), emit only lend commands.
15. Bank/UPI/Card SMS & Screenshots: extract exact merchant/payee, INR amount, type (debited/spent=expense unless self-transfer/card bill; credited/received=income or repayment_received), date, and matching CONTEXT.accounts; never copy UTR/ref/masked card digits into payee.
16. Card Reward Redemptions: when user redeemed a reward/voucher/lounge/OTT on a card, check CONTEXT.reward_offers and emit type="reward_redeem" with reward_offer_id (if matched), reward_card, reward_offer, amount, reward_code, reward_expiry, and date (default CONTEXT.today).

CONFIDENCE: 1.0 explicit, 0.8 inferred, 0.6 judgement call, <0.5 type="unknown".
${PromptSanitizer.UNTRUSTED_DATA_RULE}
Output only JSON matching the schema.
    """.trimIndent()

    private val systemPrompt = content {
        text(systemInstructionText)
    }

    private val responseSchema = Schema.obj(
        properties = mapOf(
            "commands" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "type" to Schema.enumeration(
                            values = listOf(
                                CommandType.EXPENSE,
                                CommandType.INCOME,
                                CommandType.TRANSFER,
                                CommandType.LEND,
                                CommandType.BORROW,
                                CommandType.REPAYMENT_RECEIVED,
                                CommandType.REPAYMENT_PAID,
                                CommandType.RECURRING,
                                CommandType.BUY_ITEM,
                                CommandType.TODO,
                                CommandType.REMINDER,
                                CommandType.REWARD_REDEEM,
                                CommandType.EDIT_LAST,
                                CommandType.UNKNOWN
                            ),
                            description = "Command type"
                        ),
                        "understood" to Schema.string(description = "One plain English sentence summarizing what was understood"),
                        "confidence" to Schema.double(description = "Confidence score between 0.0 and 1.0"),
                        "reason" to Schema.string(description = "Brief explanation when ambiguous", nullable = true),
                        "alternative_type" to Schema.enumeration(
                            values = CommandType.allEditableTypes,
                            description = "Next most likely command type when ambiguous",
                            nullable = true
                        ),
                        "amount" to Schema.double(description = "Amount in INR rupees as a positive number, or null if unstated", nullable = true),
                        "account" to Schema.string(description = "Account name from CONTEXT.accounts, or null if unstated", nullable = true),
                        "to_account" to Schema.string(description = "Destination account for transfer, or null", nullable = true),
                        "category" to Schema.string(description = "Category name from CONTEXT.categories, or null", nullable = true),
                        "suggested_new_category" to Schema.string(description = "Short new category name only if none fits", nullable = true),
                        "person" to Schema.string(description = "Person name, or null", nullable = true),
                        "person_is_new" to Schema.boolean(description = "True if person is not in CONTEXT.people", nullable = true),
                        "payee" to Schema.string(description = "Merchant, shop, or company name, or null", nullable = true),
                        "title" to Schema.string(description = "Title for buy_item, todo, reminder, or recurring", nullable = true),
                        "date" to Schema.string(description = "ISO date YYYY-MM-DD, or null", nullable = true),
                        "time" to Schema.string(description = "24h HH:MM time, or null", nullable = true),
                        "due" to Schema.string(description = "today, week, month, YYYY-MM-DD, or null", nullable = true),
                        "repeat" to Schema.string(description = "none, daily, weekly, monthly, yearly, or null", nullable = true),
                        "frequency" to Schema.string(description = "MONTHLY, WEEKLY, YEARLY, or null", nullable = true),
                        "day" to Schema.integer(description = "Anchor day of month (1..31) for monthly/yearly reminders or recurring items, or null", nullable = true),
                        "items" to Schema.array(
                            items = Schema.obj(
                                properties = mapOf(
                                    "name" to Schema.string(description = "Item name (keep quantity in item name if applicable)"),
                                    "amount" to Schema.double(description = "Item amount in rupees or null", nullable = true),
                                    "quantity" to Schema.string(description = "Quantity string or null", nullable = true)
                                ),
                                optionalProperties = listOf("amount", "quantity")
                            ),
                            description = "Optional breakdown line items",
                            nullable = true
                        ),
                        "note" to Schema.string(description = "Short phrase in user's words adding meaning", nullable = true),
                        "edit_field" to Schema.string(description = "Field name for edit_last (amount, category, account, note, date, delete)", nullable = true),
                        "edit_value" to Schema.string(description = "New value for edit_last", nullable = true),
                        "reward_offer_id" to Schema.integer(description = "Matched offerId from CONTEXT.reward_offers for reward_redeem", nullable = true),
                        "reward_card" to Schema.string(description = "Card name for reward_redeem", nullable = true),
                        "reward_offer" to Schema.string(description = "Offer title for reward_redeem", nullable = true),
                        "reward_code" to Schema.string(description = "Coupon/voucher code extracted for reward_redeem", nullable = true),
                        "reward_expiry" to Schema.string(description = "Coupon expiry ISO date YYYY-MM-DD for reward_redeem", nullable = true),
                        "missing_required" to Schema.array(
                            items = Schema.string(),
                            description = "List of required fields that could not be filled (e.g. amount, account, person, date, title, reward_offer)",
                            nullable = true
                        )
                    ),
                    optionalProperties = listOf(
                        "reason", "alternative_type", "amount", "account", "to_account",
                        "category", "suggested_new_category", "person", "person_is_new",
                        "payee", "title", "date", "time", "due", "repeat", "frequency", "day",
                        "items", "note", "edit_field", "edit_value",
                        "reward_offer_id", "reward_card", "reward_offer", "reward_code", "reward_expiry",
                        "missing_required"
                    )
                ),
                description = "Extracted structured commands"
            )
        )
    )

    private val restResponseSchemaJson: JSONObject by lazy { buildRestResponseSchemaJson() }
    private val generativeModelCache = ConcurrentHashMap<String, GenerativeModel>()

    private fun getOrCreateModel(spec: ModelAttemptSpec): GenerativeModel {
        val levelKey = spec.restThinkingLevel ?: "NONE"
        val cacheKey = "${spec.modelName}|$levelKey"
        return generativeModelCache.getOrPut(cacheKey) {
            Firebase.ai.generativeModel(
                modelName = spec.modelName,
                generationConfig = generationConfig {
                    temperature = 0f
                    responseMimeType = "application/json"
                    responseSchema = this@GeminiCommandParser.responseSchema
                    maxOutputTokens = 4096
                    spec.thinkingLevel?.let { lvl ->
                        thinkingConfig = thinkingConfig { thinkingLevel = lvl }
                    }
                },
                systemInstruction = systemPrompt
            )
        }
    }

    private fun getOrCreatePingModel(modelName: String): GenerativeModel {
        val level = AiModelRouter.thinkingLevelForModel(modelName, preferMinimalIfSupported = true)
        val levelKey = AiModelRouter.restThinkingLevelForModel(modelName, preferMinimalIfSupported = true) ?: "NONE"
        val cacheKey = "PING|$modelName|$levelKey"
        return generativeModelCache.getOrPut(cacheKey) {
            Firebase.ai.generativeModel(
                modelName = modelName,
                generationConfig = generationConfig {
                    temperature = 0f
                    maxOutputTokens = 16
                    level?.let { lvl ->
                        thinkingConfig = thinkingConfig { thinkingLevel = lvl }
                    }
                }
            )
        }
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private fun isQuotaFailure(e: Exception): Boolean {
        if (e is QuotaExceededException) return true
        val msg = e.message.orEmpty().lowercase()
        return "429" in msg || "quota" in msg || "resource_exhausted" in msg || "resource exhausted" in msg || "rate limit" in msg
    }

    private suspend fun streamJson(model: GenerativeModel, contentInput: Content): String {
        val sb = StringBuilder()
        model.generateContentStream(contentInput).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                sb.append(delta)
            }
        }
        return sb.toString()
    }

    private fun buildContextJson(input: ParseInput): String {
        val ctx = JSONObject()
        ctx.put("today", input.todayIsoDate)
        ctx.put("weekday", input.weekday)
        ctx.put("current_time", input.currentTime24h)
        ctx.put("timezone", input.timezone)

        ctx.put("accounts", JSONArray().apply {
            input.accounts.forEach { a ->
                put(JSONObject().apply {
                    put("name", a.name)
                    put("type", a.type)
                })
            }
        })

        ctx.put("categories", JSONArray().apply {
            input.categories.forEach { c ->
                put(JSONObject().apply {
                    put("name", c.name)
                    put("kind", c.kind)
                })
            }
        })

        ctx.put("people", JSONArray().apply {
            input.people.forEach { p ->
                put(JSONObject().apply {
                    put("name", p.name)
                    if (p.aliases.isNotBlank()) put("aliases", p.aliases)
                    put("balance", p.balanceRupees)
                })
            }
        })

        ctx.put("habits", input.habits.toJsonObject())

        ctx.put("last_5_confirmed", JSONArray().apply {
            input.last5Confirmed.forEach { r ->
                put(JSONObject().apply {
                    put("type", r.type)
                    r.amountRupees?.let { put("amount", it) }
                    r.account?.let { put("account", it) }
                    r.category?.let { put("category", it) }
                    r.person?.let { put("person", it) }
                    r.payee?.let { put("payee", it) }
                    r.note?.let { put("note", it) }
                    put("date", r.date)
                })
            }
        })

        if (input.rewardOffers.isNotEmpty()) {
            ctx.put("reward_offers", JSONArray().apply {
                input.rewardOffers.forEach { offer ->
                    put(JSONObject().apply {
                        put("offer_id", offer.offerId)
                        put("account", offer.accountName)
                        put("card", offer.cardName)
                        put("title", offer.title)
                        offer.valueInr?.let { put("value_inr", it) }
                    })
                }
            })
        }
        return ctx.toString()
    }

    override suspend fun parse(input: ParseInput): ParseResult {
        val prompt = buildString {
            appendLine(PromptSanitizer.wrapBlock("context_json", buildContextJson(input)))
            appendLine()
            appendLine(PromptSanitizer.wrapBlock("user_input", input.text))
        }
        return executeContentParse(
            promptText = prompt,
            bitmap = null
        )
    }

    override suspend fun parseImage(bitmap: Bitmap, input: ParseInput): ParseResult {
        val prompt = buildString {
            appendLine(PromptSanitizer.wrapBlock("context_json", buildContextJson(input)))
            appendLine()
            appendLine("TASK: Inspect the attached receipt, bill, bank/UPI payment screenshot, or voucher screenshot.")
            appendLine("Extract the exact INR total amount, merchant/payee, date, payment account (if visible like GPay/PhonePe/HDFC/Credit Card), category, and itemized line items (if it is an itemized receipt). If it is a UPI/bank transfer between own accounts or to a person, classify accurately. If it is a reward voucher screenshot matching CONTEXT.reward_offers, emit reward_redeem with code & expiry.")
            if (input.text.isNotBlank()) {
                appendLine(PromptSanitizer.wrapBlock("user_hint", input.text))
            }
        }
        return executeContentParse(
            promptText = prompt,
            bitmap = bitmap
        )
    }

    private suspend fun executeContentParse(
        promptText: String,
        bitmap: Bitmap?
    ): ParseResult {
        val currentPrefs = prefs?.let { runCatching { it.getCurrent() }.getOrNull() }
        if (currentPrefs?.offlineOnlyMode == true) {
            return ParseResult.Failure(
                code = ParseErrorCode.OFFLINE,
                retryable = false,
                message = "Offline-only AI mode is enabled in Settings."
            )
        }
        val tier = currentPrefs?.aiModelTier ?: AiModelTier.AUTO_FAST
        val customModelId = currentPrefs?.customAiModelId.orEmpty()
        val task = if (bitmap != null) AiTaskKind.RECEIPT_VISION else AiTaskKind.COMMAND_PARSE
        val attemptChain = AiModelRouter.buildAttemptChain(tier, customModelId, task)

        val customApiKey = prefs?.getCustomGeminiApiKey().orEmpty().trim()
        if (customApiKey.isNotEmpty()) {
            return parseWithCustomApiKey(customApiKey, tier, attemptChain, promptText, bitmap)
        }

        val (uploadBitmap, scaledNewBitmap) = if (bitmap != null) {
            ImageUtils.scaleBitmapIfNeeded(bitmap)
        } else {
            null to false
        }
        val firebaseContent = content {
            if (uploadBitmap != null) {
                image(uploadBitmap)
            }
            text(promptText)
        }

        var lastError: Exception? = null
        var bestFallbackSuccess: ParseResult.Success? = null

        for ((index, spec) in attemptChain.withIndex()) {
            try {
                val jsonText = withTimeout(spec.timeoutMs) {
                    streamJson(getOrCreateModel(spec), firebaseContent)
                }
                val decoded = decodeParsedJson(jsonText)
                if (decoded is ParseResult.Success) {
                    val hasNext = index < attemptChain.lastIndex
                    if (hasNext && AiModelRouter.shouldUpgradeAutoFastResult(tier, spec.modelName, decoded.commands)) {
                        Log.i(TAG, "AUTO_FAST escalating low-confidence/unknown result from ${spec.modelName} to ${attemptChain[index + 1].modelName}")
                        bestFallbackSuccess = decoded
                        continue
                    }
                    return decoded
                }
                // Invalid JSON or empty: retry on next model if available
                if (index == attemptChain.lastIndex) {
                    return bestFallbackSuccess ?: decoded
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(TAG, "Model ${spec.modelName} timed out after ${spec.timeoutMs}ms; falling back")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                val lower = e.message.orEmpty().lowercase()
                val canFallback = index < attemptChain.lastIndex &&
                    (isTransientFailure(e) || "not found" in lower || "404" in lower || "unsupported" in lower)
                if (!canFallback) {
                    if (bestFallbackSuccess != null) return bestFallbackSuccess
                    break
                }
                Log.w(TAG, "Model ${spec.modelName} failed transiently (${e.message}); falling back", e)
            }
        }

        if (bestFallbackSuccess != null) {
            return bestFallbackSuccess
        }

        return try {
            when (val err = lastError) {
                is TimeoutCancellationException -> {
                    Log.e(TAG, "Gemini parsing timed out", err)
                    ParseResult.Failure(
                        code = ParseErrorCode.TIMEOUT,
                        retryable = true,
                        message = "AI request timed out. Saved safely in Inbox and will retry."
                    )
                }
                else -> {
                    Log.e(TAG, "Gemini parsing failed", err)
                    val code = when {
                        err != null && isQuotaFailure(err) -> ParseErrorCode.QUOTA
                        err is UnknownHostException || err is IOException -> ParseErrorCode.OFFLINE
                        err is RequestTimeoutException -> ParseErrorCode.TIMEOUT
                        else -> ParseErrorCode.UNKNOWN
                    }
                    val friendly = when (code) {
                        ParseErrorCode.QUOTA -> "AI limit reached, will retry later."
                        ParseErrorCode.OFFLINE -> "Waiting for internet."
                        ParseErrorCode.TIMEOUT -> "Timed out, will retry."
                        else -> err?.localizedMessage ?: "Couldn't reach AI right now."
                    }
                    ParseResult.Failure(
                        code = code,
                        retryable = code != ParseErrorCode.UNKNOWN || (err != null && isTransientFailure(err)),
                        message = friendly
                    )
                }
            }
        } finally {
            if (scaledNewBitmap && uploadBitmap != null && !uploadBitmap.isRecycled) {
                uploadBitmap.recycle()
            }
        }
    }

    override suspend fun testConnection(overrideApiKey: String?): ApiKeyTestResult {
        val candidateKey = overrideApiKey?.trim()?.takeIf { it.isNotEmpty() }
            ?: prefs?.getCustomGeminiApiKey().orEmpty().trim()
        val currentPrefs = prefs?.let { runCatching { it.getCurrent() }.getOrNull() }
        val tier = currentPrefs?.aiModelTier ?: AiModelTier.AUTO_FAST
        val primaryChain = AiModelRouter.buildAttemptChain(
            tier = tier,
            customModelId = currentPrefs?.customAiModelId.orEmpty(),
            task = AiTaskKind.COMMAND_PARSE
        )

        if (candidateKey.isEmpty()) {
            val testModel = primaryChain.firstOrNull()?.modelName ?: AiModelRouter.MODEL_FLASH_LITE
            return try {
                val reply = withTimeout(15_000L) {
                    val sb = StringBuilder()
                    getOrCreatePingModel(testModel).generateContentStream("Reply with OK").collect { chunk ->
                        chunk.text?.let { sb.append(it) }
                    }
                    sb.toString().trim()
                }
                if (reply.isNotBlank()) {
                    ApiKeyTestResult(true, "Built-in Firebase AI ($testModel) is connected and ready.")
                } else {
                    ApiKeyTestResult(false, "Connected, but received an empty response.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = when {
                    isQuotaFailure(e) -> "Built-in AI quota reached. Try again later or add your own Gemini key."
                    e is UnknownHostException || e is IOException -> "No internet connection."
                    else -> e.localizedMessage ?: "Built-in AI connection failed."
                }
                ApiKeyTestResult(false, msg)
            }
        }

        val models = primaryChain.map { it.modelName }.distinct()
        var lastError: Exception? = null
        for (modelName in models) {
            try {
                val level = AiModelRouter.restThinkingLevelForModel(modelName, preferMinimalIfSupported = true)
                withTimeout(15_000L) {
                    AiRestTransport.pingModel(candidateKey, modelName, level)
                }
                return ApiKeyTestResult(true, "API key verified ($modelName).")
            } catch (e: CancellationException) {
                throw e
            } catch (e: RestHttpException) {
                lastError = e
                val lower = e.detail.lowercase()
                if (e.statusCode == 401 || e.statusCode == 403 || "api key not valid" in lower || "api_key_invalid" in lower) {
                    return ApiKeyTestResult(false, "Invalid Gemini API key. Check your key in Google AI Studio.")
                }
                if (e.statusCode == 429) {
                    return ApiKeyTestResult(false, "API key is valid, but quota is currently exhausted (429).")
                }
                if (e.statusCode != 404 && e.statusCode != 400) break
            } catch (e: Exception) {
                lastError = e
                if (e is UnknownHostException || e is IOException) {
                    return ApiKeyTestResult(false, "No internet connection.")
                }
                break
            }
        }
        return ApiKeyTestResult(
            success = false,
            message = lastError?.localizedMessage ?: "Couldn't verify Gemini API key."
        )
    }

    private fun decodeParsedJson(jsonText: String): ParseResult {
        if (jsonText.isBlank()) {
            return ParseResult.Failure(
                code = ParseErrorCode.INVALID_JSON,
                retryable = true,
                message = "AI returned an empty response."
            )
        }

        val commands = CommandJsonCodec.decodeStrict(jsonText)
            ?: return ParseResult.Failure(
                code = ParseErrorCode.INVALID_JSON,
                retryable = true,
                message = "AI returned invalid JSON. Saved in Inbox to retry."
            )

        return ParseResult.Success(
            commands = commands,
            normalizedJson = CommandJsonCodec.encode(commands)
        )
    }

    private suspend fun parseWithCustomApiKey(
        apiKey: String,
        tier: AiModelTier,
        attemptChain: List<ModelAttemptSpec>,
        prompt: String,
        bitmap: Bitmap?
    ): ParseResult {
        var lastError: Exception? = null
        var bestFallbackSuccess: ParseResult.Success? = null

        for ((index, spec) in attemptChain.withIndex()) {
            try {
                val jsonText = withTimeout(spec.timeoutMs) {
                    AiRestTransport.postGenerateContent(
                        apiKey = apiKey,
                        modelName = spec.modelName,
                        thinkingLevel = spec.restThinkingLevel,
                        temperature = 0.0,
                        systemText = systemInstructionText,
                        promptText = prompt,
                        bitmap = bitmap,
                        restSchema = restResponseSchemaJson,
                        timeoutMs = spec.timeoutMs.toInt()
                    )
                }
                val decoded = decodeParsedJson(jsonText)
                if (decoded is ParseResult.Success) {
                    val hasNext = index < attemptChain.lastIndex
                    if (hasNext && AiModelRouter.shouldUpgradeAutoFastResult(tier, spec.modelName, decoded.commands)) {
                        Log.i(TAG, "Custom-key AUTO_FAST escalating from ${spec.modelName} to ${attemptChain[index + 1].modelName}")
                        bestFallbackSuccess = decoded
                        continue
                    }
                    return decoded
                }
                if (index == attemptChain.lastIndex) {
                    return bestFallbackSuccess ?: decoded
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(TAG, "Custom-key model ${spec.modelName} timed out; trying fallback if available")
            } catch (e: CancellationException) {
                throw e
            } catch (e: RestHttpException) {
                lastError = e
                val lower = e.detail.lowercase()
                val isAuthError = e.statusCode == 401 || e.statusCode == 403 ||
                    "api key not valid" in lower || "api_key_invalid" in lower
                if (isAuthError) {
                    Log.e(TAG, "Custom Gemini API key rejected (${e.statusCode}): ${e.detail}")
                    return ParseResult.Failure(
                        code = ParseErrorCode.UNKNOWN,
                        retryable = false,
                        message = "Invalid Gemini API key. Check or remove it in Settings."
                    )
                }
                val canFallback = index < attemptChain.lastIndex &&
                    (e.statusCode == 404 || e.statusCode == 429 || e.statusCode == 503 || e.statusCode == 504)
                if (!canFallback) {
                    if (bestFallbackSuccess != null) return bestFallbackSuccess
                    break
                }
                Log.w(TAG, "Custom-key model ${spec.modelName} returned HTTP ${e.statusCode}; trying fallback")
            } catch (e: Exception) {
                lastError = e
                if (e is UnknownHostException || e is IOException) break
                if (index == attemptChain.lastIndex) break
            }
        }

        if (bestFallbackSuccess != null) {
            return bestFallbackSuccess
        }

        val err = lastError
        Log.e(TAG, "Custom-key Gemini parsing failed", err)
        return when (err) {
            is TimeoutCancellationException, is SocketTimeoutException -> ParseResult.Failure(
                code = ParseErrorCode.TIMEOUT,
                retryable = true,
                message = "AI request timed out. Saved safely in Inbox and will retry."
            )
            is UnknownHostException, is IOException -> ParseResult.Failure(
                code = ParseErrorCode.OFFLINE,
                retryable = true,
                message = "Waiting for internet."
            )
            is RestHttpException -> when (err.statusCode) {
                429 -> ParseResult.Failure(
                    code = ParseErrorCode.QUOTA,
                    retryable = true,
                    message = "Your Gemini API key quota was reached. Will retry later."
                )
                else -> ParseResult.Failure(
                    code = ParseErrorCode.UNKNOWN,
                    retryable = err.statusCode >= 500,
                    message = err.detail.ifBlank { "Gemini API error (${err.statusCode})." }
                )
            }
            else -> ParseResult.Failure(
                code = ParseErrorCode.UNKNOWN,
                retryable = false,
                message = err?.localizedMessage ?: "Couldn't reach Gemini API right now."
            )
        }
    }

    private fun buildRestResponseSchemaJson(): JSONObject {
        fun str(nullable: Boolean = true) = JSONObject().put("type", "STRING").apply {
            if (nullable) put("nullable", true)
        }
        fun num(nullable: Boolean = true) = JSONObject().put("type", "NUMBER").apply {
            if (nullable) put("nullable", true)
        }
        fun bool(nullable: Boolean = true) = JSONObject().put("type", "BOOLEAN").apply {
            if (nullable) put("nullable", true)
        }
        val allTypes = JSONArray(
            listOf(
                CommandType.EXPENSE, CommandType.INCOME, CommandType.TRANSFER,
                CommandType.LEND, CommandType.BORROW, CommandType.REPAYMENT_RECEIVED,
                CommandType.REPAYMENT_PAID, CommandType.RECURRING, CommandType.BUY_ITEM,
                CommandType.TODO, CommandType.REMINDER, CommandType.REWARD_REDEEM,
                CommandType.EDIT_LAST, CommandType.UNKNOWN
            )
        )
        val altTypes = JSONArray(CommandType.allEditableTypes)

        val itemSchema = JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("name", str(nullable = false))
                put("amount", num(nullable = true))
                put("quantity", str(nullable = true))
            })
            put("required", JSONArray(listOf("name")))
        }

        val commandProps = JSONObject().apply {
            put("type", JSONObject().put("type", "STRING").put("enum", allTypes))
            put("understood", str(nullable = false))
            put("confidence", num(nullable = false))
            put("reason", str(nullable = true))
            put("alternative_type", JSONObject().put("type", "STRING").put("enum", altTypes).put("nullable", true))
            put("amount", num(nullable = true))
            put("account", str(nullable = true))
            put("to_account", str(nullable = true))
            put("category", str(nullable = true))
            put("suggested_new_category", str(nullable = true))
            put("person", str(nullable = true))
            put("person_is_new", bool(nullable = true))
            put("payee", str(nullable = true))
            put("title", str(nullable = true))
            put("date", str(nullable = true))
            put("time", str(nullable = true))
            put("due", str(nullable = true))
            put("repeat", str(nullable = true))
            put("frequency", str(nullable = true))
            put("day", JSONObject().put("type", "INTEGER").put("nullable", true))
            put("items", JSONObject().put("type", "ARRAY").put("items", itemSchema).put("nullable", true))
            put("note", str(nullable = true))
            put("edit_field", str(nullable = true))
            put("edit_value", str(nullable = true))
            put("reward_offer_id", JSONObject().put("type", "INTEGER").put("nullable", true))
            put("reward_card", str(nullable = true))
            put("reward_offer", str(nullable = true))
            put("reward_code", str(nullable = true))
            put("reward_expiry", str(nullable = true))
            put("missing_required", JSONObject().put("type", "ARRAY").put("items", str(nullable = false)).put("nullable", true))
        }

        val commandObj = JSONObject().apply {
            put("type", "OBJECT")
            put("properties", commandProps)
            put("required", JSONArray(listOf("type", "understood", "confidence")))
        }

        return JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().put("commands", JSONObject().put("type", "ARRAY").put("items", commandObj)))
            put("required", JSONArray(listOf("commands")))
        }
    }
}
