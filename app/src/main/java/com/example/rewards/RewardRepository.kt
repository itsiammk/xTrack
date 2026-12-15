package com.example.rewards

import androidx.room.withTransaction
import com.example.data.local.XTrackDatabase
import kotlinx.coroutines.flow.Flow

data class BlueprintCopyResult(
    val accountId: Long,
    val cardsCopied: Int,
    val offersCopied: Int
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

    suspend fun saveAccount(account: RewardAccountEntity): Long {
        return if (account.id == 0L) {
            val existing = dao.getAccounts()
            val nextOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
            dao.insertAccount(account.copy(name = account.name.trim(), sortOrder = nextOrder))
        } else {
            dao.updateAccount(account.copy(name = account.name.trim()))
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
            val newAccountId = dao.insertAccount(
                RewardAccountEntity(
                    name = cleanName,
                    sortOrder = nextOrder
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
            } else null
        )
        val id = if (normalized.id == 0L) {
            dao.insertOffer(normalized)
        } else {
            dao.updateOffer(normalized)
            normalized.id
        }
        alarmHelper.rescheduleAll(db)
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
        alarmHelper.rescheduleAll(db)
        return newId
    }

    suspend fun deleteOffer(offer: RewardOfferEntity) {
        cleanupOfferResources(offer.id)
        dao.deleteOffer(offer)
        alarmHelper.rescheduleAll(db)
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
        alarmHelper.cancelOfferAlarms(offer.id)
        alarmHelper.rescheduleAll(db)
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
        alarmHelper.rescheduleAll(db)
    }

    suspend fun setCodeUsed(redemption: RewardRedemptionEntity, used: Boolean) {
        dao.updateRedemption(redemption.copy(isCodeUsed = used))
        if (used) {
            alarmHelper.cancelCodeAlarm(redemption.id)
        }
        alarmHelper.rescheduleAll(db)
    }

    suspend fun deleteRedemption(redemption: RewardRedemptionEntity) {
        vault.deleteCode(redemption.codeEncrypted)
        alarmHelper.cancelCodeAlarm(redemption.id)
        dao.deleteRedemptionById(redemption.id)
        alarmHelper.rescheduleAll(db)
    }

    fun decryptCode(redemption: RewardRedemptionEntity): String? =
        vault.decryptCode(redemption.codeEncrypted)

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
