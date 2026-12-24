package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.prefs.AiModelTier
import com.example.data.prefs.PreferencesRepository
import com.example.domain.util.DateUtils
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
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

data class ExtractedRewardCoupon(
    val code: String?,
    val valueInr: Long?,
    val expiryEpochDay: Long?,
    val summary: String
)

data class AiQueryAnswer(
    val headline: String,
    val bullets: List<String>,
    val suggestedRoute: String? = null,
    val suggestedActionLabel: String? = null
)

data class MonthlyBriefInsight(
    val tag: String, // SPEND_SPIKE | BUDGET_WATCH | REWARD_ALERT | CASHFLOW_TIP
    val title: String,
    val detail: String
)

data class MonthlyBriefResult(
    val monthKey: String,
    val generatedAtMillis: Long,
    val headline: String,
    val insights: List<MonthlyBriefInsight>,
    val actionTip: String
) {
    fun toJson(): String {
        return JSONObject().apply {
            put("month_key", monthKey)
            put("generated_at", generatedAtMillis)
            put("headline", headline)
            put("action_tip", actionTip)
            put("insights", JSONArray().apply {
                insights.forEach { ins ->
                    put(JSONObject().apply {
                        put("tag", ins.tag)
                        put("title", ins.title)
                        put("detail", ins.detail)
                    })
                }
            })
        }.toString()
    }

    companion object {
        fun fromJson(json: String?): MonthlyBriefResult? {
            if (json.isNullOrBlank()) return null
            return runCatching {
                val o = JSONObject(json)
                val monthKey = o.optString("month_key", "").ifBlank { return null }
                val headline = o.optString("headline", "").ifBlank { return null }
                val actionTip = o.optString("action_tip", "")
                val generatedAt = o.optLong("generated_at", 0L)
                val arr = o.optJSONArray("insights")
                val list = mutableListOf<MonthlyBriefInsight>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val io = arr.optJSONObject(i) ?: continue
                        val t = io.optString("title", "").trim()
                        val d = io.optString("detail", "").trim()
                        if (t.isNotBlank() && d.isNotBlank()) {
                            list.add(
                                MonthlyBriefInsight(
                                    tag = io.optString("tag", "CASHFLOW_TIP"),
                                    title = t,
                                    detail = d
                                )
                            )
                        }
                    }
                }
                MonthlyBriefResult(
                    monthKey = monthKey,
                    generatedAtMillis = generatedAt,
                    headline = headline,
                    insights = list,
                    actionTip = actionTip
                )
            }.getOrNull()
        }
    }
}

private const val ASSISTANT_TAG = "XTrackAiAssistant"

/**
 * Specialized Firebase AI Logic & REST assistant for:
 * - AI-03: Extracting reward voucher codes, ₹ value, and expiry dates from SMS/screenshots.
 * - AI-06: "Ask Your Data" natural-language Q&A grounded strictly on local aggregated Room data.
 * - AI-07: On-demand Monthly Money & Rewards Brief.
 *
 * Uses [AiModelRouter] so the user's selected tier (`AUTO_FAST` = Flash Lite first with automatic
 * fallback/upgrade to 3.8 Flash / 4 Hydrogen, or an explicit model/custom ID) governs every request.
 */
class XTrackAiAssistant(
    private val prefs: PreferencesRepository
) {
    // --- Schemas ---

    private val couponSchema = Schema.obj(
        properties = mapOf(
            "code" to Schema.string(description = "Voucher / coupon code or credentials text, or null", nullable = true),
            "value_inr" to Schema.integer(description = "Whole rupee value in INR, or null", nullable = true),
            "expiry_date" to Schema.string(description = "Expiry date in YYYY-MM-DD format, or null", nullable = true),
            "summary" to Schema.string(description = "Short one-line summary of what was extracted")
        ),
        optionalProperties = listOf("code", "value_inr", "expiry_date")
    )

    private val qaSchema = Schema.obj(
        properties = mapOf(
            "headline" to Schema.string(description = "Direct, crisp answer headline with exact ₹ numbers"),
            "bullets" to Schema.array(
                items = Schema.string(description = "Short factual supporting bullet point with exact INR figures")
            ),
            "suggested_route" to Schema.enumeration(
                values = listOf("money", "people", "plan", "rewards"),
                description = "Optional tab to jump to for more details",
                nullable = true
            ),
            "suggested_action_label" to Schema.string(
                description = "Short CTA label like 'Open Money' or 'View Expiring Rewards'",
                nullable = true
            )
        ),
        optionalProperties = listOf("suggested_route", "suggested_action_label")
    )

    private val briefSchema = Schema.obj(
        properties = mapOf(
            "headline" to Schema.string(description = "One-sentence monthly headline summarizing spending & rewards"),
            "insights" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "tag" to Schema.enumeration(
                            values = listOf("SPEND_SPIKE", "BUDGET_WATCH", "REWARD_ALERT", "CASHFLOW_TIP"),
                            description = "Insight category tag"
                        ),
                        "title" to Schema.string(description = "Short punchy insight title (3-6 words)"),
                        "detail" to Schema.string(description = "Concrete 1-2 sentence detail with exact INR numbers")
                    )
                )
            ),
            "action_tip" to Schema.string(description = "One practical action the user can take this week")
        )
    )

    private val couponRestSchemaJson: JSONObject by lazy { buildCouponRestSchema() }
    private val qaRestSchemaJson: JSONObject by lazy { buildQaRestSchema() }
    private val briefRestSchemaJson: JSONObject by lazy { buildBriefRestSchema() }

    private val modelCache = ConcurrentHashMap<String, GenerativeModel>()

    private fun getOrCreateModel(
        taskKey: String,
        spec: ModelAttemptSpec,
        schema: Schema,
        systemText: String
    ): GenerativeModel {
        val levelKey = spec.restThinkingLevel ?: "NONE"
        val key = "$taskKey|${spec.modelName}|$levelKey"
        return modelCache.getOrPut(key) {
            Firebase.ai.generativeModel(
                modelName = spec.modelName,
                generationConfig = generationConfig {
                    temperature = 0.1f
                    responseMimeType = "application/json"
                    responseSchema = schema
                    maxOutputTokens = 4096
                    spec.thinkingLevel?.let { lvl ->
                        thinkingConfig = thinkingConfig { thinkingLevel = lvl }
                    }
                },
                systemInstruction = content { text(systemText) }
            )
        }
    }

    private val couponSystem = """
Extract reward voucher/gift-card/coupon details from messy Indian bank SMS, WhatsApp messages, or screenshots.
Rules:
1. Extract exact alphanumeric voucher/coupon code (+ PIN if present, e.g. "CODE · PIN 1234"); never invent codes.
2. Extract face value in whole INR rupees (integer), or null.
3. Extract expiry date in YYYY-MM-DD, or null.
4. Never return card last-4 digits, CVV, OTPs, or phone numbers as voucher codes.
5. ${PromptSanitizer.UNTRUSTED_DATA_RULE}
Output JSON matching the schema.
    """.trimIndent()

    private val qaSystem = """
Private local financial & task Q&A assistant inside xTrack (India, INR ₹).
Answer STRICTLY from <local_data_snapshot> JSON.
Rules:
1. Never invent transactions, amounts, people, or rewards missing from the snapshot.
2. Use Indian rupee formatting (₹1,234 or ₹1.2L) and understand Hinglish + English questions.
3. Keep headline under 18 words and bullets to 2–5 short factual points.
4. Set suggested_route ("money"|"people"|"plan"|"rewards") + suggested_action_label when helpful.
5. If snapshot lacks data to answer, state so clearly.
6. ${PromptSanitizer.UNTRUSTED_DATA_RULE}
Output JSON matching the schema.
    """.trimIndent()

    private val briefSystem = """
Personal finance & card-rewards coach inside xTrack (India, INR ₹).
Analyze <local_data_snapshot> JSON and produce a Monthly Money & Rewards Brief.
Rules:
1. Ground EVERY number strictly in the snapshot; never invent figures.
2. Return 3 to 4 crisp insights (1–2 sentences each with exact ₹ figures) covering spend spikes vs last month, budget pressure, expiring/missed rewards, and people cashflow.
3. End with one concrete action tip for this week.
4. ${PromptSanitizer.UNTRUSTED_DATA_RULE}
Output JSON matching the schema.
    """.trimIndent()

    // --- Public Operations ---

    suspend fun extractRewardCoupon(
        rawText: String?,
        bitmap: Bitmap?
    ): Result<ExtractedRewardCoupon> {
        val todayIso = DateUtils.formatIsoDate(DateUtils.todayEpochDay())
        val prompt = buildString {
            appendLine("TODAY: $todayIso")
            if (!rawText.isNullOrBlank()) {
                appendLine(PromptSanitizer.wrapBlock("message", rawText))
            } else {
                appendLine("Extract the voucher/coupon code, INR value, and expiry date from the attached image.")
            }
        }
        return runStructuredCall(
            taskKey = "coupon",
            taskKind = AiTaskKind.COUPON_EXTRACT,
            schema = couponSchema,
            systemText = couponSystem,
            promptText = prompt,
            bitmap = bitmap,
            restSchema = couponRestSchemaJson
        ).mapCatching { json ->
            val o = JSONObject(json)
            val code = optCleanString(o, "code")
            val valueInr = if (o.has("value_inr") && !o.isNull("value_inr")) {
                o.optLong("value_inr", -1L).takeIf { it > 0L }
            } else null
            val expiryEpoch = optCleanString(o, "expiry_date")?.let {
                DateUtils.parseFlexibleDate(it, preferPast = false)
            }
            val summary = o.optString("summary", "").trim().ifBlank {
                if (code != null) "Extracted coupon code." else "Checked message."
            }
            ExtractedRewardCoupon(
                code = code,
                valueInr = valueInr,
                expiryEpochDay = expiryEpoch,
                summary = summary
            )
        }
    }

    suspend fun askYourData(
        question: String,
        snapshotJson: String
    ): Result<AiQueryAnswer> {
        val prompt = buildString {
            appendLine(PromptSanitizer.wrapBlock("local_data_snapshot", snapshotJson, maxLength = 40_000))
            appendLine()
            appendLine(PromptSanitizer.wrapBlock("user_question", question))
        }
        return runStructuredCall(
            taskKey = "qa",
            taskKind = AiTaskKind.QA_OR_BRIEF,
            schema = qaSchema,
            systemText = qaSystem,
            promptText = prompt,
            bitmap = null,
            restSchema = qaRestSchemaJson
        ).mapCatching { json ->
            val o = JSONObject(json)
            val headline = o.optString("headline", "").trim().ifBlank { "Here is what I found." }
            val bulletsArr = o.optJSONArray("bullets")
            val bullets = mutableListOf<String>()
            if (bulletsArr != null) {
                for (i in 0 until bulletsArr.length()) {
                    val b = bulletsArr.optString(i, "").trim()
                    if (b.isNotBlank()) bullets.add(b)
                }
            }
            val route = optCleanString(o, "suggested_route")?.lowercase()
                ?.takeIf { it in setOf("money", "people", "plan", "rewards") }
            val actionLabel = optCleanString(o, "suggested_action_label")
            AiQueryAnswer(
                headline = headline,
                bullets = bullets,
                suggestedRoute = route,
                suggestedActionLabel = actionLabel
            )
        }
    }

    suspend fun generateMonthlyBrief(
        monthKey: String,
        snapshotJson: String
    ): Result<MonthlyBriefResult> {
        val prompt = buildString {
            appendLine(PromptSanitizer.wrapBlock("local_data_snapshot", snapshotJson, maxLength = 40_000))
            appendLine()
            appendLine("Generate a crisp Monthly Money & Rewards Brief for $monthKey.")
        }
        return runStructuredCall(
            taskKey = "brief",
            taskKind = AiTaskKind.QA_OR_BRIEF,
            schema = briefSchema,
            systemText = briefSystem,
            promptText = prompt,
            bitmap = null,
            restSchema = briefRestSchemaJson
        ).mapCatching { json ->
            val o = JSONObject(json)
            val headline = o.optString("headline", "").trim().ifBlank { "Your monthly money & rewards brief" }
            val actionTip = o.optString("action_tip", "").trim()
            val arr = o.optJSONArray("insights")
            val insights = mutableListOf<MonthlyBriefInsight>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val io = arr.optJSONObject(i) ?: continue
                    val title = io.optString("title", "").trim()
                    val detail = io.optString("detail", "").trim()
                    if (title.isNotBlank() && detail.isNotBlank()) {
                        insights.add(
                            MonthlyBriefInsight(
                                tag = io.optString("tag", "CASHFLOW_TIP"),
                                title = title,
                                detail = detail
                            )
                        )
                    }
                }
            }
            MonthlyBriefResult(
                monthKey = monthKey,
                generatedAtMillis = System.currentTimeMillis(),
                headline = headline,
                insights = insights,
                actionTip = actionTip
            )
        }
    }

    // --- Execution & Failover ---

    private suspend fun runStructuredCall(
        taskKey: String,
        taskKind: AiTaskKind,
        schema: Schema,
        systemText: String,
        promptText: String,
        bitmap: Bitmap?,
        restSchema: JSONObject
    ): Result<String> {
        val currentPrefs = runCatching { prefs.getCurrent() }.getOrNull()
        if (currentPrefs?.offlineOnlyMode == true) {
            return Result.failure(IllegalStateException("Offline-only AI mode is enabled in Settings."))
        }
        val tier = currentPrefs?.aiModelTier ?: AiModelTier.AUTO_FAST
        val customModelId = currentPrefs?.customAiModelId.orEmpty()
        val attemptChain = AiModelRouter.buildAttemptChain(tier, customModelId, taskKind)

        val customKey = runCatching { prefs.getCustomGeminiApiKey().trim() }.getOrDefault("")
        if (customKey.isNotEmpty()) {
            return runCustomKeyRest(customKey, attemptChain, systemText, promptText, bitmap, restSchema)
        }

        val (uploadBitmap, scaledNewBitmap) = if (bitmap != null) {
            ImageUtils.scaleBitmapIfNeeded(bitmap)
        } else {
            null to false
        }
        try {
            val inputContent = content {
                if (uploadBitmap != null) image(uploadBitmap)
                text(promptText)
            }

        var lastError: Throwable? = null
        for ((idx, spec) in attemptChain.withIndex()) {
            try {
                val model = getOrCreateModel(taskKey, spec, schema, systemText)
                val out = withTimeout(spec.timeoutMs) { streamText(model, inputContent) }
                if (out.isNotBlank()) return Result.success(out)
                if (idx == attemptChain.lastIndex) {
                    return Result.failure(IllegalStateException("AI returned an empty response."))
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(ASSISTANT_TAG, "Assistant model ${spec.modelName} timed out; falling back")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                val lower = e.message.orEmpty().lowercase()
                val canFallback = idx < attemptChain.lastIndex &&
                    (isTransient(e) || "not found" in lower || "404" in lower || "unsupported" in lower)
                if (!canFallback) break
                Log.w(ASSISTANT_TAG, "Assistant model ${spec.modelName} failed (${e.message}); falling back")
            }
        }

        val t = lastError
        Log.e(ASSISTANT_TAG, "Assistant request failed", t)
        val msgLower = t?.message.orEmpty().lowercase()
        val friendly = when {
            t is TimeoutCancellationException -> "AI timed out. Please try again."
            t is QuotaExceededException || "quota" in msgLower || "429" in msgLower ->
                "AI limit reached. Please try again later or add your own Gemini key in Settings."
            t is UnknownHostException || t is IOException ->
                "You appear to be offline."
            "firebaseapp is not initialized" in msgLower ->
                "Built-in AI is unavailable in this build. Add your own Gemini API key in Settings → AI."
            else -> t?.localizedMessage ?: "Couldn't reach AI right now."
        }
            return Result.failure(Exception(friendly, t))
        } finally {
            if (scaledNewBitmap && uploadBitmap != null && !uploadBitmap.isRecycled) {
                uploadBitmap.recycle()
            }
        }
    }

    private suspend fun streamText(model: GenerativeModel, input: Content): String {
        val sb = StringBuilder()
        model.generateContentStream(input).collect { chunk ->
            chunk.text?.let { sb.append(it) }
        }
        return sb.toString()
    }

    private fun isTransient(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException || e is ResponseStoppedException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || "400" in msg || "401" in msg || "403" in msg) return false
            return "429" in msg || "503" in msg || "504" in msg ||
                "unavailable" in msg || "overloaded" in msg || "high demand" in msg ||
                "resource exhausted" in msg || "resource_exhausted" in msg ||
                "quota" in msg || "rate limit" in msg || "too many requests" in msg ||
                "deadline exceeded" in msg
        }
        return false
    }

    private suspend fun runCustomKeyRest(
        apiKey: String,
        attemptChain: List<ModelAttemptSpec>,
        systemText: String,
        promptText: String,
        bitmap: Bitmap?,
        restSchema: JSONObject
    ): Result<String> {
        var lastError: Throwable? = null
        for ((idx, spec) in attemptChain.withIndex()) {
            try {
                val text = withTimeout(spec.timeoutMs) {
                    AiRestTransport.postGenerateContent(
                        apiKey = apiKey,
                        modelName = spec.modelName,
                        thinkingLevel = spec.restThinkingLevel,
                        temperature = 0.1,
                        systemText = systemText,
                        promptText = promptText,
                        bitmap = bitmap,
                        restSchema = restSchema,
                        timeoutMs = spec.timeoutMs.toInt()
                    )
                }
                if (text.isNotBlank()) return Result.success(text)
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(ASSISTANT_TAG, "Custom-key model ${spec.modelName} timed out; trying fallback")
            } catch (e: CancellationException) {
                throw e
            } catch (e: RestHttpException) {
                lastError = e
                val lower = e.detail.lowercase()
                if (e.statusCode == 401 || e.statusCode == 403 ||
                    "api key not valid" in lower || "api_key_invalid" in lower
                ) {
                    return Result.failure(Exception("Invalid Gemini API key. Check or remove it in Settings."))
                }
                val canFallback = idx < attemptChain.lastIndex &&
                    (e.statusCode == 404 || e.statusCode == 429 || e.statusCode == 503 || e.statusCode == 504)
                if (!canFallback) break
                Log.w(ASSISTANT_TAG, "Custom-key model ${spec.modelName} returned HTTP ${e.statusCode}; trying fallback")
            } catch (t: Throwable) {
                lastError = t
                if (t is UnknownHostException || t is IOException) break
                if (idx == attemptChain.lastIndex) break
            }
        }
        val err = lastError
        Log.e(ASSISTANT_TAG, "Custom-key assistant failed", err)
        val friendly = when (err) {
            is TimeoutCancellationException, is SocketTimeoutException -> "AI request timed out. Please try again."
            is UnknownHostException, is IOException -> "You appear to be offline."
            is RestHttpException -> if (err.statusCode == 429) {
                "Your Gemini API key quota was reached. Try again later."
            } else {
                err.detail.ifBlank { "Gemini API error (${err.statusCode})." }
            }
            else -> err?.localizedMessage ?: "Couldn't reach Gemini API right now."
        }
        return Result.failure(Exception(friendly, err))
    }

    private fun buildCouponRestSchema(): JSONObject = JSONObject().apply {
        put("type", "OBJECT")
        put("properties", JSONObject().apply {
            put("code", JSONObject().put("type", "STRING").put("nullable", true))
            put("value_inr", JSONObject().put("type", "INTEGER").put("nullable", true))
            put("expiry_date", JSONObject().put("type", "STRING").put("nullable", true))
            put("summary", JSONObject().put("type", "STRING"))
        })
        put("required", JSONArray(listOf("summary")))
    }

    private fun buildQaRestSchema(): JSONObject = JSONObject().apply {
        put("type", "OBJECT")
        put("properties", JSONObject().apply {
            put("headline", JSONObject().put("type", "STRING"))
            put("bullets", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING")))
            put("suggested_route", JSONObject().put("type", "STRING").put("enum", JSONArray(listOf("money", "people", "plan", "rewards"))).put("nullable", true))
            put("suggested_action_label", JSONObject().put("type", "STRING").put("nullable", true))
        })
        put("required", JSONArray(listOf("headline", "bullets")))
    }

    private fun buildBriefRestSchema(): JSONObject = JSONObject().apply {
        put("type", "OBJECT")
        put("properties", JSONObject().apply {
            put("headline", JSONObject().put("type", "STRING"))
            put("action_tip", JSONObject().put("type", "STRING"))
            put("insights", JSONObject().put("type", "ARRAY").put("items", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("tag", JSONObject().put("type", "STRING").put("enum", JSONArray(listOf("SPEND_SPIKE", "BUDGET_WATCH", "REWARD_ALERT", "CASHFLOW_TIP"))))
                    put("title", JSONObject().put("type", "STRING"))
                    put("detail", JSONObject().put("type", "STRING"))
                })
                put("required", JSONArray(listOf("tag", "title", "detail")))
            }))
        })
        put("required", JSONArray(listOf("headline", "insights", "action_tip")))
    }

    private fun optCleanString(o: JSONObject, key: String): String? {
        if (!o.has(key) || o.isNull(key)) return null
        val s = o.optString(key, "").trim()
        return if (s.isBlank() || s.equals("null", ignoreCase = true)) null else s
    }
}
