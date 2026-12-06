package com.palaniali13.smscallbridge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val config = Config(context)
        if (!config.isConfigured) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val sender = messages.firstOrNull()?.originatingAddress ?: "Unknown"
        val body = messages.joinToString(separator = "") { it.messageBody ?: "" }
        if (body.isBlank()) return
        val timestamp = messages.firstOrNull()?.timestampMillis ?: System.currentTimeMillis()

        if (isDuplicate(context, sender, timestamp, body)) return

        val header = buildString {
            append("📩 New SMS\n")
            append("From: ").append(sender).append("\n")
            append("Time: ").append(SmsStore.formatDate(timestamp)).append("\n\n")
        }
        val fullText = header + body

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val api = TelegramApi(config.botToken)
                val chunks = if (fullText.length <= 3900) {
                    listOf(fullText)
                } else {
                    fullText.chunked(3900)
                }
                var lastResult = TgResult(true, "OK")
                for ((index, chunk) in chunks.withIndex()) {
                    val payload = if (chunks.size > 1) {
                        "(${index + 1}/${chunks.size})\n$chunk"
                    } else {
                        chunk
                    }
                    lastResult = api.sendMessage(config.chatId, payload)
                    if (!lastResult.ok) break
                }
                if (lastResult.ok) {
                    config.lastStatus = "SMS forwarded from $sender"
                } else {
                    PendingQueue.add(
                        context,
                        JSONObject().put("text", fullText).toString()
                    )
                    config.lastStatus =
                        "SMS queued (network issue): ${lastResult.description.take(100)}"
                }
            } catch (e: Exception) {
                try {
                    PendingQueue.add(context, JSONObject().put("text", fullText).toString())
                } catch (_: Exception) {
                    // Ignore queue failures, forwarding already failed.
                }
                config.lastStatus = "SMS forwarding failed: ${e.message}"
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun isDuplicate(
        context: Context,
        sender: String,
        timestamp: Long,
        body: String
    ): Boolean {
        val prefs = context.getSharedPreferences("sms_receiver", Context.MODE_PRIVATE)
        val key = (sender + "|" + timestamp + "|" + body.hashCode()).hashCode().toString()
        val now = System.currentTimeMillis()
        val lastKey = prefs.getString("last_key", null)
        val lastTime = prefs.getLong("last_time", 0L)
        if (key == lastKey && now - lastTime < 30_000L) return true
        prefs.edit().putString("last_key", key).putLong("last_time", now).apply()
        return false
    }
}
