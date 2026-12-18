package com.example.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.XTrackApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Handles quick notification actions for auto-captured SMS transactions (e.g. Undo from daily summary).
 */
class SmsActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != NotificationConstants.ACTION_SMS_UNDO_TX) return
        val txId = intent.getLongExtra(NotificationConstants.EXTRA_TX_ID, -1L)
        if (txId <= 0L) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val container = (context.applicationContext as? XTrackApp)?.container ?: return@launch
                container.smsProcessorPipeline.undoAutoSavedTransaction(txId)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
