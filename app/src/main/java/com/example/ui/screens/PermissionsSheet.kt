package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NotificationsActive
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.theme.XTheme

data class AppPermissionStatus(
    val notifications: Boolean,
    val microphone: Boolean,
    val exactAlarms: Boolean
) {
    val allGranted: Boolean get() = notifications && microphone && exactAlarms
}

fun readAppPermissionStatus(context: Context): AppPermissionStatus {
    val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    } else {
        NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    val hasExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.canScheduleExactAlarms()
    } else {
        true
    }
    return AppPermissionStatus(
        notifications = hasNotif,
        microphone = hasMic,
        exactAlarms = hasExact
    )
}

fun missingRuntimePermissions(status: AppPermissionStatus): Array<String> {
    val list = mutableListOf<String>()
    if (!status.notifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        list.add(Manifest.permission.POST_NOTIFICATIONS)
    }
    if (!status.microphone) {
        list.add(Manifest.permission.RECORD_AUDIO)
    }
    return list.toTypedArray()
}

fun Context.findActivityOrNull(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

private fun startActivitySafely(context: Context, intent: Intent): Boolean {
    val activity = context.findActivityOrNull()
    return runCatching {
        if (activity != null) {
            activity.startActivity(intent)
        } else {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
        true
    }.getOrDefault(false)
}

fun openExactAlarmSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        if (startActivitySafely(context, intent)) return
    }
    openAppDetailsSettings(context)
}

fun openAppNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
    }
    if (!startActivitySafely(context, intent)) {
        openAppDetailsSettings(context)
    }
}

fun openAppDetailsSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
    }
    startActivitySafely(context, intent)
}

fun canShowSystemPermissionPrompt(context: Context, permission: String, alreadyAskedOnce: Boolean): Boolean {
    if (!alreadyAskedOnce) return true
    val activity = context.findActivityOrNull() ?: return true
    return ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
}

@Composable
fun rememberLivePermissionStatus(): Pair<AppPermissionStatus, () -> Unit> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var status by remember { mutableStateOf(readAppPermissionStatus(context)) }
    val refresh = remember(context) {
        { status = readAppPermissionStatus(context) }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = readAppPermissionStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return status to refresh
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsOnboardingSheet(
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val (status, refresh) = rememberLivePermissionStatus()
    var askedRuntimeOnce by remember { mutableStateOf(false) }

    val multiPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        askedRuntimeOnce = true
        refresh()
    }

    val missingRuntime = remember(status) { missingRuntimePermissions(status) }

    fun requestPermissionsSafely(perms: Array<String>, fallbackSettings: () -> Unit) {
        if (perms.isEmpty()) {
            fallbackSettings()
            return
        }
        runCatching { multiPermLauncher.launch(perms) }.onFailure { fallbackSettings() }
    }

    XSheet(
        onDismiss = onDone,
        title = "Set up permissions",
        subtitle = "Allow these so reminders ring on time and voice input works smoothly. You can change them anytime in Settings.",
        scrollable = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PermissionStatusRow(
                icon = Icons.Outlined.NotificationsActive,
                title = "Notifications",
                subtitle = "Alert you for birthdays, bills & budgets",
                granted = status.notifications,
                onAction = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        canShowSystemPermissionPrompt(context, Manifest.permission.POST_NOTIFICATIONS, askedRuntimeOnce)
                    ) {
                        requestPermissionsSafely(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) {
                            openAppNotificationSettings(context)
                        }
                    } else {
                        openAppNotificationSettings(context)
                    }
                }
            )
            XSeparator()
            PermissionStatusRow(
                icon = Icons.Outlined.Mic,
                title = "Microphone",
                subtitle = "Speak expenses, to-dos & reminders",
                granted = status.microphone,
                onAction = {
                    if (canShowSystemPermissionPrompt(context, Manifest.permission.RECORD_AUDIO, askedRuntimeOnce)) {
                        requestPermissionsSafely(arrayOf(Manifest.permission.RECORD_AUDIO)) {
                            openAppDetailsSettings(context)
                        }
                    } else {
                        openAppDetailsSettings(context)
                    }
                }
            )
            XSeparator()
            PermissionStatusRow(
                icon = Icons.Outlined.Alarm,
                title = "Exact alarms",
                subtitle = "Trigger reminders at the exact minute",
                granted = status.exactAlarms,
                onAction = { openExactAlarmSettings(context) }
            )
        }

        Spacer(Modifier.height(16.dp))

        if (status.allGranted) {
            XButton(
                onClick = onDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("permissions_continue_button")
            ) {
                Text("All set — Continue")
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                XButton(
                    onClick = {
                        if (missingRuntime.isNotEmpty()) {
                            requestPermissionsSafely(missingRuntime) {
                                openAppDetailsSettings(context)
                            }
                        } else if (!status.exactAlarms) {
                            openExactAlarmSettings(context)
                        } else {
                            openAppNotificationSettings(context)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("permissions_allow_all_button")
                ) {
                    Text(
                        when {
                            missingRuntime.isNotEmpty() -> "Allow permissions"
                            !status.exactAlarms -> "Allow exact alarms"
                            else -> "Open notification settings"
                        }
                    )
                }
                XButton(
                    onClick = onDone,
                    variant = XButtonVariant.Ghost,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("permissions_skip_button")
                ) {
                    Text("Not now")
                }
            }
        }
    }
}

@Composable
fun PermissionStatusRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (!granted) Modifier.clickable(onClick = onAction) else Modifier)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (granted) colors.success else colors.foreground,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.foreground
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedForeground
            )
        }
        if (granted) {
            XBadge(text = "Allowed", variant = XBadgeVariant.Success)
        } else {
            XButton(
                onClick = onAction,
                variant = XButtonVariant.Outline,
                size = XButtonSize.Sm
            ) {
                Text("Allow")
            }
        }
    }
}
