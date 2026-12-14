package com.example.ai

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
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
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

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
private const val ASSIST_PRIMARY_TIMEOUT_MS = 25_000L
private const val ASSIST_FALLBACK_TIMEOUT_MS = 35_000L

/**
 * Specialized Firebase AI Logic assistant for:
 * - AI-03: Extracting reward voucher codes, ₹ value, and expiry dates from SMS/screenshots.
 * - AI-06: "Ask Your Data" natural-language Q&A grounded strictly on local aggregated Room data.
 * - AI-07: On-demand Monthly Money & Rewards Brief.
 *
 * Uses gemini-4-hydrogen (ThinkingLevel.LOW) with automatic failover to gemini-3.5-flash-lite (MINIMAL),
 * and respects an optional Keystore-encrypted custom Gemini API key if configured.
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

    // --- Lazy Firebase AI Logic Models ---

    private fun buildModel(modelName: String, level: ThinkingLevel, schema: Schema, systemText: String): GenerativeModel {
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.1f
                responseMimeType = "application/json"
                responseSchema = schema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            },
            systemInstruction = content { text(systemText) }
        )
    }

    private val couponSystem = """
You extract reward voucher / gift-card / coupon details from messy bank SMS, emails, WhatsApp forwards, or screenshots for an Indian personal finance app.
Rules:
1. Extract the exact alphanumeric voucher/coupon code (and PIN if attached, e.g. "CODE · PIN 1234"). NEVER invent codes.
2. Extract the voucher face value in whole INR rupees (integer), or null if absent.
3. Extract the validity/expiry date in YYYY-MM-DD format, or null if absent.
4. Ignore bank card last-4 digits, CVV, OTPs, and phone numbers — never return those as voucher codes.
Output JSON matching the schema.
    """.trimIndent()

    private val qaSystem = """
You are the private local financial & task Q&A assistant inside xTrack (India, INR ₹).
You answer the user's question STRICTLY from the provided LOCAL_DATA_SNAPSHOT JSON.
Rules:
1. Never invent transactions, amounts, people, or rewards not in the snapshot.
2. Use Indian rupee formatting (₹1,234 or ₹1.2L) and crisp, direct answers.
3. Understand Hinglish and English questions ("iss mahine kitna kharcha hua", "who owes me", "expiring rewards").
4. Keep headline under 18 words and bullets to 2–5 short, factual points.
5. If a section is clearly relevant, set suggested_route to "money", "people", "plan", or "rewards" with a short suggested_action_label.
6. If the snapshot has no data to answer, say so clearly and honestly.
Output JSON matching the schema.
    """.trimIndent()

    private val briefSystem = """
You are a sharp personal finance & card-rewards coach inside xTrack (India, INR ₹).
Analyze the user's LOCAL_DATA_SNAPSHOT JSON and produce a concise Monthly Money & Rewards Brief.
Rules:
1. Ground EVERY number strictly in the snapshot. Never hallucinate figures.
2. Return 3 to 4 high-signal insights across spending spikes vs last month, budget pressure, expiring/missed card rewards, and people cashflow/settlements.
3. Keep each insight crisp (1–2 sentences) with exact ₹ figures.
4. End with one concrete, actionable tip for this week.
Output JSON matching the schema.
    """.trimIndent()

    private val couponPrimary by lazy { buildModel("gemini-4-hydrogen", ThinkingLevel.LOW, couponSchema, couponSystem) }
    private val couponFallback by lazy { buildModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, couponSchema, couponSystem) }

    private val qaPrimary by lazy { buildModel("gemini-4-hydrogen", ThinkingLevel.LOW, qaSchema, qaSystem) }
    private val qaFallback by lazy { buildModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, qaSchema, qaSystem) }

    private val briefPrimary by lazy { buildModel("gemini-4-hydrogen", ThinkingLevel.LOW, briefSchema, briefSystem) }
    private val briefFallback by lazy { buildModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, briefSchema, briefSystem) }

    // --- Public Operations ---

    suspend fun extractRewardCoupon(
        rawText: String?,
        bitmap: Bitmap?
    ): Result<ExtractedRewardCoupon> {
        val todayIso = DateUtils.formatIsoDate(DateUtils.todayEpochDay())
        val prompt = buildString {
            appendLine("TODAY: $todayIso")
            if (!rawText.isNullOrBlank()) {
                appendLine("MESSAGE:")
                appendLine(rawText.trim())
            } else {
                appendLine("Extract the voucher/coupon code, INR value, and expiry date from the attached image.")
            }
        }
        return runStructuredCall(
            primaryProvider = { couponPrimary },
            fallbackProvider = { couponFallback },
            systemText = couponSystem,
            promptText = prompt,
            bitmap = bitmap,
            restSchema = buildCouponRestSchema()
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
            appendLine("LOCAL_DATA_SNAPSHOT:")
            appendLine(snapshotJson)
            appendLine()
            appendLine("USER_QUESTION:")
            appendLine(question.trim())
        }
        return runStructuredCall(
            primaryProvider = { qaPrimary },
            fallbackProvider = { qaFallback },
            systemText = qaSystem,
            promptText = prompt,
            bitmap = null,
            restSchema = buildQaRestSchema()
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
            appendLine("LOCAL_DATA_SNAPSHOT:")
            appendLine(snapshotJson)
            appendLine()
            appendLine("Generate a crisp Monthly Money & Rewards Brief for $monthKey.")
        }
        return runStructuredCall(
            primaryProvider = { briefPrimary },
            fallbackProvider = { briefFallback },
            systemText = briefSystem,
            promptText = prompt,
            bitmap = null,
            restSchema = buildBriefRestSchema()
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

    private class RestHttpException(val statusCode: Int, val detail: String) : Exception(detail)

    private suspend fun runStructuredCall(
        primaryProvider: () -> GenerativeModel,
        fallbackProvider: () -> GenerativeModel,
        systemText: String,
        promptText: String,
        bitmap: Bitmap?,
        restSchema: JSONObject
    ): Result<String> {
        val customKey = runCatching { prefs.getCustomGeminiApiKey().trim() }.getOrDefault("")
        if (customKey.isNotEmpty()) {
            return runCustomKeyRest(customKey, systemText, promptText, bitmap, restSchema)
        }

        return try {
            val inputContent = content {
                if (bitmap != null) image(bitmap)
                text(promptText)
            }
            val primary = primaryProvider()
            val out = try {
                withTimeout(ASSIST_PRIMARY_TIMEOUT_MS) { streamText(primary, inputContent) }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(ASSISTANT_TAG, "Primary assistant model timed out; falling back", e)
                withTimeout(ASSIST_FALLBACK_TIMEOUT_MS) { streamText(fallbackProvider(), inputContent) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransient(e)) throw e
                currentCoroutineContext().ensureActive()
                Log.w(ASSISTANT_TAG, "Primary assistant transient error; falling back", e)
                withTimeout(ASSIST_FALLBACK_TIMEOUT_MS) { streamText(fallbackProvider(), inputContent) }
            }
            if (out.isBlank()) Result.failure(IllegalStateException("AI returned an empty response."))
            else Result.success(out)
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            Log.e(ASSISTANT_TAG, "Assistant request timed out", e)
            Result.failure(Exception("AI timed out. Please try again."))
        } catch (t: Throwable) {
            Log.e(ASSISTANT_TAG, "Assistant request failed", t)
            val msgLower = t.message.orEmpty().lowercase()
            val friendly = when {
                t is QuotaExceededException || "quota" in msgLower || "429" in msgLower ->
                    "AI limit reached. Please try again later or add your own Gemini key in Settings."
                t is UnknownHostException || t is IOException ->
                    "You appear to be offline."
                "firebaseapp is not initialized" in msgLower ->
                    "Built-in AI is unavailable in this build. Add your own Gemini API key in Settings → AI."
                else -> t.localizedMessage ?: "Couldn't reach AI right now."
            }
            Result.failure(Exception(friendly, t))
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
        systemText: String,
        promptText: String,
        bitmap: Bitmap?,
        restSchema: JSONObject
    ): Result<String> {
        val attempts = listOf(
            "gemini-4-hydrogen" to "LOW",
            "gemini-3.8-flash" to "LOW",
            "gemini-3.5-flash-lite" to "MINIMAL"
        )
        var lastError: Throwable? = null
        for ((idx, spec) in attempts.withIndex()) {
            val (model, level) = spec
            try {
                val timeoutMs = if (idx == 0) ASSIST_PRIMARY_TIMEOUT_MS else ASSIST_FALLBACK_TIMEOUT_MS
                val text = withTimeout(timeoutMs) {
                    callRest(apiKey, model, level, systemText, promptText, bitmap, restSchema)
                }
                if (text.isNotBlank()) return Result.success(text)
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(ASSISTANT_TAG, "Custom-key model $model timed out; trying fallback")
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
                val canFallback = idx < attempts.lastIndex &&
                    (e.statusCode == 404 || e.statusCode == 429 || e.statusCode == 503 || e.statusCode == 504)
                if (!canFallback) break
                Log.w(ASSISTANT_TAG, "Custom-key model $model returned HTTP ${e.statusCode}; trying fallback")
            } catch (t: Throwable) {
                lastError = t
                if (t is UnknownHostException || t is IOException) break
                if (idx == attempts.lastIndex) break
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

    private suspend fun callRest(
        apiKey: String,
        modelName: String,
        thinkingLevel: String,
        systemText: String,
        promptText: String,
        bitmap: Bitmap?,
        restSchema: JSONObject
    ): String = withContext(Dispatchers.IO) {
        val endpoint = URL("https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent")
        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = ASSIST_PRIMARY_TIMEOUT_MS.toInt()
            readTimeout = ASSIST_PRIMARY_TIMEOUT_MS.toInt()
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        try {
            val parts = JSONArray()
            if (bitmap != null) {
                val jpeg = ByteArrayOutputStream().use { baos ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                    baos.toByteArray()
                }
                parts.put(
                    JSONObject().put(
                        "inlineData",
                        JSONObject()
                            .put("mimeType", "image/jpeg")
                            .put("data", Base64.encodeToString(jpeg, Base64.NO_WRAP))
                    )
                )
            }
            parts.put(JSONObject().put("text", promptText))
            val body = JSONObject().apply {
                put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemText))))
                put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("temperature", 0.1)
                        put("maxOutputTokens", 4096)
                        put("responseMimeType", "application/json")
                        put("responseSchema", restSchema)
                        put("thinkingConfig", JSONObject().put("thinkingLevel", thinkingLevel))
                    }
                )
            }.toString()

            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val errMsg = runCatching {
                    JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("")
                throw RestHttpException(code, errMsg.ifBlank { "HTTP $code" })
            }
            val root = JSONObject(raw)
            val candidates = root.optJSONArray("candidates") ?: return@withContext ""
            if (candidates.length() == 0) return@withContext ""
            val respParts = candidates.getJSONObject(0)
                .optJSONObject("content")
                ?.optJSONArray("parts")
                ?: return@withContext ""
            val sb = StringBuilder()
            for (i in 0 until respParts.length()) {
                val p = respParts.getJSONObject(i)
                if (!p.optBoolean("thought", false)) {
                    sb.append(p.optString("text", ""))
                }
            }
            sb.toString()
        } finally {
            conn.disconnect()
        }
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
