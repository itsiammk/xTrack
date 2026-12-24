package com.example.rewards

import androidx.room.withTransaction
import com.example.data.local.XTrackDatabase
import kotlinx.coroutines.flow.Flow

data class BlueprintCopyResult(
    val accountId: Long,
    val cardsCopied: Int,
    val offersCopied: Int
)

data class BlueprintImportResult(
    val accountsCreated: Int,
    val cardsCreated: Int,
    val offersCreated: Int,
    val message: String
)

class RewardRepository(
    private val db: XTrackDatabase,
    private val vault: RewardCodeVault,
    private val alarmHelper: RewardAlarmHelper
) {
    private val dao = db.rewardDao()

    val accountsFlow: Flow<List<RewardAccountEntity>> = dao.observeAccounts()
    val cardsFlow: Flow<List<RewardCardEntity>> = dao.observeCards()
    val offersFlow: Flow<List<RewardOfferEntity>> = dao.observeOffers()
    val redemptionsFlow: Flow<List<RewardRedemptionEntity>> = dao.observeRedemptions()

    private suspend fun generateUniqueBlueprintId(usedIds: MutableSet<String>? = null): String {
        repeat(16) {
            val candidate = RewardBlueprintCodec.generateBlueprintId()
            val norm = candidate.uppercase()
            val takenInBatch = usedIds != null && norm in usedIds
            if (!takenInBatch && dao.getAccountByBlueprintId(candidate) == null) {
                usedIds?.add(norm)
                return candidate
            }
        }
        val fallback = RewardBlueprintCodec.generateBlueprintId()
        usedIds?.add(fallback.uppercase())
        return fallback
    }

    suspend fun ensureBlueprintIds() {
        val accounts = dao.getAccounts()
        val used = accounts.mapNotNull { it.blueprintId?.uppercase() }.toMutableSet()
        for (acc in accounts) {
            if (acc.blueprintId.isNullOrBlank()) {
                dao.updateAccount(acc.copy(blueprintId = generateUniqueBlueprintId(used)))
            }
        }
    }

    suspend fun saveAccount(account: RewardAccountEntity): Long {
        return if (account.id == 0L) {
            val existing = dao.getAccounts()
            val nextOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
            val bpId = account.blueprintId?.takeIf { it.isNotBlank() } ?: generateUniqueBlueprintId()
            dao.insertAccount(account.copy(name = account.name.trim(), sortOrder = nextOrder, blueprintId = bpId))
        } else {
            val bpId = account.blueprintId?.takeIf { it.isNotBlank() } ?: generateUniqueBlueprintId()
            dao.updateAccount(account.copy(name = account.name.trim(), blueprintId = bpId))
            account.id
        }
    }

    /**
     * Copies an account's blueprint (all its cards and their recurring offers) into a brand-new account.
     * Intentionally omits all redemptions, redeemed dates, and encrypted coupon codes.
     */
    suspend fun duplicateAccountBlueprint(
        sourceAccountId: Long,
        newAccountName: String,
        keepLast4: Boolean = false
    ): BlueprintCopyResult {
        val cleanName = newAccountName.trim()
        val result = db.withTransaction {
            val existing = dao.getAccounts()
            val nextOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
            val newBpId = generateUniqueBlueprintId()
            val newAccountId = dao.insertAccount(
                RewardAccountEntity(
                    name = cleanName,
                    sortOrder = nextOrder,
                    blueprintId = newBpId
                )
            )
            val sourceCards = dao.getCardsForAccount(sourceAccountId)
            var cardsCopied = 0
            var offersCopied = 0
            sourceCards.forEach { card ->
                val newCardId = dao.insertCard(
                    RewardCardEntity(
                        id = 0L,
                        accountId = newAccountId,
                        name = card.name,
                        type = card.type,
                        last4 = if (keepLast4) card.last4 else null
                    )
                )
                cardsCopied++
                val sourceOffers = dao.getOffersForCard(card.id)
                sourceOffers.forEach { offer ->
                    dao.insertOffer(
                        RewardOfferEntity(
                            id = 0L,
                            cardId = newCardId,
                            title = offer.title,
                            frequency = offer.frequency,
                            customIntervalMonths = offer.customIntervalMonths,
                            cycleBasis = offer.cycleBasis,
                            anchorDate = offer.anchorDate,
                            valueInr = offer.valueInr,
                            notes = offer.notes,
                            isActive = offer.isActive
                        )
                    )
                    offersCopied++
                }
            }
            BlueprintCopyResult(
                accountId = newAccountId,
                cardsCopied = cardsCopied,
                offersCopied = offersCopied
            )
        }
        alarmHelper.rescheduleAll(db)
        return result
    }

    /** Moves an account up (delta = -1) or down (delta = +1) in sortOrder. */
    suspend fun moveAccount(accountId: Long, delta: Int) {
        val list = dao.getAccounts().toMutableList()
        val idx = list.indexOfFirst { it.id == accountId }
        if (idx < 0) return
        val target = idx + delta
        if (target !in list.indices) return
        val moved = list.removeAt(idx)
        list.add(target, moved)
        list.forEachIndexed { index, acc ->
            if (acc.sortOrder != index) {
                dao.updateAccount(acc.copy(sortOrder = index))
            }
        }
    }

    suspend fun deleteAccount(account: RewardAccountEntity) {
        val cards = dao.getCardsForAccount(account.id)
        cards.forEach { card ->
            cleanupCardResources(card.id)
        }
        dao.deleteAccount(account)
        alarmHelper.rescheduleAll(db)
    }

    suspend fun saveCard(card: RewardCardEntity): Long {
        val cleanLast4 = card.last4?.filter { it.isDigit() }?.takeLast(4)?.ifBlank { null }
        val normalized = card.copy(name = card.name.trim(), last4 = cleanLast4)
        val id = if (normalized.id == 0L) {
            dao.insertCard(normalized)
        } else {
            dao.updateCard(normalized)
            normalized.id
        }
        alarmHelper.rescheduleAll(db)
        return id
    }

    suspend fun deleteCard(card: RewardCardEntity) {
        cleanupCardResources(card.id)
        dao.deleteCard(card)
        alarmHelper.rescheduleAll(db)
    }

    suspend fun saveOffer(offer: RewardOfferEntity): Long {
        val normalized = offer.copy(
            title = offer.title.trim(),
            notes = offer.notes.trim(),
            customIntervalMonths = if (offer.frequency == RewardFrequency.CUSTOM) {
                (offer.customIntervalMonths ?: 2).coerceAtLeast(1)
            } else null,
            createdAtEpochDay = if (offer.id == 0L) {
                offer.createdAtEpochDay ?: RewardCycleCalculator.todayEpochDay()
            } else {
                offer.createdAtEpochDay
            }
        )
        val id = if (normalized.id == 0L) {
            dao.insertOffer(normalized)
        } else {
            dao.updateOffer(normalized)
            normalized.id
        }
        alarmHelper.rescheduleOffer(db, id)
        return id
    }

    suspend fun duplicateOfferToCard(offer: RewardOfferEntity, targetCardId: Long): Long {
        val copy = RewardOfferEntity(
            id = 0L,
            cardId = targetCardId,
            title = offer.title.trim(),
            frequency = offer.frequency,
            customIntervalMonths = offer.customIntervalMonths,
            cycleBasis = offer.cycleBasis,
            anchorDate = offer.anchorDate,
            valueInr = offer.valueInr,
            notes = offer.notes.trim(),
            isActive = offer.isActive
        )
        val newId = dao.insertOffer(copy)
        alarmHelper.rescheduleOffer(db, newId)
        return newId
    }

    suspend fun deleteOffer(offer: RewardOfferEntity) {
        cleanupOfferResources(offer.id)
        dao.deleteOffer(offer)
    }

    suspend fun redeemOffer(
        offer: RewardOfferEntity,
        cycleKey: String,
        redeemedOn: Long,
        valueInr: Long?,
        plaintextCode: String?,
        isCodeUsed: Boolean,
        codeExpiry: Long?
    ): RewardRedemptionEntity {
        val existing = dao.getRedemptionForCycle(offer.id, cycleKey)
        val codeRef = if (!plaintextCode.isNullOrBlank()) {
            vault.storeCode(plaintextCode, existing?.codeEncrypted)
        } else {
            vault.deleteCode(existing?.codeEncrypted)
            null
        }
        val entity = RewardRedemptionEntity(
            id = existing?.id ?: 0L,
            offerId = offer.id,
            cycleKey = cycleKey,
            redeemedOn = redeemedOn,
            valueInr = valueInr,
            codeEncrypted = codeRef,
            isCodeUsed = isCodeUsed,
            codeExpiry = codeExpiry
        )
        val insertedId = dao.upsertRedemption(entity)
        alarmHelper.rescheduleOffer(db, offer.id)
        alarmHelper.rescheduleRedemption(db, insertedId)
        return entity.copy(id = insertedId)
    }

    suspend fun updateRedemption(
        redemption: RewardRedemptionEntity,
        updatedPlaintextCode: String? = null,
        replaceCode: Boolean = false
    ) {
        val finalCodeRef = if (replaceCode) {
            if (!updatedPlaintextCode.isNullOrBlank()) {
                vault.storeCode(updatedPlaintextCode, redemption.codeEncrypted)
            } else {
                vault.deleteCode(redemption.codeEncrypted)
                null
            }
        } else {
            redemption.codeEncrypted
        }
        dao.updateRedemption(redemption.copy(codeEncrypted = finalCodeRef))
        alarmHelper.rescheduleRedemption(db, redemption.id)
    }

    suspend fun setCodeUsed(redemption: RewardRedemptionEntity, used: Boolean) {
        dao.updateRedemption(redemption.copy(isCodeUsed = used))
        alarmHelper.rescheduleRedemption(db, redemption.id)
    }

    suspend fun deleteRedemption(redemption: RewardRedemptionEntity) {
        vault.deleteCode(redemption.codeEncrypted)
        alarmHelper.cancelCodeAlarm(redemption.id)
        dao.deleteRedemptionById(redemption.id)
        alarmHelper.rescheduleOffer(db, redemption.offerId)
    }

    fun decryptCode(redemption: RewardRedemptionEntity): String? =
        vault.decryptCode(redemption.codeEncrypted)

    fun storeCodeSeparateForTransaction(plaintext: String?): String? =
        plaintext?.trim()?.takeIf { it.isNotEmpty() }?.let { vault.storeCodeSeparate(it) }

    fun deleteCodeByRef(ref: String?) {
        vault.deleteCode(ref)
    }

    suspend fun refreshAlarmsAfterTransaction(offerIds: Set<Long>, redemptionIds: Set<Long>) {
        offerIds.forEach { alarmHelper.rescheduleOffer(db, it) }
        redemptionIds.forEach { alarmHelper.rescheduleRedemption(db, it) }
    }

    suspend fun exportAccountBlueprint(accountId: Long, includeLast4: Boolean = false): BlueprintExport? {
        ensureBlueprintIds()
        val acc = dao.getAccounts().firstOrNull { it.id == accountId } ?: return null
        val cards = dao.getCardsForAccount(accountId)
        val offersByCard = cards.associate { it.id to dao.getOffersForCard(it.id) }
        return RewardBlueprintCodec.encodeSingleAccount(acc, cards, offersByCard, includeLast4)
    }

    suspend fun exportAllBlueprint(includeLast4: Boolean = false): BlueprintExport {
        ensureBlueprintIds()
        return RewardBlueprintCodec.encodeAllAccounts(
            accounts = dao.getAccounts(),
            cards = dao.getCards(),
            offers = dao.getAllOffers(),
            includeLast4 = includeLast4
        )
    }

    /**
     * Imports a Rewards structure from either:
     * 1. A portable Blueprint code (`XTRW1:...` or raw JSON) from any device, OR
     * 2. A local short Blueprint ID (`XTRW-XXXX-XXXX`) present in this device's database.
     */
    suspend fun importBlueprint(rawInput: String): BlueprintImportResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return BlueprintImportResult(0, 0, 0, "Paste a Blueprint ID or XTRW1 code first.")
        }
        if (RewardBlueprintCodec.isShortBlueprintId(trimmed)) {
            val local = dao.getAccountByBlueprintId(RewardBlueprintCodec.normalizeShortId(trimmed))
                ?: return BlueprintImportResult(
                    0, 0, 0,
                    "Short ID not found on this device. Paste the full XTRW1:... share code to import from another phone."
                )
            val copied = duplicateAccountBlueprint(
                sourceAccountId = local.id,
                newAccountName = "${local.name} (Copy)",
                keepLast4 = false
            )
            return BlueprintImportResult(
                accountsCreated = 1,
                cardsCreated = copied.cardsCopied,
                offersCreated = copied.offersCopied,
                message = "Cloned ${local.name} (${copied.cardsCopied} cards, ${copied.offersCopied} offers)"
            )
        }

        val decoded = RewardBlueprintCodec.decode(trimmed)
            ?: return BlueprintImportResult(0, 0, 0, "Invalid blueprint code. Expected XTRW1:... or valid JSON.")

        val created = db.withTransaction {
            var order = (dao.getAccounts().maxOfOrNull { it.sortOrder } ?: -1) + 1
            var accCount = 0
            var cardCount = 0
            var offerCount = 0
            for (accData in decoded.accounts) {
                val accId = dao.insertAccount(
                    RewardAccountEntity(
                        name = accData.name,
                        sortOrder = order++,
                        blueprintId = generateUniqueBlueprintId()
                    )
                )
                accCount++
                for (cardData in accData.cards) {
                    val cardId = dao.insertCard(
                        RewardCardEntity(
                            accountId = accId,
                            name = cardData.name,
                            type = cardData.type,
                            last4 = cardData.last4
                        )
                    )
                    cardCount++
                    for (offerData in cardData.offers) {
                        dao.insertOffer(
                            RewardOfferEntity(
                                cardId = cardId,
                                title = offerData.title,
                                frequency = offerData.frequency,
                                customIntervalMonths = offerData.customIntervalMonths,
                                cycleBasis = offerData.cycleBasis,
                                anchorDate = offerData.anchorDate,
                                valueInr = offerData.valueInr,
                                notes = offerData.notes,
                                isActive = offerData.isActive
                            )
                        )
                        offerCount++
                    }
                }
            }
            BlueprintImportResult(
                accountsCreated = accCount,
                cardsCreated = cardCount,
                offersCreated = offerCount,
                message = "Created $accCount account${if (accCount == 1) "" else "s"}, $cardCount cards & $offerCount offers"
            )
        }
        alarmHelper.rescheduleAll(db)
        return created
    }

    suspend fun rescheduleAlarms() {
        alarmHelper.rescheduleAll(db)
    }

    private suspend fun cleanupCardResources(cardId: Long) {
        dao.getOffersForCard(cardId).forEach { offer ->
            cleanupOfferResources(offer.id)
        }
    }

    private suspend fun cleanupOfferResources(offerId: Long) {
        alarmHelper.cancelOfferAlarms(offerId)
        dao.getRedemptionsForOffer(offerId).forEach { redemption ->
            vault.deleteCode(redemption.codeEncrypted)
            alarmHelper.cancelCodeAlarm(redemption.id)
        }
    }
}
