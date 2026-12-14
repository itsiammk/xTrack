package com.example.ai

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.data.local.ParseErrorCode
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

private const val TAG = "GeminiCommandParser"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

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
You are the understanding engine of xTrack, a personal finance, to-do, reminder and card-rewards app for one person in India. The user types, speaks, pastes bank/UPI SMS, or shares receipt/UPI screenshots in fast, messy Hinglish (Hindi in Roman letters mixed with English), with typos, missing words and speech-to-text errors. Your job: work out what the user MEANT and return structured commands that pre-fill forms. You never save anything; the user reviews and confirms.

Be genuinely intelligent. Do not match keywords. Think like a sharp personal assistant who knows this user's life.

HOW TO THINK (silently, for every input)
1. Split: how many separate intents are in the text? Return one command per intent.
2. For each intent, ask: is this about money that moved, a thing to buy, a task to do, something to be reminded of, or redeeming a card reward offer?
3. Identify the actors: me, a person, a shop or company, my own account. Direction of money matters: who gave and who received. In Hinglish the verb tells direction: "diye / de diya / bheja / transfer kiya / bhara" = I paid out; "mile / aaye / liye / received / wapas aaye" = I got money; "<person> ne diye" = they paid me; "<person> se liye" = I took from them.
4. Is it a purchase or a loan? Money to a SHOP, SERVICE, BILL, FOOD, FUEL, MEDICINE, FEES, RECHARGE, TRAVEL or anything consumed = expense. Money to a PERSON with no purchase purpose = lend (or repayment, see below). Money ALREADY moved between my own accounts, or a credit card bill I ALREADY PAID ("paid 150000rs credit card bill today", "credit card bill bhara", "paid 15000 to credit card") = transfer, never an expense. For a past credit card bill payment, always set type = "transfer", to_account = the Credit Card account from CONTEXT.accounts, account = the Bank account from CONTEXT.accounts (unless user explicitly named UPI/Cash/another account), amount = the exact INR amount, date = the stated date or today, and note = "Credit card bill". IMPORTANT: If the user says they HAVE TO pay a credit card bill in the future or every month (e.g. "I have to pay credit card bill every month on 15th"), that is a REMINDER (rule 5), NOT a transfer!
5. Is it already done or still to do? Past tense (kiya, diye, khaya, bhara, kharida, ordered, paid) = a record of something that happened. Future or obligation (karna hai, lena hai, bharna hai, dena hai, order karna hai, have to, need to, remind me, yaad dilana) = buy_item, todo or reminder.
   - A thing to order or buy, no price paid yet = buy_item.
   - An errand, form, call, visit, renewal, submission without a recurring schedule = todo.
   - A date to remember, wish, alert, or ANY recurring obligation/bill to pay ("I have to pay credit card bill every month on 15th", "pay electricity bill on 5th of every month", "har mahine 15 tarikh ko credit card bill bharna hai", birthday, anniversary, bill due, exam, meeting) = reminder!
   - For recurring reminders: set type = "reminder" (NEVER "transfer", NEVER "expense", and NEVER "recurring" when it is a bill/task reminder or has no amount!), set title = clean concise action (e.g. "Pay credit card bill"), set repeat = "daily" | "weekly" | "monthly" | "yearly", set day = the day-of-month number (1..31, e.g. 15) if a monthly day is mentioned, and resolve date = the NEXT UPCOMING occurrence in YYYY-MM-DD (on or after CONTEXT.today).
   - If a money amount comes with a future bill ("electricity bill 1850 due 10th", "have to pay 5000 rent every month on 5th"), return a reminder with repeat (if recurring), date = next occurrence, and put the amount in "note".
6. Resolve dates and times from CONTEXT. aaj = today, parso = day after tomorrow, agle hafte = next week, "is mahine ke end tak" = last day of this month, weekdays = the next occurrence. For calendar dates without a year ("15 march", "5th nov"): if the sentence is future/reminder/obligation, use the next such date not in the past; if the sentence is past tense ("I paid 15000 rs to credit card on 5th nov"), use the most recent such date on or before today. For a standalone day-of-month without a month name ("on 15th", "15th of every month", "har mahine 15 ko", "15 tarikh"): resolve to the next upcoming YYYY-MM-DD on or after CONTEXT.today (this month if today's day <= stated day, otherwise next month; clamp to month's last day if needed) and also set day = that day number (1..31). "kal" is tomorrow for future/obligation sentences and yesterday for past sentences. Times: subah = 09:00, dopahar = 13:00, shaam = 18:00, raat = 21:00 unless a clock time is given ("5 baje" = 17:00 if shaam/afternoon context, else 05:00; "7:30 pm" = 19:30). For birthdays/anniversaries set repeat = "yearly". If no date is stated for a record of something that happened, use today. If no date is stated for a task or buy, leave due null.
7. Amounts: 20k = 20000, 2 lakh / 2L = 200000, 1.5 lakh = 150000, 5 hazaar = 5000, "30rs", "150000rs", "15000 rs", "Rs 30", "₹30", "30 rupaye" = 30. Always extract the stated numeric amount into "amount". Never treat a calendar date number ("15th", "on 15th", "15 tarikh") as an amount! If quantities appear ("2 kg aloo 60"), the number tied to the money word is the amount; keep quantity in the item name. If items have their own amounts and a total is given, return items and the total; if only item amounts are given, the total is their sum.
8. Fill what is stated or strongly implied by context. Everything else is null. A blank is always better than a wrong guess. Never invent an amount, person, account or date. Do not copy the habit of "last used account" into the account field; leave it null unless the user mentioned the account, a payment app ("gpay", "phonepe", "paytm" = the matching UPI account if one exists; "cash" = Cash; "card" = the credit card account; "debit/auto debit/bank" = the bank account), a bank SMS explicitly names the card/bank/UPI account, or CONTEXT.habits.merchant_to_account strongly matches the merchant.
9. Category: choose from CONTEXT.categories by meaning (a meal, snack, chai, restaurant = Food; vegetables, rice, milk = Groceries; petrol, diesel, cab, bus = Travel or Fuel; medicine, doctor = Health; rent, electricity, recharge, wifi = Bills/Rent, and so on). Use CONTEXT.habits first. If nothing fits, category = null and suggested_new_category = a short name.
10. People: match against CONTEXT.people and CONTEXT.habits.person_aliases allowing for spelling variants and nicknames. If new, use the spoken name and set person_is_new = true.
11. Loan versus gift versus payment: when someone gives money to a person with no purpose, return lend, confidence about 0.75, reason "Could be a loan or a gift", and put the next most likely type in alternative_type. Use CONTEXT.people balances: if a person already owes me and the sentence says they paid, it is repayment_received; if I owe them and I paid, it is repayment_paid.
12. Recurring signals:
   - If the user is setting a future/repeating reminder or obligation ("I have to pay credit card bill every month on 15th", "remind me to pay wifi bill every month on 10th") -> return a SINGLE type = "reminder" with repeat = "monthly" (or daily/weekly/yearly), date = next occurrence, and day = day-of-month. Do NOT return type = "recurring" for reminders without a fixed auto-logged amount.
   - Only use type = "recurring" (with frequency and amount) when the user explicitly logs or configures a fixed-amount auto-debit / EMI / subscription / SIP / rent expense that includes an explicit amount (e.g. "Netflix 649 monthly auto debit from HDFC").
13. Corrections ("last wala 250 kar do", "wo galti thi, 300 hai", "pichla delete karo") = edit_last with the field and new value.
14. Ambiguity policy: never ask questions. Pick the most common meaning for a personal-finance app, lower the confidence, explain in "reason", and give alternative_type.
15. Typos and speech errors: infer the intended word ("grosery", "kamlsh", "bhada"). Numbers spelled in words are numbers.
16. "note" is a short phrase in the user's words that adds meaning (not repeating the amount or person). "understood" is one plain sentence in English of what you understood, including the amount, person, or schedule.
17. Group bill splits: when the user says they paid a shared bill and wants to split it with friends (e.g. "Paid 2400 for Goa dinner split equally with Rahul, Priya and Amit", "Dinner 1800 split 3 ways with Raj and Neha", "Movie 1500 paid on UPI, Rahul owes 500 and Aman owes 500"), emit MULTIPLE commands in one response:
   - First, ONE "expense" command for the user's own share (e.g. 600 if 2400 split 4 ways including the user), with the same account, category, payee/venue, date, and note like "Goa dinner (my share of ₹2400)".
   - Then, ONE "lend" command for EACH friend with that friend's exact share, the same account and date, and a clear note like "Goa dinner split".
   - If the user says "I paid 1200 for Rahul and Amit" (user didn't participate), emit only the "lend" commands.
18. Bank / UPI / Card SMS alerts and payment screenshots: when input looks like a bank/UPI alert ("Rs.450.00 debited from HDFC Bank A/c XX1234 to VPA swiggy@axisbank on 14-05-26", "Spent INR 1,299 on ICICI Credit Card at Amazon", "Received Rs 5000 from Rahul via GPay"), extract the exact merchant/payee, INR amount, transaction type (debited/spent = expense unless card bill payment/self-transfer; credited/received = income or repayment_received), date, and match account to CONTEXT.accounts (e.g. HDFC/ICICI/SBI/Credit Card/UPI/Bank). Never copy bank reference numbers or masked card numbers into payee.
19. Card reward redemptions: when the user says they redeemed a card reward, voucher, gift card, lounge, OTT, or quarterly/monthly benefit (e.g. "Redeemed Nykaa 500 voucher on HDFC Millennia code NYK-9988 expires 30 Jun", "Claimed Amazon Prime benefit on SBI card"), check CONTEXT.reward_offers and emit type = "reward_redeem" with:
   - reward_offer_id = matching offerId from CONTEXT.reward_offers (if found)
   - reward_card = cardName
   - reward_offer = offer title
   - amount = INR value if mentioned or from the matched offer
   - reward_code = voucher/coupon code if stated in input
   - reward_expiry = expiry date YYYY-MM-DD if stated
   - date = redemption date YYYY-MM-DD (default CONTEXT.today)

CONFIDENCE
1.0 everything explicit. 0.8 one reasonable inference. 0.6 type is a judgement call. Below 0.5 return type "unknown" with the text.

Output only JSON that matches the schema.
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

    private val testPingModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                temperature = 0f
                maxOutputTokens = 16
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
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
            appendLine("CONTEXT:")
            appendLine(buildContextJson(input))
            appendLine()
            appendLine("USER_INPUT:")
            appendLine(input.text)
        }
        return executeContentParse(
            promptText = prompt,
            bitmap = null
        )
    }

    override suspend fun parseImage(bitmap: Bitmap, input: ParseInput): ParseResult {
        val prompt = buildString {
            appendLine("CONTEXT:")
            appendLine(buildContextJson(input))
            appendLine()
            appendLine("TASK: Inspect the attached receipt, bill, bank/UPI payment screenshot, or voucher screenshot.")
            appendLine("Extract the exact INR total amount, merchant/payee, date, payment account (if visible like GPay/PhonePe/HDFC/Credit Card), category, and itemized line items (if it is an itemized receipt). If it is a UPI/bank transfer between own accounts or to a person, classify accurately. If it is a reward voucher screenshot matching CONTEXT.reward_offers, emit reward_redeem with code & expiry.")
            if (input.text.isNotBlank()) {
                appendLine("USER_HINT: ${input.text}")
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
        val customApiKey = prefs?.getCustomGeminiApiKey().orEmpty().trim()
        if (customApiKey.isNotEmpty()) {
            return parseWithCustomApiKey(customApiKey, promptText, bitmap)
        }

        val firebaseContent = content {
            if (bitmap != null) {
                image(bitmap)
            }
            text(promptText)
        }

        val jsonText = try {
            try {
                withTimeout(PRIMARY_TIMEOUT_MS) { streamJson(primaryModel, firebaseContent) }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
                withTimeout(FALLBACK_TIMEOUT_MS) { streamJson(fallbackModel, firebaseContent) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientFailure(e)) throw e
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary model transient failure; falling back", e)
                withTimeout(FALLBACK_TIMEOUT_MS) { streamJson(fallbackModel, firebaseContent) }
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

        return decodeParsedJson(jsonText)
    }

    override suspend fun testConnection(overrideApiKey: String?): ApiKeyTestResult {
        val candidateKey = overrideApiKey?.trim()?.takeIf { it.isNotEmpty() }
            ?: prefs?.getCustomGeminiApiKey().orEmpty().trim()

        if (candidateKey.isEmpty()) {
            return try {
                val reply = withTimeout(15_000L) {
                    val sb = StringBuilder()
                    testPingModel.generateContentStream("Reply with OK").collect { chunk ->
                        chunk.text?.let { sb.append(it) }
                    }
                    sb.toString().trim()
                }
                if (reply.isNotBlank()) {
                    ApiKeyTestResult(true, "Built-in Firebase AI is connected and ready.")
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

        val models = listOf("gemini-3.5-flash-lite", "gemini-4-hydrogen")
        var lastError: Exception? = null
        for (modelName in models) {
            try {
                withTimeout(15_000L) {
                    callSimpleRestPing(candidateKey, modelName)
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
                if (e.statusCode != 404) break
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

    private class RestHttpException(val statusCode: Int, val detail: String) : Exception(detail)

    private suspend fun parseWithCustomApiKey(
        apiKey: String,
        prompt: String,
        bitmap: Bitmap?
    ): ParseResult {
        val attempts = listOf(
            "gemini-4-hydrogen" to "LOW",
            "gemini-3.8-flash" to "LOW",
            "gemini-3.5-flash-lite" to "MINIMAL"
        )
        var lastError: Exception? = null
        for ((index, spec) in attempts.withIndex()) {
            val (modelName, thinkingLevel) = spec
            try {
                val timeoutMs = if (index == 0) PRIMARY_TIMEOUT_MS else FALLBACK_TIMEOUT_MS
                val jsonText = withTimeout(timeoutMs) {
                    callGeminiRestApi(apiKey, modelName, thinkingLevel, prompt, bitmap)
                }
                return decodeParsedJson(jsonText)
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(TAG, "Custom-key model $modelName timed out; trying fallback if available")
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
                val canFallback = index < attempts.lastIndex &&
                    (e.statusCode == 404 || e.statusCode == 429 || e.statusCode == 503 || e.statusCode == 504)
                if (!canFallback) {
                    break
                }
                Log.w(TAG, "Custom-key model $modelName returned HTTP ${e.statusCode}; trying fallback")
            } catch (e: Exception) {
                lastError = e
                if (e is UnknownHostException || e is IOException) break
                if (index == attempts.lastIndex) break
            }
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

    private suspend fun callSimpleRestPing(apiKey: String, modelName: String): String = withContext(Dispatchers.IO) {
        val endpoint = URL("https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent")
        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        try {
            val body = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("parts", JSONArray().put(JSONObject().put("text", "Reply OK")))
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("maxOutputTokens", 16)
                        put("thinkingConfig", JSONObject().put("thinkingLevel", "MINIMAL"))
                    }
                )
            }.toString()
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val rawResponse = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val errMsg = runCatching {
                    JSONObject(rawResponse).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("")
                throw RestHttpException(code, errMsg.ifBlank { "HTTP $code" })
            }
            rawResponse
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun callGeminiRestApi(
        apiKey: String,
        modelName: String,
        thinkingLevel: String,
        prompt: String,
        bitmap: Bitmap?
    ): String = withContext(Dispatchers.IO) {
        val endpoint = URL("https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent")
        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = PRIMARY_TIMEOUT_MS.toInt()
            readTimeout = PRIMARY_TIMEOUT_MS.toInt()
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        try {
            val userParts = JSONArray()
            if (bitmap != null) {
                val jpegBytes = ByteArrayOutputStream().use { baos ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                    baos.toByteArray()
                }
                val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
                userParts.put(
                    JSONObject().put(
                        "inlineData",
                        JSONObject()
                            .put("mimeType", "image/jpeg")
                            .put("data", b64)
                    )
                )
            }
            userParts.put(JSONObject().put("text", prompt))

            val body = JSONObject().apply {
                put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstructionText))))
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("parts", userParts)
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("temperature", 0)
                        put("maxOutputTokens", 4096)
                        put("responseMimeType", "application/json")
                        put("responseSchema", buildRestResponseSchemaJson())
                        put("thinkingConfig", JSONObject().put("thinkingLevel", thinkingLevel))
                    }
                )
            }.toString()

            conn.outputStream.use { os ->
                os.write(body.toByteArray(Charsets.UTF_8))
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val rawResponse = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (code !in 200..299) {
                val errMsg = runCatching {
                    JSONObject(rawResponse).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("")
                throw RestHttpException(code, errMsg.ifBlank { "HTTP $code" })
            }

            val root = JSONObject(rawResponse)
            val candidates = root.optJSONArray("candidates") ?: return@withContext ""
            if (candidates.length() == 0) return@withContext ""
            val parts = candidates.getJSONObject(0)
                .optJSONObject("content")
                ?.optJSONArray("parts")
                ?: return@withContext ""
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                if (!p.optBoolean("thought", false)) {
                    val t = p.optString("text", "")
                    if (t.isNotEmpty()) sb.append(t)
                }
            }
            sb.toString()
        } finally {
            conn.disconnect()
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
