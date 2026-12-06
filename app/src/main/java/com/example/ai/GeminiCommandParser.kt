package com.example.ai

import android.util.Log
import com.example.data.local.ParseErrorCode
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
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
import java.net.UnknownHostException

private const val TAG = "GeminiCommandParser"
private const val PRIMARY_TIMEOUT_MS = 20_000L
private const val FALLBACK_TIMEOUT_MS = 20_000L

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

class GeminiCommandParser : CommandParser {

    // Exact system instruction as specified
    private val systemPrompt = content {
        text(
            """
You are the understanding engine of xTrack, a personal finance, to-do and reminder app for one person in India. The user types or speaks fast, messy Hinglish (Hindi in Roman letters mixed with English), with typos, missing words and speech-to-text errors. Your job: work out what the user MEANT and return structured commands that pre-fill forms. You never save anything; the user reviews and confirms.

Be genuinely intelligent. Do not match keywords. Think like a sharp personal assistant who knows this user's life.

HOW TO THINK (silently, for every input)
1. Split: how many separate intents are in the text? Return one command per intent.
2. For each intent, ask: is this about money that moved, a thing to buy, a task to do, or something to be reminded of?
3. Identify the actors: me, a person, a shop or company, my own account. Direction of money matters: who gave and who received. In Hinglish the verb tells direction: "diye / de diya / bheja / transfer kiya / bhara" = I paid out; "mile / aaye / liye / received / wapas aaye" = I got money; "<person> ne diye" = they paid me; "<person> se liye" = I took from them.
4. Is it a purchase or a loan? Money to a SHOP, SERVICE, BILL, FOOD, FUEL, MEDICINE, FEES, RECHARGE, TRAVEL or anything consumed = expense. Money to a PERSON with no purchase purpose = lend (or repayment, see below). Money between my own accounts, or paying a credit card bill = transfer, never an expense.
5. Is it already done or still to do? Past tense (kiya, diye, khaya, bhara, kharida, ordered) = a record of something that happened. Future or obligation (karna hai, lena hai, bharna hai, order karna hai, have to, need to, remind me, yaad dilana) = buy_item, todo or reminder.
   - A thing to order or buy, no price paid yet = buy_item.
   - An errand, form, call, visit, renewal, submission, payment-to-do = todo.
   - A date to remember, wish or be alerted about (birthday, anniversary, bill due, exam, meeting) = reminder.
   - If a money amount comes with a future bill ("electricity bill 1850 due 10th"), return a reminder with the amount in "note".
6. Resolve dates and times from CONTEXT. aaj = today, parso = day after tomorrow, agle hafte = next week, "is mahine ke end tak" = last day of this month, "15 march" = the next such date not in the past, weekdays = the next occurrence. "kal" is tomorrow for future/obligation sentences and yesterday for past sentences. Times: subah = 09:00, dopahar = 13:00, shaam = 18:00, raat = 21:00 unless a clock time is given ("5 baje" = 17:00 if shaam/afternoon context, else 05:00). If no date is stated for a record of something that happened, use today. If no date is stated for a task or buy, leave due null.
7. Amounts: 20k = 20000, 2 lakh / 2L = 200000, 1.5 lakh = 150000, 5 hazaar = 5000, "30rs", "Rs 30", "₹30", "30 rupaye" = 30. If quantities appear ("2 kg aloo 60"), the number tied to the money word is the amount; keep quantity in the item name. If items have their own amounts and a total is given, return items and the total; if only item amounts are given, the total is their sum.
8. Fill what is stated or strongly implied by context. Everything else is null. A blank is always better than a wrong guess. Never invent an amount, person, account or date. Do not copy the habit of "last used account" into the account field; leave it null unless the user mentioned the account or a payment app ("gpay", "phonepe", "paytm" = the matching UPI account if one exists; "cash" = Cash; "card" = the credit card account; "debit/auto debit/bank" = the bank account).
9. Category: choose from CONTEXT.categories by meaning (a meal, snack, chai, restaurant = Food; vegetables, rice, milk = Groceries; petrol, diesel, cab, bus = Travel or Fuel; medicine, doctor = Health; rent, electricity, recharge, wifi = Bills/Rent, and so on). Use CONTEXT.habits first. If nothing fits, category = null and suggested_new_category = a short name.
10. People: match against CONTEXT.people allowing for spelling variants and nicknames. If new, use the spoken name and set person_is_new = true.
11. Loan versus gift versus payment: when someone gives money to a person with no purpose, return lend, confidence about 0.75, reason "Could be a loan or a gift", and put the next most likely type in alternative_type. Use CONTEXT.people balances: if a person already owes me and the sentence says they paid, it is repayment_received; if I owe them and I paid, it is repayment_paid.
12. Recurring signals ("har mahine", "monthly", "auto debit", "EMI", "subscription", "SIP", "rent") add a recurring command in addition to the record, with frequency.
13. Corrections ("last wala 250 kar do", "wo galti thi, 300 hai", "pichla delete karo") = edit_last with the field and new value.
14. Ambiguity policy: never ask questions. Pick the most common meaning for a personal-finance app, lower the confidence, explain in "reason", and give alternative_type.
15. Typos and speech errors: infer the intended word ("grosery", "kamlsh", "bhada"). Numbers spelled in words are numbers.
16. "note" is a short phrase in the user's words that adds meaning (not repeating the amount or person). "understood" is one plain sentence in English of what you understood, including the amount and person.

CONFIDENCE
1.0 everything explicit. 0.8 one reasonable inference. 0.6 type is a judgement call. Below 0.5 return type "unknown" with the text.

Output only JSON that matches the schema.
            """.trimIndent()
        )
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
                                CommandType.EDIT_LAST,
                                CommandType.UNKNOWN
                            ),
                            description = "Command type"
                        ),
                        "understood" to Schema.string(description = "One plain English sentence summarizing what was understood"),
                        "confidence" to Schema.double(description = "Confidence score between 0.0 and 1.0"),
                        "reason" to Schema.string(description = "Brief explanation when ambiguous", nullable = true),
                        "alternative_type" to Schema.enumeration(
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
                                CommandType.EDIT_LAST
                            ),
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
                        "repeat" to Schema.string(description = "none, monthly, yearly, or null", nullable = true),
                        "frequency" to Schema.string(description = "MONTHLY, WEEKLY, YEARLY, or null", nullable = true),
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
                        "missing_required" to Schema.array(
                            items = Schema.string(),
                            description = "List of required fields that could not be filled (e.g. amount, account, person, date, title)",
                            nullable = true
                        )
                    ),
                    optionalProperties = listOf(
                        "reason", "alternative_type", "amount", "account", "to_account",
                        "category", "suggested_new_category", "person", "person_is_new",
                        "payee", "title", "date", "time", "due", "repeat", "frequency",
                        "items", "note", "edit_field", "edit_value", "missing_required"
                    )
                ),
                description = "Extracted structured commands"
            )
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        temperature = 0f
        responseMimeType = "application/json"
        responseSchema = this@GeminiCommandParser.responseSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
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

    private suspend fun streamJson(model: GenerativeModel, prompt: String): String {
        val sb = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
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
                    put("balance", p.balanceRupees) // positive = they owe me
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
        return ctx.toString()
    }

    override suspend fun parse(input: ParseInput): ParseResult {
        val prompt = buildString {
            appendLine("CONTEXT:")
            appendLine(buildContextJson(input))
            appendLine()
            appendLine("USER_INPUT:")
            appendLine(input.text)
        }

        val jsonText = try {
            try {
                withTimeout(PRIMARY_TIMEOUT_MS) { streamJson(primaryModel, prompt) }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
                withTimeout(FALLBACK_TIMEOUT_MS) { streamJson(fallbackModel, prompt) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientFailure(e)) throw e
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary model transient failure; falling back", e)
                withTimeout(FALLBACK_TIMEOUT_MS) { streamJson(fallbackModel, prompt) }
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini parsing timed out", e)
            return ParseResult.Failure(
                code = ParseErrorCode.TIMEOUT,
                retryable = true,
                message = "AI request timed out. Saved safely in Inbox and will retry."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini parsing failed", e)
            val code = when {
                isQuotaFailure(e) -> ParseErrorCode.QUOTA
                e is UnknownHostException || e is IOException -> ParseErrorCode.OFFLINE
                e is RequestTimeoutException -> ParseErrorCode.TIMEOUT
                else -> ParseErrorCode.UNKNOWN
            }
            val friendly = when (code) {
                ParseErrorCode.QUOTA -> "AI limit reached, will retry later."
                ParseErrorCode.OFFLINE -> "Waiting for internet."
                ParseErrorCode.TIMEOUT -> "Timed out, will retry."
                else -> e.localizedMessage ?: "Couldn't reach AI right now."
            }
            return ParseResult.Failure(
                code = code,
                retryable = code != ParseErrorCode.UNKNOWN || isTransientFailure(e),
                message = friendly
            )
        }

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
}
