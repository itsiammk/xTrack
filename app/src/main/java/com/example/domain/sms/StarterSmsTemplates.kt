package com.example.domain.sms

import com.example.data.local.ParseTemplateEntity
import com.example.data.local.SmsPaymentMode
import com.example.data.local.TemplateCreator

/**
 * Starter on-device regex templates for major Indian banks and UPI apps.
 * Uses strictly positional capture groups (1), (2), ... so Android API 24+ is supported cleanly.
 */
object StarterSmsTemplates {

    const val CURRENT_STARTER_VERSION = 2

    private fun tpl(
        senderPattern: String,
        regex: String,
        map: Map<String, String>,
        bank: String,
        qualityScore: Int = 44
    ): ParseTemplateEntity {
        val fullMap = HashMap(map).apply {
            put("bank", bank)
            put("quality", qualityScore.toString())
        }
        val label = map["label"] ?: bank
        val key = "starter:${senderPattern.lowercase().replace('|', '_')}:${label.lowercase().replace(Regex("[^a-z0-9]+"), "_")}"
        return ParseTemplateEntity(
            senderPattern = senderPattern,
            regex = regex,
            fieldMap = SmsFieldMapCodec.encode(fullMap),
            createdBy = TemplateCreator.STARTER,
            version = CURRENT_STARTER_VERSION,
            isEnabled = true,
            templateKey = key
        )
    }

    fun defaults(): List<ParseTemplateEntity> = listOf(
        // ---------------- UNION BANK OF INDIA (UBOI / UNIONB) ----------------
        tpl(
            senderPattern = "UBOI|UNIONB",
            regex = "(?is)A/c\\s*(?:No\\.?\\s*)?[Xx*]+(\\d{4})\\s+(debited|credited)\\s+(?:by|for|with)?\\s*(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+(?:on\\s+)?([0-9]{1,2}[/-][0-9A-Za-z]{2,3}[/-][0-9]{2,4}(?:\\s+[0-9:]{4,8})?)\\s*(?:by|via|towards|to|from)?\\s*(?:UPI|IMPS|NEFT)?\\s*(?:Ref(?:\\s*No\\.?)?\\s*([A-Za-z0-9]{6,22}))?.*?(?:(?:Avl|Avbl|Available)\\s*Bal(?:ance)?\\s*(?:is|:)?\\s*(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?))?",
            map = mapOf(
                "accountLast4" to "1",
                "direction" to "2",
                "amount" to "3",
                "dateTime" to "4",
                "upiRef" to "5",
                "balance" to "6",
                "label" to "Union Bank A/c txn"
            ),
            bank = "Union Bank",
            qualityScore = 45
        ),
        tpl(
            senderPattern = "UBOI|UNIONB",
            regex = "(?is)(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+(debited|credited)\\s+(?:from|to)\\s+(?:your\\s+)?A/c\\s*[Xx*]+(\\d{4})\\s*(?:on\\s+([0-9]{1,2}[/-][0-9A-Za-z]{2,3}[/-][0-9]{2,4}))?.*?(?:(?:to|from|by)\\s+([A-Za-z0-9 .@&_-]{2,40}?))?(?:\\s*(?:UPI\\s*)?Ref(?:\\s*No\\.?)?[:\\s]*([A-Za-z0-9]{6,22}))?.*?(?:(?:Bal|Avl\\s*Bal)[:\\s]*(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?))?",
            map = mapOf(
                "amount" to "1",
                "direction" to "2",
                "accountLast4" to "3",
                "dateTime" to "4",
                "merchant" to "5",
                "upiRef" to "6",
                "balance" to "7",
                "label" to "Union Bank amount-first"
            ),
            bank = "Union Bank",
            qualityScore = 43
        ),

        // ---------------- STATE BANK OF INDIA (SBI / SBICRD / ATMSBI) ----------------
        tpl(
            senderPattern = "SBI|SBIPSG|SBIINB|CBSSBI|ATMSBI",
            regex = "(?is)Dear\\s+UPI\\s+user\\s+A/C\\s*[Xx*]*(\\d{4})\\s+(debited|credited)\\s+by\\s*(?:Rs\\.?|INR|₹)?\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+on\\s+(?:date\\s+)?([0-9]{1,2}[A-Za-z]{3}[0-9]{2,4}|[0-9]{1,2}[/-][0-9A-Za-z]{2,3}[/-][0-9]{2,4})\\s+(?:trf\\s+to|transfer\\s+to|from)\\s+([A-Za-z0-9 .@&_-]{2,45}?)\\s+Ref(?:no|erence|\\s*No)?\\s*([A-Za-z0-9]{6,22})",
            map = mapOf(
                "accountLast4" to "1",
                "direction" to "2",
                "amount" to "3",
                "dateTime" to "4",
                "merchant" to "5",
                "upiRef" to "6",
                "fixedMode" to SmsPaymentMode.UPI,
                "label" to "SBI UPI alert"
            ),
            bank = "SBI",
            qualityScore = 45
        ),
        tpl(
            senderPattern = "SBI|ATMSBI|SBIINB",
            regex = "(?is)Your\\s+A/C\\s*[Xx*]*(\\d{4})\\s+(?:has\\s+)?(debited|credited)\\s+(?:with|by|for)\\s*(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+on\\s+([0-9]{1,2}[/-][0-9A-Za-z]{2,3}[/-][0-9]{2,4}).*?(?:Avl\\s*Bal\\s*(?:is)?\\s*(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?))?",
            map = mapOf(
                "accountLast4" to "1",
                "direction" to "2",
                "amount" to "3",
                "dateTime" to "4",
                "balance" to "5",
                "label" to "SBI A/c alert"
            ),
            bank = "SBI",
            qualityScore = 44
        ),
        tpl(
            senderPattern = "SBICRD|SBI",
            regex = "(?is)(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+(?:was\\s+)?spent\\s+on\\s+(?:your\\s+)?SBI\\s+(?:Credit\\s+)?Card\\s+(?:ending\\s+(?:with\\s+)?)?[Xx*]*(\\d{4})\\s+at\\s+([A-Za-z0-9 .@&*_-]{2,45}?)\\s+on\\s+([0-9]{1,2}[/-][0-9A-Za-z]{2,3}[/-][0-9]{2,4})",
            map = mapOf(
                "amount" to "1",
                "accountLast4" to "2",
                "merchant" to "3",
                "dateTime" to "4",
                "fixedDirection" to SmsDirection.DEBIT,
                "fixedMode" to SmsPaymentMode.CARD,
                "label" to "SBI Card spend"
            ),
            bank = "SBI Card",
            qualityScore = 45
        ),

        // ---------------- HDFC BANK & CREDIT CARD ----------------
        tpl(
            senderPattern = "HDFC|HDFCBK|HDFCCC",
            regex = "(?is)Sent\\s+(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+From\\s+HDFC\\s+Bank\\s+A/C\\s*[Xx*]*(\\d{4})\\s+To\\s+([A-Za-z0-9 .@&_-]{2,45}?)\\s+On\\s+([0-9]{1,2}[/-][0-9]{1,2}[/-][0-9]{2,4}).*?Ref\\s*([A-Za-z0-9]{6,22})",
            map = mapOf(
                "amount" to "1",
                "accountLast4" to "2",
                "merchant" to "3",
                "dateTime" to "4",
                "upiRef" to "5",
                "fixedDirection" to SmsDirection.DEBIT,
                "fixedMode" to SmsPaymentMode.UPI,
                "label" to "HDFC UPI Sent"
            ),
            bank = "HDFC Bank",
            qualityScore = 45
        ),
        tpl(
            senderPattern = "HDFC|HDFCBK",
            regex = "(?is)(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+(debited|credited)\\s+(?:from|to)\\s+(?:HDFC\\s+Bank\\s+)?A/c\\s*[Xx*]*(\\d{4})\\s+on\\s+([0-9]{1,2}[/-][0-9A-Za-z]{2,3}[/-][0-9]{2,4})\\s*(?:to\\s+VPA\\s+([A-Za-z0-9.@_-]+)|by\\s+([A-Za-z0-9 .@&_-]{2,40}?))?(?:\\s*\\(?(?:UPI\\s*)?Ref\\s*(?:No\\.?)?[:\\s]*([A-Za-z0-9]{6,22})\\)?)?",
            map = mapOf(
                "amount" to "1",
                "direction" to "2",
                "accountLast4" to "3",
                "dateTime" to "4",
                "merchant" to "5,6",
                "upiRef" to "7",
                "label" to "HDFC Bank A/c txn"
            ),
            bank = "HDFC Bank",
            qualityScore = 44
        ),
        tpl(
            senderPattern = "HDFC|HDFCBK|HDFCCC",
            regex = "(?is)Spent\\s+(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+On\\s+HDFC\\s+Bank\\s+Card\\s+[Xx*]*(\\d{4})\\s+At\\s+([A-Za-z0-9 .@&*_-]{2,45}?)\\s+On\\s+([0-9]{4}-[0-9]{2}-[0-9]{2}:[0-9]{2}:[0-9]{2}:[0-9]{2}|[0-9]{1,2}[/-][0-9A-Za-z]{2,3}[/-][0-9]{2,4}).*?(?:Avl\\s*Lmt\\s*(?:is)?\\s*(?:Rs\\.?|INR|₹)?\\s*([\\d,]+(?:\\.\\d{1,2})?))?",
            map = mapOf(
                "amount" to "1",
                "accountLast4" to "2",
                "merchant" to "3",
                "dateTime" to "4",
                "creditLimit" to "5",
                "fixedDirection" to SmsDirection.DEBIT,
                "fixedMode" to SmsPaymentMode.CARD,
                "label" to "HDFC Card spend"
            ),
            bank = "HDFC Card",
            qualityScore = 45
        ),

        // ---------------- ICICI BANK & CREDIT CARD ----------------
        tpl(
            senderPattern = "ICICI|ICICIB|ICICIC",
            regex = "(?is)ICICI\\s+Bank\\s+Acct\\s+[Xx*]*(\\d{4})\\s+(debited|credited)\\s+(?:for|with)\\s*(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+on\\s+([0-9]{1,2}-[A-Za-z]{3}-[0-9]{2,4});\\s*([A-Za-z0-9 .@&*_-]{2,45}?)\\s+(?:credited|debited)\\.\\s*(?:UPI[:\\s]*([A-Za-z0-9]{6,22}))?",
            map = mapOf(
                "accountLast4" to "1",
                "direction" to "2",
                "amount" to "3",
                "dateTime" to "4",
                "merchant" to "5",
                "upiRef" to "6",
                "label" to "ICICI Bank Acct alert"
            ),
            bank = "ICICI Bank",
            qualityScore = 45
        ),
        tpl(
            senderPattern = "ICICI|ICICIB|ICICIC",
            regex = "(?is)(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+spent\\s+(?:using|on)\\s+ICICI\\s+Bank\\s+Card\\s+[Xx*]*(\\d{4})\\s+on\\s+([0-9]{1,2}-[A-Za-z]{3}-[0-9]{2,4})\\s+(?:at|on)\\s+([A-Za-z0-9 .@&*_-]{2,45}?)(?:\\.|Avl\\s*Limit)",
            map = mapOf(
                "amount" to "1",
                "accountLast4" to "2",
                "dateTime" to "3",
                "merchant" to "4",
                "fixedDirection" to SmsDirection.DEBIT,
                "fixedMode" to SmsPaymentMode.CARD,
                "label" to "ICICI Card spend"
            ),
            bank = "ICICI Card",
            qualityScore = 45
        ),

        // ---------------- AXIS BANK ----------------
        tpl(
            senderPattern = "AXIS|AXISBK",
            regex = "(?is)(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+(debited|credited)\\s+(?:from|to)\\s+(?:your\\s+)?(?:Axis\\s+Bank\\s+)?A/c\\s*(?:no\\.?\\s*)?[Xx*]*(\\d{4})\\s+on\\s+([0-9]{1,2}[/-][0-9]{1,2}[/-][0-9]{2,4}(?:\\s+[0-9:]{4,8})?)\\s*(?:by|via|at|to)?\\s*(?:UPI/[^/]+/([A-Za-z0-9]{6,22})/([A-Za-z0-9 .@&_-]{2,40})|([A-Za-z0-9 .@&_-]{2,40}))?",
            map = mapOf(
                "amount" to "1",
                "direction" to "2",
                "accountLast4" to "3",
                "dateTime" to "4",
                "upiRef" to "5",
                "merchant" to "6,7",
                "label" to "Axis Bank A/c alert"
            ),
            bank = "Axis Bank",
            qualityScore = 44
        ),
        tpl(
            senderPattern = "AXIS|AXISBK",
            regex = "(?is)Spent\\s+(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+on\\s+Axis\\s+Bank\\s+Card\\s+(?:no\\.?\\s*)?[Xx*]*(\\d{4})\\s+at\\s+([A-Za-z0-9 .@&*_-]{2,45}?)\\s+on\\s+([0-9]{1,2}[/-][0-9]{1,2}[/-][0-9]{2,4})",
            map = mapOf(
                "amount" to "1",
                "accountLast4" to "2",
                "merchant" to "3",
                "dateTime" to "4",
                "fixedDirection" to SmsDirection.DEBIT,
                "fixedMode" to SmsPaymentMode.CARD,
                "label" to "Axis Card spend"
            ),
            bank = "Axis Card",
            qualityScore = 45
        ),

        // ---------------- PAYTM ----------------
        tpl(
            senderPattern = "PAYTM|PYTM|PAYTMB",
            regex = "(?is)(?:Paid|Sent)\\s+(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+to\\s+([A-Za-z0-9 .@&_-]{2,45}?)\\s+(?:from|via)\\s+(?:Paytm\\s+)?(?:Bank\\s+)?(?:A/c\\s*[Xx*]*(\\d{4}))?.*?(?:UPI\\s*Ref(?:\\s*No\\.?)?[:\\s]*([A-Za-z0-9]{6,22}))?",
            map = mapOf(
                "amount" to "1",
                "merchant" to "2",
                "accountLast4" to "3",
                "upiRef" to "4",
                "fixedDirection" to SmsDirection.DEBIT,
                "fixedMode" to SmsPaymentMode.UPI,
                "label" to "Paytm UPI Paid"
            ),
            bank = "Paytm",
            qualityScore = 44
        ),
        tpl(
            senderPattern = "PAYTM|PYTM|PAYTMB",
            regex = "(?is)Received\\s+(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+from\\s+([A-Za-z0-9 .@&_-]{2,45}?)\\s+(?:in|to)\\s+(?:your\\s+)?(?:Paytm\\s+)?(?:A/c\\s*[Xx*]*(\\d{4}))?.*?(?:UPI\\s*Ref(?:\\s*No\\.?)?[:\\s]*([A-Za-z0-9]{6,22}))?",
            map = mapOf(
                "amount" to "1",
                "merchant" to "2",
                "accountLast4" to "3",
                "upiRef" to "4",
                "fixedDirection" to SmsDirection.CREDIT,
                "fixedMode" to SmsPaymentMode.UPI,
                "label" to "Paytm UPI Received"
            ),
            bank = "Paytm",
            qualityScore = 44
        ),

        // ---------------- PHONEPE ----------------
        tpl(
            senderPattern = "PHONEPE|PHPE|PHNP",
            regex = "(?is)(?:Paid|Sent)\\s+(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+to\\s+([A-Za-z0-9 .@&_-]{2,45}?)\\s+(?:using|via|on)\\s+PhonePe.*?(?:UPI\\s*Ref(?:\\s*No\\.|\\s*ID)?[:\\s]*([A-Za-z0-9]{6,22}))?",
            map = mapOf(
                "amount" to "1",
                "merchant" to "2",
                "upiRef" to "3",
                "fixedDirection" to SmsDirection.DEBIT,
                "fixedMode" to SmsPaymentMode.UPI,
                "label" to "PhonePe Paid"
            ),
            bank = "PhonePe",
            qualityScore = 43
        ),
        tpl(
            senderPattern = "PHONEPE|PHPE|PHNP",
            regex = "(?is)Received\\s+(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+from\\s+([A-Za-z0-9 .@&_-]{2,45}?)\\s+(?:via|on)\\s+PhonePe.*?(?:UPI\\s*Ref(?:\\s*No\\.|\\s*ID)?[:\\s]*([A-Za-z0-9]{6,22}))?",
            map = mapOf(
                "amount" to "1",
                "merchant" to "2",
                "upiRef" to "3",
                "fixedDirection" to SmsDirection.CREDIT,
                "fixedMode" to SmsPaymentMode.UPI,
                "label" to "PhonePe Received"
            ),
            bank = "PhonePe",
            qualityScore = 43
        ),

        // ---------------- GOOGLE PAY ----------------
        tpl(
            senderPattern = "GPAY|GOOGLP|GOOGLEPAY",
            regex = "(?is)(?:Paid|Sent)\\s+(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+to\\s+([A-Za-z0-9 .@&_-]{2,45}?)\\s+(?:via|on|using)\\s+(?:Google\\s*Pay|GPay).*?(?:UPI\\s*(?:Ref|transaction\\s*ID)?[:\\s]*([A-Za-z0-9]{6,22}))?",
            map = mapOf(
                "amount" to "1",
                "merchant" to "2",
                "upiRef" to "3",
                "fixedDirection" to SmsDirection.DEBIT,
                "fixedMode" to SmsPaymentMode.UPI,
                "label" to "Google Pay Sent"
            ),
            bank = "Google Pay",
            qualityScore = 43
        ),
        tpl(
            senderPattern = "GPAY|GOOGLP|GOOGLEPAY",
            regex = "(?is)([A-Za-z0-9 .@&_-]{2,45}?)\\s+paid\\s+you\\s+(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?).*?(?:Google\\s*Pay|GPay).*?(?:UPI\\s*(?:Ref|transaction\\s*ID)?[:\\s]*([A-Za-z0-9]{6,22}))?",
            map = mapOf(
                "merchant" to "1",
                "amount" to "2",
                "upiRef" to "3",
                "fixedDirection" to SmsDirection.CREDIT,
                "fixedMode" to SmsPaymentMode.UPI,
                "label" to "Google Pay Received"
            ),
            bank = "Google Pay",
            qualityScore = 43
        ),

        // ---------------- GENERIC INDIAN BANK / CARD FALLBACKS ----------------
        tpl(
            senderPattern = "*",
            regex = "(?is)(?:A/c|Acct|Account)\\s*(?:No\\.?\\s*)?[Xx*]*(\\d{4})\\s+(?:is\\s+|has\\s+been\\s+)?(debited|credited|withdrawn)\\s+(?:by|for|with|of)?\\s*(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)(?:\\s+on\\s+([0-9]{1,2}[/-][0-9A-Za-z]{2,3}[/-][0-9]{2,4}))?.*?(?:(?:to|at|from|by|towards|via)\\s+([A-Za-z0-9 .@&_-]{2,40}?))?(?:\\s*(?:UPI\\s*)?Ref(?:\\s*No\\.?)?[:\\s]*([A-Za-z0-9]{6,22}))?.*?(?:(?:Avl|Avbl|Available)\\s*Bal(?:ance)?[:\\s]*(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?))?",
            map = mapOf(
                "accountLast4" to "1",
                "direction" to "2",
                "amount" to "3",
                "dateTime" to "4",
                "merchant" to "5",
                "upiRef" to "6",
                "balance" to "7",
                "label" to "Generic Bank A/c"
            ),
            bank = "Bank",
            qualityScore = 40
        ),
        tpl(
            senderPattern = "*",
            regex = "(?is)(?:Rs\\.?|INR|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+(?:was\\s+)?(debited|credited|spent|paid|withdrawn)\\s+(?:from|on|to|via)\\s+(?:.*?[Xx*]+(\\d{4}))?(?:.*?(?:at|to|from)\\s+([A-Za-z0-9 .@&*_-]{2,40}?))?(?:\\s+on\\s+([0-9]{1,2}[/-][0-9A-Za-z]{2,3}[/-][0-9]{2,4}))?.*?(?:Ref(?:\\s*No\\.?)?[:\\s]*([A-Za-z0-9]{6,22}))?",
            map = mapOf(
                "amount" to "1",
                "direction" to "2",
                "accountLast4" to "3",
                "merchant" to "4",
                "dateTime" to "5",
                "upiRef" to "6",
                "label" to "Generic INR Txn"
            ),
            bank = "Bank",
            qualityScore = 38
        )
    )
}
