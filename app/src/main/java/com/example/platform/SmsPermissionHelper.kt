package com.example.platform

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.ui.screens.findActivityOrNull

data class SmsCapturePermissionsStatus(
    val readSms: Boolean,
    val receiveSms: Boolean,
    val ignoringBatteryOptimizations: Boolean
) {
    val allSmsPermissionsGranted: Boolean get() = readSms && receiveSms
    val fullyReady: Boolean get() = readSms && receiveSms && ignoringBatteryOptimizations
}

object SmsPermissionHelper {

    val SMS_RUNTIME_PERMISSIONS = arrayOf(
        Manifest.permission.RECEIVE_SMS,
        Manifest.permission.READ_SMS
    )

    fun readStatus(context: Context): SmsCapturePermissionsStatus {
        val readGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_SMS
        ) == PackageManager.PERMISSION_GRANTED
        val receiveGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECEIVE_SMS
        ) == PackageManager.PERMISSION_GRANTED
        val ignoringBattery = isIgnoringBatteryOptimizations(context)
        return SmsCapturePermissionsStatus(
            readSms = readGranted,
            receiveSms = receiveGranted,
            ignoringBatteryOptimizations = ignoringBattery
        )
    }

    fun missingSmsPermissions(context: Context): Array<String> {
        val list = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) != PackageManager.PERMISSION_GRANTED) {
            list.add(Manifest.permission.RECEIVE_SMS)
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            list.add(Manifest.permission.READ_SMS)
        }
        return list.toTypedArray()
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    @SuppressLint("BatteryLife")
    fun requestIgnoreBatteryOptimizations(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        val activity = context.findActivityOrNull()
        val launched = runCatching {
            if (activity != null) {
                activity.startActivity(intent)
            } else {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
            true
        }.getOrDefault(false)
        if (launched) return true

        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        return runCatching {
            if (activity != null) {
                activity.startActivity(fallback)
            } else {
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(fallback)
            }
            true
        }.getOrDefault(false)
    }
}
