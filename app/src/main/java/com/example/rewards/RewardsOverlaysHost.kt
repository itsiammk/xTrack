package com.example.rewards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.ui.components.XDialog

@Stable
class RewardsOverlayController {
    var showFabMenu by mutableStateOf(false)
    var showAccountSheet by mutableStateOf(false)
    var editingAccount by mutableStateOf<RewardAccountEntity?>(null)

    var showCardSheet by mutableStateOf(false)
    var editingCard by mutableStateOf<RewardCardEntity?>(null)
    var preselectedAccountId by mutableStateOf<Long?>(null)

    var showOfferSheet by mutableStateOf(false)
    var editingOffer by mutableStateOf<RewardOfferEntity?>(null)
    var preselectedCardId by mutableStateOf<Long?>(null)

    var redeemingOffer by mutableStateOf<RewardOfferUi?>(null)
    var editingRedemptionOffer by mutableStateOf<RewardOfferUi?>(null)
    var editingRedemption by mutableStateOf<RewardRedemptionEntity?>(null)
    var editingRedemptionCode by mutableStateOf("")

    var detailOfferId by mutableStateOf<Long?>(null)
    var duplicatingAccount by mutableStateOf<RewardAccountUi?>(null)
    var duplicatingOffer by mutableStateOf<RewardOfferUi?>(null)
    var showBlueprintSheet by mutableStateOf(false)
    var blueprintTargetAccount by mutableStateOf<RewardAccountEntity?>(null)
    var blueprintInitialTab by mutableStateOf(0)

    var confirmDeleteAccount by mutableStateOf<RewardAccountEntity?>(null)
    var confirmDeleteCard by mutableStateOf<RewardCardEntity?>(null)
    var confirmDeleteOffer by mutableStateOf<RewardOfferEntity?>(null)

    fun openBlueprintSheet(account: RewardAccountEntity? = null, initialTab: Int = 0) {
        blueprintTargetAccount = account
        blueprintInitialTab = initialTab
        showBlueprintSheet = true
    }

    fun openAddAccount() {
        editingAccount = null
        showAccountSheet = true
    }

    fun openEditAccount(account: RewardAccountEntity) {
        editingAccount = account
        showAccountSheet = true
    }

    fun openAddCard(accountId: Long? = null) {
        editingCard = null
        preselectedAccountId = accountId
        showCardSheet = true
    }

    fun openEditCard(card: RewardCardEntity) {
        editingCard = card
        preselectedAccountId = null
        showCardSheet = true
    }

    fun openAddOffer(cardId: Long? = null) {
        editingOffer = null
        preselectedCardId = cardId
        showOfferSheet = true
    }

    fun openEditOffer(offer: RewardOfferEntity) {
        editingOffer = offer
        preselectedCardId = null
        showOfferSheet = true
    }
}

@Composable
fun rememberRewardsOverlayController(): RewardsOverlayController =
    remember { RewardsOverlayController() }

@Composable
fun RewardsOverlaysHost(
    controller: RewardsOverlayController,
    state: RewardsUiState,
    viewModel: RewardsViewModel
) {
    if (controller.showFabMenu) {
        RewardFabMenuSheet(
            hasAccounts = state.allAccountsRaw.isNotEmpty(),
            hasCards = state.allCardsRaw.isNotEmpty(),
            onAddAccount = { controller.openAddAccount() },
            onAddCard = { controller.openAddCard() },
            onAddOffer = { controller.openAddOffer() },
            onDismiss = { controller.showFabMenu = false }
        )
    }

    if (controller.showAccountSheet) {
        AddEditRewardAccountSheet(
            editing = controller.editingAccount,
            onSave = { viewModel.saveAccount(it) },
            onSaveAndAddCard = { entity ->
                viewModel.saveAccount(entity) { createdAccountId ->
                    controller.openAddCard(createdAccountId)
                }
            },
            onDismiss = { controller.showAccountSheet = false }
        )
    }

    controller.duplicatingAccount?.let { sourceAccUi ->
        DuplicateAccountBlueprintSheet(
            sourceAccountUi = sourceAccUi,
            onConfirm = { newName, keepLast4 ->
                viewModel.duplicateAccountBlueprint(
                    sourceAccountId = sourceAccUi.account.id,
                    newName = newName,
                    keepLast4 = keepLast4
                )
            },
            onDismiss = { controller.duplicatingAccount = null }
        )
    }

    if (controller.showBlueprintSheet) {
        val targetAcc = controller.blueprintTargetAccount
        RewardsBlueprintSheet(
            targetAccount = targetAcc,
            hasAccounts = state.allAccountsRaw.isNotEmpty(),
            initialTab = controller.blueprintInitialTab,
            onExport = { includeLast4 ->
                if (targetAcc != null) {
                    viewModel.exportAccountBlueprint(targetAcc.id, includeLast4)
                } else {
                    viewModel.exportAllBlueprint(includeLast4)
                }
            },
            onImport = { raw, onDone ->
                viewModel.importBlueprint(raw, onDone)
            },
            onToast = { viewModel.emitToast(it) },
            onDismiss = { controller.showBlueprintSheet = false }
        )
    }

    if (controller.showCardSheet) {
        AddEditRewardCardSheet(
            editing = controller.editingCard,
            accounts = state.allAccountsRaw,
            preselectedAccountId = controller.preselectedAccountId,
            onCreateAccountInline = { name, onCreated -> viewModel.createAccountQuick(name, onCreated) },
            onSave = { viewModel.saveCard(it) },
            onSaveAndAddOffer = { entity ->
                viewModel.saveCard(entity) { createdCardId ->
                    controller.openAddOffer(createdCardId)
                }
            },
            onDismiss = { controller.showCardSheet = false }
        )
    }

    if (controller.showOfferSheet) {
        AddEditRewardOfferSheet(
            editing = controller.editingOffer,
            accounts = state.allAccountsRaw,
            cards = state.allCardsRaw,
            preselectedCardId = controller.preselectedCardId,
            onSave = { viewModel.saveOffer(it) },
            onDismiss = { controller.showOfferSheet = false }
        )
    }

    controller.duplicatingOffer?.let { offerUi ->
        DuplicateOfferToCardSheet(
            offerUi = offerUi,
            accounts = state.allAccountsRaw,
            cards = state.allCardsRaw,
            onConfirm = { targetCard ->
                viewModel.duplicateOfferToCard(offerUi.offer, targetCard)
            },
            onDismiss = { controller.duplicatingOffer = null }
        )
    }

    controller.redeemingOffer?.let { offerUi ->
        RedeemOfferSheet(
            offerUi = offerUi,
            onSave = { redeemedOn, valueInr, code, used, expiry ->
                viewModel.redeemOffer(
                    offerUi = offerUi,
                    redeemedOn = redeemedOn,
                    valueInr = valueInr,
                    plaintextCode = code,
                    isCodeUsed = used,
                    codeExpiry = expiry
                )
            },
            onDismiss = { controller.redeemingOffer = null }
        )
    }

    val editOfferUi = controller.editingRedemptionOffer
    val editRedemption = controller.editingRedemption
    if (editOfferUi != null && editRedemption != null) {
        RedeemOfferSheet(
            offerUi = editOfferUi,
            editingRedemption = editRedemption,
            initialDecryptedCode = controller.editingRedemptionCode,
            onSave = { redeemedOn, valueInr, code, used, expiry ->
                viewModel.updateRedemption(
                    redemption = editRedemption.copy(
                        redeemedOn = redeemedOn,
                        valueInr = valueInr,
                        isCodeUsed = used,
                        codeExpiry = expiry
                    ),
                    updatedPlaintextCode = code,
                    replaceCode = true
                )
            },
            onDismiss = {
                controller.editingRedemptionOffer = null
                controller.editingRedemption = null
                controller.editingRedemptionCode = ""
            }
        )
    }

    controller.detailOfferId?.let { offerId ->
        val liveOfferUi = state.allOffersUi.firstOrNull { it.offer.id == offerId }
        if (liveOfferUi != null) {
            RewardOfferDetailSheet(
                offerUi = liveOfferUi,
                onDecryptCode = { viewModel.decryptCode(it) },
                onToggleCodeUsed = { r, used -> viewModel.setCodeUsed(r, used) },
                onRedeemCurrentCycle = { controller.redeemingOffer = liveOfferUi },
                onEditOffer = { controller.openEditOffer(liveOfferUi.offer) },
                onEditRedemption = { r, decryptedCode ->
                    controller.editingRedemptionOffer = liveOfferUi
                    controller.editingRedemption = r
                    controller.editingRedemptionCode = decryptedCode
                },
                onDeleteRedemption = { viewModel.deleteRedemption(it) },
                onToast = { viewModel.emitToast(it) },
                onDismiss = { controller.detailOfferId = null }
            )
        } else {
            controller.detailOfferId = null
        }
    }

    controller.confirmDeleteAccount?.let { acc ->
        XDialog(
            title = "Delete ${acc.name}?",
            description = "This will delete the account along with all its cards, offers, redemptions, and encrypted codes.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                viewModel.deleteAccount(acc)
                controller.confirmDeleteAccount = null
            },
            onDismiss = { controller.confirmDeleteAccount = null }
        )
    }

    controller.confirmDeleteCard?.let { card ->
        XDialog(
            title = "Delete ${card.name}?",
            description = "This will delete the card along with all its offers, redemptions, and encrypted codes.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                viewModel.deleteCard(card)
                controller.confirmDeleteCard = null
            },
            onDismiss = { controller.confirmDeleteCard = null }
        )
    }

    controller.confirmDeleteOffer?.let { offer ->
        XDialog(
            title = "Delete ${offer.title}?",
            description = "This will delete the offer, all past redemptions, and any encrypted codes for it.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                viewModel.deleteOffer(offer)
                if (controller.detailOfferId == offer.id) controller.detailOfferId = null
                controller.confirmDeleteOffer = null
            },
            onDismiss = { controller.confirmDeleteOffer = null }
        )
    }
}
