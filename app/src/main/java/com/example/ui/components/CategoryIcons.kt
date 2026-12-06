package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalGroceryStore
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.ui.graphics.vector.ImageVector

object CategoryIcons {
    fun iconFor(key: String?): ImageVector = when (key?.lowercase()) {
        "groceries" -> Icons.Outlined.LocalGroceryStore
        "food" -> Icons.Outlined.Restaurant
        "transport" -> Icons.Outlined.DirectionsCar
        "home", "rent", "construction" -> Icons.Outlined.Home
        "shopping" -> Icons.Outlined.ShoppingBag
        "bills", "utilities" -> Icons.Outlined.Bolt
        "health" -> Icons.Outlined.LocalHospital
        "entertainment" -> Icons.Outlined.Movie
        "education" -> Icons.Outlined.School
        "salary" -> Icons.Outlined.Payments
        "freelance", "work" -> Icons.Outlined.WorkOutline
        "gift" -> Icons.Outlined.CardGiftcard
        "bank" -> Icons.Outlined.AccountBalance
        "cash" -> Icons.Outlined.AccountBalanceWallet
        "upi" -> Icons.Outlined.PhoneAndroid
        "credit_card" -> Icons.Outlined.CreditCard
        "receipt" -> Icons.Outlined.ReceiptLong
        else -> Icons.Outlined.Category
    }

    val availableKeys = listOf(
        "groceries", "food", "transport", "home", "shopping",
        "bills", "health", "entertainment", "education",
        "salary", "freelance", "gift", "receipt", "other"
    )
}
