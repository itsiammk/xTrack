package com.example.rewards

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object RewardCardType {
    const val CREDIT = "CREDIT"
    const val DEBIT = "DEBIT"
}

object RewardFrequency {
    const val MONTHLY = "MONTHLY"
    const val QUARTERLY = "QUARTERLY"
    const val HALF_YEARLY = "HALF_YEARLY"
    const val YEARLY = "YEARLY"
    const val CUSTOM = "CUSTOM"

    fun label(frequency: String, customIntervalMonths: Int? = null): String = when (frequency) {
        MONTHLY -> "Monthly"
        QUARTERLY -> "Quarterly"
        HALF_YEARLY -> "Half-yearly"
        YEARLY -> "Yearly"
        CUSTOM -> {
            val months = (customIntervalMonths ?: 1).coerceAtLeast(1)
            if (months == 1) "Every month" else "Every $months mo"
        }
        else -> frequency
    }
}

object RewardCycleBasis {
    const val CALENDAR = "CALENDAR"
    const val ANNIVERSARY = "ANNIVERSARY"
}

@Entity(tableName = "reward_accounts")
data class RewardAccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val sortOrder: Int = 0,
    val blueprintId: String? = null
)

@Entity(
    tableName = "reward_cards",
    foreignKeys = [
        ForeignKey(
            entity = RewardAccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("accountId")]
)
data class RewardCardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val accountId: Long,
    val name: String,
    val type: String = RewardCardType.CREDIT, // CREDIT | DEBIT
    val last4: String? = null
)

@Entity(
    tableName = "reward_offers",
    foreignKeys = [
        ForeignKey(
            entity = RewardCardEntity::class,
            parentColumns = ["id"],
            childColumns = ["cardId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("cardId")]
)
data class RewardOfferEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val cardId: Long,
    val title: String,
    val frequency: String = RewardFrequency.MONTHLY, // MONTHLY | QUARTERLY | HALF_YEARLY | YEARLY | CUSTOM
    val customIntervalMonths: Int? = null,
    val cycleBasis: String = RewardCycleBasis.CALENDAR, // CALENDAR | ANNIVERSARY
    val anchorDate: Long? = null, // epochDay
    val valueInr: Long? = null, // whole rupees INR
    val notes: String = "",
    val isActive: Boolean = true,
    val createdAtEpochDay: Long? = null
)

@Entity(
    tableName = "reward_redemptions",
    foreignKeys = [
        ForeignKey(
            entity = RewardOfferEntity::class,
            parentColumns = ["id"],
            childColumns = ["offerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["offerId", "cycleKey"], unique = true),
        Index(value = ["offerId"])
    ]
)
data class RewardRedemptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val offerId: Long,
    val cycleKey: String,
    val redeemedOn: Long, // epochDay
    val valueInr: Long? = null,
    /**
     * Opaque encrypted vault reference (stored in noBackupFilesDir using Android Keystore AES-GCM).
     * Never stores plaintext coupon codes or credentials.
     */
    val codeEncrypted: String? = null,
    val isCodeUsed: Boolean = false,
    val codeExpiry: Long? = null // epochDay
)
