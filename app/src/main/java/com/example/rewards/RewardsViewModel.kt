package com.example.rewards

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.XTrackApp
import com.example.ai.ExtractedRewardCoupon
import com.example.ai.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class RewardFilter {
    ALL,
    AVAILABLE,
    EXPIRING,
    REDEEMED,
    MISSED,
    UNUSED_CODES
}

data class RewardOfferUi(
    val offer: RewardOfferEntity,
    val card: RewardCardEntity,
    val account: RewardAccountEntity,
    val currentCycle: RewardCycle,
    val status: RewardOfferStatus,
    val daysLeft: Int,
    val missedPreviousCycle: Boolean,
    val currentRedemption: RewardRedemptionEntity?,
    val allRedemptions: List<RewardRedemptionEntity>,
    val unusedCodesCount: Int = 0
)

data class RewardUnusedCodeUi(
    val redemption: RewardRedemptionEntity,
    val offerUi: RewardOfferUi,
    val daysUntilExpiry: Int?
)

data class RewardCardUi(
    val card: RewardCardEntity,
    val offers: List<RewardOfferUi>
)

data class RewardAccountUi(
    val account: RewardAccountEntity,
    val cards: List<RewardCardUi>,
    val availableCount: Int,
    val expiringCount: Int
)

data class ExpiringRewardSummary(
    val offerId: Long,
    val title: String,
    val cardName: String,
    val daysLeft: Int
)

data class RewardHistoryItem(
    val redemption: RewardRedemptionEntity,
    val offer: RewardOfferEntity,
    val cardName: String,
    val accountName: String
)

data class RewardsUiState(
    val isLoading: Boolean = true,
    val accounts: List<RewardAccountUi> = emptyList(),
    val allAccountsRaw: List<RewardAccountEntity> = emptyList(),
    val allCardsRaw: List<RewardCardEntity> = emptyList(),
    val allOffersUi: List<RewardOfferUi> = emptyList(),
    val expiringSoonOffers: List<RewardOfferUi> = emptyList(),
    val unusedCodes: List<RewardUnusedCodeUi> = emptyList(),
    val homeExpiringSummaries: List<ExpiringRewardSummary> = emptyList(),
    val completedHistory: List<RewardHistoryItem> = emptyList(),
    val availableCount: Int = 0,
    val redeemedCount: Int = 0,
    val expiringCount: Int = 0,
    val missedCount: Int = 0,
    val totalActiveCount: Int = 0,
    val redeemedThisYearInr: Long = 0L,
    val missedThisYearInr: Long = 0L,
    val hasAnyValueEntered: Boolean = false,
    val selectedFilter: RewardFilter = RewardFilter.ALL
)

sealed interface RewardToastEvent {
    data class Show(
        val message: String,
        val actionLabel: String? = null,
        val durationMs: Long = 4000L,
        val onAction: (() -> Unit)? = null
    ) : RewardToastEvent
}

class RewardsViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as XTrackApp).container
    private val repo: RewardRepository = container.rewardRepository
    private val aiAssistant = container.aiAssistant

    private val selectedFilter = MutableStateFlow(RewardFilter.ALL)
    private val todayEpochDayFlow = MutableStateFlow(RewardCycleCalculator.todayEpochDay())

    private val _events = MutableSharedFlow<RewardToastEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<RewardToastEvent> = _events.asSharedFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            repo.rescheduleAlarms()
        }
    }

    /** Re-evaluates today's date in IST on resume so midnight/month-end rollovers refresh live UI. */
    fun refreshToday() {
        val fresh = RewardCycleCalculator.todayEpochDay()
        if (todayEpochDayFlow.value != fresh) {
            todayEpochDayFlow.value = fresh
            viewModelScope.launch(Dispatchers.IO) {
                repo.rescheduleAlarms()
            }
        }
    }

    private data class RawRewardsData(
        val accounts: List<RewardAccountEntity>,
        val cards: List<RewardCardEntity>,
        val offers: List<RewardOfferEntity>,
        val redemptions: List<RewardRedemptionEntity>
    )

    private val rawDataFlow = combine(
        repo.accountsFlow,
        repo.cardsFlow,
        repo.offersFlow,
        repo.redemptionsFlow
    ) { accounts, cards, offers, redemptions ->
        RawRewardsData(accounts, cards, offers, redemptions)
    }

    val uiState: StateFlow<RewardsUiState> = combine(
        rawDataFlow,
        selectedFilter,
        todayEpochDayFlow
    ) { raw, filter, today ->
        val accounts = raw.accounts
        val cards = raw.cards
        val offers = raw.offers
        val redemptions = raw.redemptions

        val (currentYear, _, _) = RewardCycleCalculator.epochDayToYmd(today)
        val yearStart = RewardCycleCalculator.ymdToEpochDay(currentYear, 1, 1)
        val yearEnd = RewardCycleCalculator.ymdToEpochDay(currentYear, 12, 31)

        val accountById = accounts.associateBy { it.id }
        val cardById = cards.associateBy { it.id }
        val offerById = offers.associateBy { it.id }
        val redemptionsByOffer = redemptions.groupBy { it.offerId }

        val allOffersUi = mutableListOf<RewardOfferUi>()
        var availableCount = 0
        var redeemedCount = 0
        var expiringCount = 0
        var missedCount = 0
        var totalActiveCount = 0
        var redeemedThisYearInr = 0L
        var missedThisYearInr = 0L
        var hasAnyValue = false

        offers.forEach { offer ->
            val card = cardById[offer.cardId] ?: return@forEach
            val account = accountById[card.accountId] ?: return@forEach
            val offerRedemptions = redemptionsByOffer[offer.id].orEmpty()
                .sortedWith(compareByDescending<RewardRedemptionEntity> { it.redeemedOn }.thenByDescending { it.id })
            val redeemedKeys = offerRedemptions.map { it.cycleKey }.toSet()
            val cycle = RewardCycleCalculator.currentCycle(offer, today)
            val currentRedemption = offerRedemptions.firstOrNull { it.cycleKey == cycle.cycleKey }
            val status = RewardCycleCalculator.deriveCurrentStatus(offer, today, redeemedKeys)
            val daysLeft = RewardCycleCalculator.daysLeft(cycle, today).coerceAtLeast(0)
            val missedPrev = RewardCycleCalculator.isPreviousCycleMissed(offer, today, redeemedKeys)
            val unusedCodesCount = offerRedemptions.count { !it.codeEncrypted.isNullOrBlank() && !it.isCodeUsed }

            if (offer.valueInr != null && offer.valueInr > 0L) hasAnyValue = true

            if (offer.isActive) {
                totalActiveCount++
                when (status) {
                    RewardOfferStatus.REDEEMED -> redeemedCount++
                    RewardOfferStatus.EXPIRING_SOON -> {
                        availableCount++
                        expiringCount++
                    }
                    RewardOfferStatus.AVAILABLE -> availableCount++
                    RewardOfferStatus.MISSED -> Unit
                }
                if (missedPrev) missedCount++

                val missedCycles = RewardCycleCalculator.missedCyclesInYear(offer, today, redeemedKeys)
                val offerVal = offer.valueInr ?: 0L
                if (offerVal > 0L && missedCycles.isNotEmpty()) {
                    missedThisYearInr += offerVal * missedCycles.size
                }
            }

            allOffersUi.add(
                RewardOfferUi(
                    offer = offer,
                    card = card,
                    account = account,
                    currentCycle = cycle,
                    status = status,
                    daysLeft = daysLeft,
                    missedPreviousCycle = missedPrev,
                    currentRedemption = currentRedemption,
                    allRedemptions = offerRedemptions,
                    unusedCodesCount = unusedCodesCount
                )
            )
        }

        redemptions.forEach { r ->
            val offer = offerById[r.offerId]
            val v = r.valueInr ?: offer?.valueInr
            if (v != null && v > 0L) {
                hasAnyValue = true
                if (r.redeemedOn in yearStart..yearEnd) {
                    redeemedThisYearInr += v
                }
            }
        }

        val offerUiById = allOffersUi.associateBy { it.offer.id }
        val unusedCodes = redemptions
            .filter { !it.codeEncrypted.isNullOrBlank() && !it.isCodeUsed }
            .mapNotNull { r ->
                val offerUi = offerUiById[r.offerId] ?: return@mapNotNull null
                val daysUntilExpiry = r.codeExpiry?.let { (it - today).toInt() }
                RewardUnusedCodeUi(
                    redemption = r,
                    offerUi = offerUi,
                    daysUntilExpiry = daysUntilExpiry
                )
            }
            .sortedWith(
                compareBy<RewardUnusedCodeUi> { it.daysUntilExpiry == null }
                    .thenBy { it.daysUntilExpiry ?: Int.MAX_VALUE }
                    .thenByDescending { it.redemption.redeemedOn }
            )

        val offersByCardId = allOffersUi.groupBy { it.card.id }
        val cardsByAccountId = cards.groupBy { it.accountId }

        val accountUiList = accounts.map { acc ->
            val accCards = cardsByAccountId[acc.id].orEmpty().map { card ->
                RewardCardUi(
                    card = card,
                    offers = offersByCardId[card.id].orEmpty()
                )
            }
            val activeAccOffers = accCards.flatMap { it.offers }.filter { it.offer.isActive }
            RewardAccountUi(
                account = acc,
                cards = accCards,
                availableCount = activeAccOffers.count {
                    it.status == RewardOfferStatus.AVAILABLE || it.status == RewardOfferStatus.EXPIRING_SOON
                },
                expiringCount = activeAccOffers.count { it.status == RewardOfferStatus.EXPIRING_SOON }
            )
        }

        val expiringSoon = allOffersUi
            .filter { it.offer.isActive && it.status == RewardOfferStatus.EXPIRING_SOON }
            .sortedBy { it.daysLeft }

        val homeSummaries = expiringSoon.map { item ->
            ExpiringRewardSummary(
                offerId = item.offer.id,
                title = item.offer.title,
                cardName = item.card.name,
                daysLeft = item.daysLeft
            )
        }

        val history = redemptions.mapNotNull { r ->
            val offer = offerById[r.offerId] ?: return@mapNotNull null
            val card = cardById[offer.cardId] ?: return@mapNotNull null
            val acc = accountById[card.accountId] ?: return@mapNotNull null
            RewardHistoryItem(
                redemption = r,
                offer = offer,
                cardName = card.name,
                accountName = acc.name
            )
        }

        RewardsUiState(
            isLoading = false,
            accounts = accountUiList,
            allAccountsRaw = accounts,
            allCardsRaw = cards,
            allOffersUi = allOffersUi,
            expiringSoonOffers = expiringSoon,
            unusedCodes = unusedCodes,
            homeExpiringSummaries = homeSummaries,
            completedHistory = history,
            availableCount = availableCount,
            redeemedCount = redeemedCount,
            expiringCount = expiringCount,
            missedCount = missedCount,
            totalActiveCount = totalActiveCount,
            redeemedThisYearInr = redeemedThisYearInr,
            missedThisYearInr = missedThisYearInr,
            hasAnyValueEntered = hasAnyValue,
            selectedFilter = filter
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = RewardsUiState()
    )

    fun setFilter(filter: RewardFilter) {
        selectedFilter.value = filter
    }

    fun saveAccount(account: RewardAccountEntity, onSaved: ((Long) -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val id = repo.saveAccount(account)
            _events.tryEmit(
                RewardToastEvent.Show(
                    if (account.id == 0L) "Account added" else "Account renamed"
                )
            )
            if (onSaved != null) {
                withContext(Dispatchers.Main) { onSaved(id) }
            }
        }
    }

    fun moveAccount(accountId: Long, delta: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.moveAccount(accountId, delta)
        }
    }

    fun duplicateAccountBlueprint(sourceAccountId: Long, newName: String, keepLast4: Boolean) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val result = repo.duplicateAccountBlueprint(
                sourceAccountId = sourceAccountId,
                newAccountName = clean,
                keepLast4 = keepLast4
            )
            val cardLabel = if (result.cardsCopied == 1) "1 card" else "${result.cardsCopied} cards"
            val offerLabel = if (result.offersCopied == 1) "1 offer" else "${result.offersCopied} offers"
            _events.tryEmit(
                RewardToastEvent.Show("Copied $cardLabel & $offerLabel to \"$clean\"")
            )
        }
    }

    fun createAccountQuick(name: String, onCreated: (Long) -> Unit) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val id = repo.saveAccount(RewardAccountEntity(name = clean))
            _events.tryEmit(RewardToastEvent.Show("Account added"))
            withContext(Dispatchers.Main) {
                onCreated(id)
            }
        }
    }

    fun deleteAccount(account: RewardAccountEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.deleteAccount(account)
            _events.tryEmit(RewardToastEvent.Show("Deleted ${account.name}"))
        }
    }

    fun saveCard(card: RewardCardEntity, onSaved: ((Long) -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val id = repo.saveCard(card)
            _events.tryEmit(
                RewardToastEvent.Show(
                    if (card.id == 0L) "Card added" else "Card updated"
                )
            )
            if (onSaved != null) {
                withContext(Dispatchers.Main) { onSaved(id) }
            }
        }
    }

    fun deleteCard(card: RewardCardEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.deleteCard(card)
            _events.tryEmit(RewardToastEvent.Show("Deleted ${card.name}"))
        }
    }

    fun saveOffer(offer: RewardOfferEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.saveOffer(offer)
            _events.tryEmit(
                RewardToastEvent.Show(
                    if (offer.id == 0L) "Offer added" else "Offer updated"
                )
            )
        }
    }

    fun deleteOffer(offer: RewardOfferEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.deleteOffer(offer)
            _events.tryEmit(RewardToastEvent.Show("Deleted ${offer.title}"))
        }
    }

    fun redeemOffer(
        offerUi: RewardOfferUi,
        redeemedOn: Long,
        valueInr: Long?,
        plaintextCode: String?,
        isCodeUsed: Boolean,
        codeExpiry: Long?
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            // Derive target cycle from redeemedOn so backdating records cleanly into a previous cycle
            val targetCycle = RewardCycleCalculator.currentCycle(offerUi.offer, redeemedOn)
            val saved = repo.redeemOffer(
                offer = offerUi.offer,
                cycleKey = targetCycle.cycleKey,
                redeemedOn = redeemedOn,
                valueInr = valueInr,
                plaintextCode = plaintextCode,
                isCodeUsed = isCodeUsed,
                codeExpiry = codeExpiry
            )
            val cycleLabel = if (targetCycle.cycleKey != offerUi.currentCycle.cycleKey) {
                " (${targetCycle.cycleKey})"
            } else ""
            _events.tryEmit(
                RewardToastEvent.Show(
                    message = "Redeemed \"${offerUi.offer.title}\"$cycleLabel",
                    actionLabel = "Undo",
                    durationMs = 5000L,
                    onAction = {
                        viewModelScope.launch(Dispatchers.IO) {
                            repo.deleteRedemption(saved)
                        }
                    }
                )
            )
        }
    }

    fun updateRedemption(
        redemption: RewardRedemptionEntity,
        updatedPlaintextCode: String? = null,
        replaceCode: Boolean = false
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.updateRedemption(redemption, updatedPlaintextCode, replaceCode)
            _events.tryEmit(RewardToastEvent.Show("Redemption updated"))
        }
    }

    fun setCodeUsed(redemption: RewardRedemptionEntity, used: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.setCodeUsed(redemption, used)
        }
    }

    fun deleteRedemption(redemption: RewardRedemptionEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.deleteRedemption(redemption)
            _events.tryEmit(RewardToastEvent.Show("Redemption removed"))
        }
    }

    suspend fun decryptCode(redemption: RewardRedemptionEntity): String? =
        withContext(Dispatchers.IO) {
            repo.decryptCode(redemption)
        }

    suspend fun extractCouponFromText(rawText: String): Result<ExtractedRewardCoupon> =
        withContext(Dispatchers.IO) {
            try {
                if (!container.connectivity.checkOnlineNow()) {
                    return@withContext Result.failure(Exception("You are offline. Connect to extract coupon details."))
                }
                aiAssistant.extractRewardCoupon(rawText = rawText, bitmap = null)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                Result.failure(Exception(t.localizedMessage ?: "Could not extract coupon details.", t))
            }
        }

    suspend fun extractCouponFromImage(uri: Uri): Result<ExtractedRewardCoupon> =
        withContext(Dispatchers.IO) {
            try {
                if (!container.connectivity.checkOnlineNow()) {
                    return@withContext Result.failure(Exception("You are offline. Connect to scan coupon screenshots."))
                }
                val bitmap = ImageUtils.decodeScaledBitmap(getApplication(), uri)
                    ?: return@withContext Result.failure(Exception("Could not read that image."))
                try {
                    aiAssistant.extractRewardCoupon(rawText = null, bitmap = bitmap)
                } finally {
                    if (!bitmap.isRecycled) bitmap.recycle()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                Result.failure(Exception(t.localizedMessage ?: "Could not scan coupon screenshot.", t))
            }
        }

    fun emitToast(message: String) {
        _events.tryEmit(RewardToastEvent.Show(message))
    }
}
