package com.example.rewards

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RewardDao {

    // Accounts
    @Query("SELECT * FROM reward_accounts ORDER BY sortOrder ASC, id ASC")
    fun observeAccounts(): Flow<List<RewardAccountEntity>>

    @Query("SELECT * FROM reward_accounts ORDER BY sortOrder ASC, id ASC")
    suspend fun getAccounts(): List<RewardAccountEntity>

    @Query("SELECT * FROM reward_accounts WHERE UPPER(blueprintId) = UPPER(:blueprintId) LIMIT 1")
    suspend fun getAccountByBlueprintId(blueprintId: String): RewardAccountEntity?

    @Query("SELECT COUNT(*) FROM reward_accounts")
    suspend fun countAccounts(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAccount(account: RewardAccountEntity): Long

    @Update
    suspend fun updateAccount(account: RewardAccountEntity)

    @Delete
    suspend fun deleteAccount(account: RewardAccountEntity)

    // Cards
    @Query("SELECT * FROM reward_cards ORDER BY accountId ASC, id ASC")
    fun observeCards(): Flow<List<RewardCardEntity>>

    @Query("SELECT * FROM reward_cards ORDER BY accountId ASC, id ASC")
    suspend fun getCards(): List<RewardCardEntity>

    @Query("SELECT * FROM reward_cards WHERE accountId = :accountId")
    suspend fun getCardsForAccount(accountId: Long): List<RewardCardEntity>

    @Query("SELECT * FROM reward_cards WHERE id = :cardId LIMIT 1")
    suspend fun getCardById(cardId: Long): RewardCardEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCard(card: RewardCardEntity): Long

    @Update
    suspend fun updateCard(card: RewardCardEntity)

    @Delete
    suspend fun deleteCard(card: RewardCardEntity)

    // Offers
    @Query("SELECT * FROM reward_offers ORDER BY cardId ASC, id ASC")
    fun observeOffers(): Flow<List<RewardOfferEntity>>

    @Query("SELECT * FROM reward_offers ORDER BY id ASC")
    suspend fun getAllOffers(): List<RewardOfferEntity>

    @Query("SELECT * FROM reward_offers WHERE isActive = 1 ORDER BY id ASC")
    suspend fun getActiveOffers(): List<RewardOfferEntity>

    @Query("SELECT * FROM reward_offers WHERE cardId = :cardId")
    suspend fun getOffersForCard(cardId: Long): List<RewardOfferEntity>

    @Query("SELECT * FROM reward_offers WHERE id = :offerId LIMIT 1")
    suspend fun getOfferById(offerId: Long): RewardOfferEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOffer(offer: RewardOfferEntity): Long

    @Update
    suspend fun updateOffer(offer: RewardOfferEntity)

    @Delete
    suspend fun deleteOffer(offer: RewardOfferEntity)

    // Redemptions
    @Query("SELECT * FROM reward_redemptions ORDER BY redeemedOn DESC, id DESC")
    fun observeRedemptions(): Flow<List<RewardRedemptionEntity>>

    @Query("SELECT * FROM reward_redemptions ORDER BY redeemedOn DESC, id DESC")
    suspend fun getAllRedemptions(): List<RewardRedemptionEntity>

    @Query("SELECT * FROM reward_redemptions WHERE offerId = :offerId ORDER BY redeemedOn DESC, id DESC")
    suspend fun getRedemptionsForOffer(offerId: Long): List<RewardRedemptionEntity>

    @Query("SELECT * FROM reward_redemptions WHERE id = :id LIMIT 1")
    suspend fun getRedemptionById(id: Long): RewardRedemptionEntity?

    @Query("SELECT * FROM reward_redemptions WHERE offerId = :offerId AND cycleKey = :cycleKey LIMIT 1")
    suspend fun getRedemptionForCycle(offerId: Long, cycleKey: String): RewardRedemptionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRedemption(redemption: RewardRedemptionEntity): Long

    @Update
    suspend fun updateRedemption(redemption: RewardRedemptionEntity)

    @Query("DELETE FROM reward_redemptions WHERE id = :id")
    suspend fun deleteRedemptionById(id: Long)

    // Bulk clear for backup replace-all restore
    @Query("DELETE FROM reward_redemptions")
    suspend fun deleteAllRedemptions()

    @Query("DELETE FROM reward_offers")
    suspend fun deleteAllOffers()

    @Query("DELETE FROM reward_cards")
    suspend fun deleteAllCards()

    @Query("DELETE FROM reward_accounts")
    suspend fun deleteAllAccounts()
}
