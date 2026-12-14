package com.example.ai

import org.json.JSONObject

/**
 * Learned user corrections from Review confirmations, sent back as CONTEXT.habits.
 */
data class UserHabits(
    val personToType: Map<String, String> = emptyMap(),
    val wordToCategory: Map<String, String> = emptyMap(),
    val merchantToCategory: Map<String, String> = emptyMap(),
    val merchantToAccount: Map<String, String> = emptyMap(),
    val categoryToLastAccount: Map<String, String> = emptyMap(),
    val personAliases: Map<String, String> = emptyMap()
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("person_to_type", JSONObject(personToType))
        put("word_to_category", JSONObject(wordToCategory))
        put("merchant_to_category", JSONObject(merchantToCategory))
        put("merchant_to_account", JSONObject(merchantToAccount))
        put("category_to_last_account", JSONObject(categoryToLastAccount))
        put("person_aliases", JSONObject(personAliases))
    }

    fun toJsonString(): String = toJsonObject().toString()

    companion object {
        private const val MAX_PER_BUCKET = 40

        fun fromJsonString(raw: String?): UserHabits {
            if (raw.isNullOrBlank()) return UserHabits()
            return runCatching {
                val root = JSONObject(raw)
                UserHabits(
                    personToType = readStringMap(root.optJSONObject("person_to_type")),
                    wordToCategory = readStringMap(root.optJSONObject("word_to_category")),
                    merchantToCategory = readStringMap(root.optJSONObject("merchant_to_category")),
                    merchantToAccount = readStringMap(root.optJSONObject("merchant_to_account")),
                    categoryToLastAccount = readStringMap(root.optJSONObject("category_to_last_account")),
                    personAliases = readStringMap(root.optJSONObject("person_aliases"))
                )
            }.getOrDefault(UserHabits())
        }

        private fun readStringMap(obj: JSONObject?): Map<String, String> {
            if (obj == null) return emptyMap()
            val out = LinkedHashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k, "").trim()
                if (k.isNotBlank() && v.isNotBlank()) out[k] = v
            }
            return out
        }

        private fun putBounded(map: Map<String, String>, key: String, value: String): Map<String, String> {
            val cleanKey = key.trim()
            val cleanVal = value.trim()
            if (cleanKey.isBlank() || cleanVal.isBlank()) return map
            val mutable = LinkedHashMap(map)
            mutable.remove(cleanKey)
            mutable[cleanKey] = cleanVal
            while (mutable.size > MAX_PER_BUCKET) {
                val firstKey = mutable.keys.firstOrNull() ?: break
                mutable.remove(firstKey)
            }
            return mutable
        }

        private val stopWords = setOf(
            "ka", "ki", "ke", "ko", "se", "me", "ne", "pe", "par", "hai", "tha", "thi", "hua",
            "kiye", "diya", "diye", "liya", "liye", "aaya", "aaye", "mila", "mile", "bhara",
            "the", "and", "for", "from", "with", "paid", "spent", "today", "kal", "aaj", "parso",
            "rs", "inr", "rupaye", "rupees", "lakh", "hazaar", "hazar"
        )

        /**
         * Learns habits from user corrections and confirmed commands in ReviewSheet.
         */
        fun learnFromReview(
            current: UserHabits,
            originalCommands: List<ProposedCommand>,
            confirmedCommands: List<ProposedCommand>,
            rawInputText: String
        ): UserHabits {
            var personMap = current.personToType
            var wordMap = current.wordToCategory
            var merchantCatMap = current.merchantToCategory
            var merchantAccMap = current.merchantToAccount
            var catAccMap = current.categoryToLastAccount
            var aliasMap = current.personAliases

            val origById = originalCommands.associateBy { it.localId }

            for (finalCmd in confirmedCommands) {
                val orig = origById[finalCmd.localId]

                // 1. Person -> usual type & nickname alias corrections
                val person = finalCmd.personName?.trim().orEmpty()
                if (person.isNotBlank()) {
                    val typeChanged = orig != null && orig.type != finalCmd.type
                    val isRelevantType = finalCmd.type in setOf(
                        CommandType.LEND, CommandType.BORROW, CommandType.EXPENSE,
                        CommandType.INCOME, CommandType.REPAYMENT_RECEIVED, CommandType.REPAYMENT_PAID
                    )
                    if (isRelevantType && (typeChanged || !personMap.containsKey(person))) {
                        personMap = putBounded(personMap, person, finalCmd.type)
                    }
                    val origPerson = orig?.personName?.trim().orEmpty()
                    if (origPerson.isNotBlank() && !origPerson.equals(person, ignoreCase = true)) {
                        aliasMap = putBounded(aliasMap, origPerson.lowercase(), person)
                    }
                }

                // 2. Merchant / payee -> category AND merchant -> preferred account
                val category = finalCmd.categoryName?.trim().orEmpty()
                val payee = finalCmd.payee?.trim().orEmpty()
                val account = finalCmd.accountName?.trim().orEmpty()
                if (payee.isNotBlank() && category.isNotBlank()) {
                    merchantCatMap = putBounded(merchantCatMap, payee.lowercase(), category)
                }
                if (payee.isNotBlank() && account.isNotBlank()) {
                    merchantAccMap = putBounded(merchantAccMap, payee.lowercase(), account)
                }

                // 3. Word/phrase -> category when user corrected category or confirmed a note/title
                if (category.isNotBlank()) {
                    val categoryCorrected = orig != null && !orig.categoryName.equals(category, ignoreCase = true)
                    val phraseSource = (finalCmd.note ?: finalCmd.title ?: "").trim()
                    if (phraseSource.isNotBlank()) {
                        val tokens = phraseSource.lowercase()
                            .split(Regex("[^a-z0-9]+"))
                            .filter { it.length >= 3 && it !in stopWords && it.any { ch -> ch.isLetter() } }
                        val maxTokens = if (categoryCorrected) 2 else 1
                        tokens.take(maxTokens).forEach { w ->
                            wordMap = putBounded(wordMap, w, category)
                        }
                    } else if (categoryCorrected) {
                        rawInputText.lowercase()
                            .split(Regex("[^a-z0-9]+"))
                            .filter { it.length >= 3 && it !in stopWords && it.any { ch -> ch.isLetter() } }
                            .take(2)
                            .forEach { w -> wordMap = putBounded(wordMap, w, category) }
                    }
                }

                // 4. Last account per category
                if (category.isNotBlank() && account.isNotBlank()) {
                    catAccMap = putBounded(catAccMap, category, account)
                }
            }

            return UserHabits(
                personToType = personMap,
                wordToCategory = wordMap,
                merchantToCategory = merchantCatMap,
                merchantToAccount = merchantAccMap,
                categoryToLastAccount = catAccMap,
                personAliases = aliasMap
            )
        }
    }
}
