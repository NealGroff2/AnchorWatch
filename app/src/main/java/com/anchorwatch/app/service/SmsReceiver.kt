package com.anchorwatch.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SmsManager
import android.os.Build
import android.util.Log
import com.anchorwatch.app.repository.SettingsRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

class SmsReceiver : BroadcastReceiver() {

    companion object {
        const val TAG = "SmsReceiver"
        const val RESET_KEYWORD = "RESET"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        val repo = SettingsRepository(context)

        CoroutineScope(Dispatchers.IO).launch {
            val posKeyword = repo.smsKeyword.first().uppercase()

            for (message in messages) {
                val body = message.messageBody.trim().uppercase()
                val sender = message.originatingAddress ?: ""
                Log.d(TAG, "SMS from $sender: $body")

                when {
                    // Remote position request
                    body.contains(posKeyword) -> {
                        val location = GpsService.currentLocation.value
                        val response = if (location != null) {
                            "ANCHORWATCH POSITION: " +
                            "Lat: ${"%.6f".format(location.latitude)}, " +
                            "Lon: ${"%.6f".format(location.longitude)}, " +
                            "Accuracy: ${location.accuracy.toInt()}m"
                        } else {
                            "ANCHORWATCH: No GPS fix available"
                        }
                        sendSms(context, sender, response)
                    }

                    // Remote alarm reset/silence
                    body.contains(RESET_KEYWORD) -> {
                        Log.d(TAG, "Remote RESET received from $sender")
                        // Stop the alarm via service intent
                        val stopIntent = Intent(context, AnchorAlarmService::class.java)
                            .apply { action = AnchorAlarmService.ACTION_SILENCE }
                        context.startService(stopIntent)
                        sendSms(context, sender, "ANCHORWATCH: Alarm silenced remotely.")
                    }
                }
            }
        }
    }

    private fun sendSms(context: Context, number: String, message: String) {
        try {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            smsManager.sendTextMessage(number, null, message, null, null)
            Log.d(TAG, "Reply sent to $number")
        } catch (e: Exception) {
            Log.e(TAG, "SMS reply failed: ${e.message}")
        }
    }
}
