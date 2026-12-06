package com.palaniali13.smscallbridge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import androidx.core.content.ContextCompat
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
        val timestamp = messages.firstOrNull()?.timestampMillis
            ?.takeIf { it > 0L } ?: System.currentTimeMillis()

        if (isDuplicate(context, sender, timestamp, body)) return

        if (config.serviceEnabled) {
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, CommandService::class.java)
                )
            } catch (_: Exception) {
                // Background FGS start may be blocked; the SMS is still forwarded below.
            }
        }

        val header = buildString {
            append("📩 New SMS\n")
            append("From: ").append(sender).append("\n")
            append("Time: ").append(SmsStore.formatDate(timestamp)).append("\n\n")
        }
        val fullText = header + body

        val rawChunks = if (fullText.length <= 3900) {
            listOf(fullText)
        } else {
            fullText.chunked(3900)
        }
        val payloads = rawChunks.mapIndexed { index, chunk ->
            if (rawChunks.size > 1) {
                "(${index + 1}/${rawChunks.size})\n$chunk"
            } else {
                chunk
            }
        }
        val queuedAt = System.currentTimeMillis()
        val queuedItems = payloads.map {
            JSONObject().put("text", it).put("ts", queuedAt).toString()
        }

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                // Persist before sending so an offline phone or killed process never loses the SMS.
                for (item in queuedItems) {
                    PendingQueue.add(context, item)
                }

                val api = TelegramApi(config.botToken)
                var lastResult = TgResult(true, "OK")
                var delivered = 0
                for (index in payloads.indices) {
                    lastResult = api.sendMessage(config.chatId, payloads[index])
                    if (lastResult.ok) {
                        PendingQueue.remove(context, queuedItems[index])
                        delivered++
                    } else {
                        break
                    }
                }
                if (delivered == payloads.size) {
                    config.lastStatus = "SMS forwarded from $sender"
                } else {
                    config.lastStatus =
                        "SMS queued (network issue): ${lastResult.description.take(100)}"
                }
            } catch (e: Exception) {
                config.lastStatus = "SMS queued (network issue): ${e.message}"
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
