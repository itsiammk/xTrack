package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.platform.SmsCapturePermissionsStatus
import com.example.platform.SmsPermissionHelper
import com.example.ui.components.XButton
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.theme.XTheme

@Composable
fun rememberLiveSmsPermissionStatus(): Pair<SmsCapturePermissionsStatus, () -> Unit> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var status by remember { mutableStateOf(SmsPermissionHelper.readStatus(context)) }
    val refresh = remember(context) {
        { status = SmsPermissionHelper.readStatus(context) }
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = SmsPermissionHelper.readStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return status to refresh
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmsPermissionOnboardingSheet(
    onEnabledAndContinue: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = XTheme.colors
    val (status, refresh) = rememberLiveSmsPermissionStatus()

    val smsPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refresh()
    }

    val missing = remember(status) { SmsPermissionHelper.missingSmsPermissions(context) }

    XSheet(
        onDismiss = onDismiss,
        title = "Auto Capture from SMS",
        subtitle = "Automatically track bank & UPI transactions on-device with near-zero manual work."
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Privacy guarantee banner
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.successMuted)
                    .border(1.dp, colors.success.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = colors.success,
                    modifier = Modifier.size(18.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "On-device & private",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.foreground
                    )
                    Text(
                        text = "SMS filtering and templates run locally on your phone. OTPs, promos, and login alerts are always ignored and never sent to AI.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mutedForeground
                    )
                }
            }

            PermissionStatusRow(
                icon = Icons.Outlined.Sms,
                title = "Receive new SMS",
                subtitle = "Detect incoming bank/UPI alerts right away",
                granted = status.receiveSms,
                onAction = {
                    if (missing.isNotEmpty()) {
                        runCatching { smsPermLauncher.launch(missing) }
                            .onFailure { openAppDetailsSettings(context) }
                    } else {
                        openAppDetailsSettings(context)
                    }
                },
                modifier = Modifier.testTag("sms_perm_receive_row")
            )
            XSeparator()
            PermissionStatusRow(
                icon = Icons.Outlined.MarkEmailRead,
                title = "Read SMS (for past import)",
                subtitle = "Optional 3 or 6 month scan to backfill transactions",
                granted = status.readSms,
                onAction = {
                    if (missing.isNotEmpty()) {
                        runCatching { smsPermLauncher.launch(missing) }
                            .onFailure { openAppDetailsSettings(context) }
                    } else {
                        openAppDetailsSettings(context)
                    }
                },
                modifier = Modifier.testTag("sms_perm_read_row")
            )
            XSeparator()
            PermissionStatusRow(
                icon = Icons.Outlined.BatterySaver,
                title = "Unrestricted background",
                subtitle = "Keeps SMS capture working when the app is closed",
                granted = status.ignoringBatteryOptimizations,
                onAction = {
                    SmsPermissionHelper.requestIgnoreBatteryOptimizations(context)
                },
                modifier = Modifier.testTag("sms_perm_battery_row")
            )

            Spacer(Modifier.height(6.dp))

            if (status.allSmsPermissionsGranted) {
                XButton(
                    onClick = onEnabledAndContinue,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sms_perm_enable_continue_button")
                ) {
                    Text("Enable Auto Capture")
                }
            } else {
                XButton(
                    onClick = {
                        if (missing.isNotEmpty()) {
                            runCatching { smsPermLauncher.launch(missing) }
                                .onFailure { openAppDetailsSettings(context) }
                        } else {
                            openAppDetailsSettings(context)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sms_perm_allow_button")
                ) {
                    Text("Allow SMS permissions")
                }
            }

            XButton(
                onClick = onDismiss,
                variant = XButtonVariant.Ghost,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sms_perm_not_now_button")
            ) {
                Text("Not now")
            }
        }
    }
}
