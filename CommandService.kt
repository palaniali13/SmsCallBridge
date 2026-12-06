package com.palaniali13.smscallbridge

import android.Manifest
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

class CommandService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollingJob: Job? = null
    private val notificationManager by lazy {
        getSystemService(NotificationManager::class.java)
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        NotificationHelper.ensureChannel(this)
        startForeground(
            NotificationHelper.NOTIFICATION_ID,
            NotificationHelper.build(this, "Starting bridge service...")
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val config = Config(this)
        if (!config.isConfigured) {
            updateNotification("Setup required. Open the app and save bot token + chat ID.")
            stopSelf()
            return START_NOT_STICKY
        }
        config.serviceEnabled = true
        startPolling()
        updateNotification("Listening for Telegram commands...")
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isRunning = false
        pollingJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun startPolling() {
        if (pollingJob?.isActive == true) return
        pollingJob = scope.launch {
            var lastError = ""
            while (isActive) {
                try {
                    val config = Config(this@CommandService)
                    val token = config.botToken
                    val chatId = config.chatId
                    if (token.isBlank() || chatId.isBlank()) {
                        delay(15_000)
                        continue
                    }
                    val api = TelegramApi(token)

                    flushPendingSms(api, config)

                    val result = api.getUpdates(config.lastUpdateId + 1)
                    if (Config(this@CommandService).botToken != token) {
                        // Token changed while this long poll was running; do not
                        // consume update IDs that belong to the old bot.
                        delay(1_000)
                        continue
                    }
                    if (!result.ok) {
                        if (result.description.contains("webhook", ignoreCase = true)) {
                            api.deleteWebhook()
                        }
                        if (result.description != lastError) {
                            lastError = result.description
                            updateNotification("Connection issue: ${result.description.take(120)}")
                        }
                        delay(15_000)
                        continue
                    }
                    lastError = ""

                    for (update in result.updates) {
                        try {
                            handleUpdate(update, api, config)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            config.lastStatus = "Command failed: ${e.message}"
                        }
                        val updateId = update.optLong("update_id", 0L)
                        if (updateId > config.lastUpdateId) {
                            config.lastUpdateId = updateId
                        }
                    }
                    if (result.updates.isNotEmpty()) {
                        delay(500)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    updateNotification("Service error: ${e.message?.take(100)}")
                    delay(15_000)
                }
            }
        }
    }

    private fun flushPendingSms(api: TelegramApi, config: Config) {
        val pending = PendingQueue.all(this)
        for (payload in pending) {
            val item = try {
                JSONObject(payload)
            } catch (_: Exception) {
                null
            }
            val text = item?.optString("text", "").orEmpty()
            val queuedAt = item?.optLong("ts", 0L) ?: 0L
            if (text.isBlank()) {
                PendingQueue.remove(this, payload)
                continue
            }
            // The receiver sends new SMS immediately; give it 20s before retrying
            // from the service so the same SMS is not sent twice.
            if (queuedAt > 0L && System.currentTimeMillis() - queuedAt < 20_000L) {
                continue
            }
            val result = api.sendMessage(config.chatId, text)
            if (result.ok) {
                PendingQueue.remove(this, payload)
                config.lastStatus = "Pending SMS forwarded to Telegram"
            } else {
                break
            }
        }
    }

    private fun handleUpdate(update: JSONObject, api: TelegramApi, config: Config) {
        val message = update.optJSONObject("message") ?: return
        val chat = message.optJSONObject("chat") ?: return
        val incomingChatId = chat.opt("id")?.toString() ?: return
        if (incomingChatId != config.chatId) return

        val text = message.optString("text", "").trim()
        if (!text.startsWith("/")) return

        val command = text.substringBefore(' ').substringBefore('@').lowercase(Locale.US)
        when (command) {
            "/sms" -> {
                api.sendMessage(incomingChatId, "SMS export ban raha hai...")
                val result = ExportManager.sendSms(this, api, incomingChatId)
                val status = if (result.ok) {
                    "SMS export sent to Telegram"
                } else {
                    "SMS export failed: ${result.description}"
                }
                config.lastStatus = status
                updateNotification(status)
                if (!result.ok) {
                    api.sendMessage(incomingChatId, "SMS export failed: ${result.description}")
                }
            }

            "/calls" -> {
                api.sendMessage(incomingChatId, "Call history export ban rahi hai...")
                val result = ExportManager.sendCalls(this, api, incomingChatId)
                val status = if (result.ok) {
                    "Call history sent to Telegram"
                } else {
                    "Call export failed: ${result.description}"
                }
                config.lastStatus = status
                updateNotification(status)
                if (!result.ok) {
                    api.sendMessage(incomingChatId, "Call export failed: ${result.description}")
                }
            }

            "/hide" -> {
                val hidden = LauncherVisibility.setVisible(this, false)
                val reply = if (hidden) {
                    "App icon launcher se hide ho gaya.\n" +
                        "Unhide: /show ya dialer me *#*#4433#*#*"
                } else {
                    "App icon hide nahi hua. Dobara try karein."
                }
                api.sendMessage(incomingChatId, reply)
                config.lastStatus = if (hidden) "App icon hidden" else "Hide failed"
            }

            "/show" -> {
                val shown = LauncherVisibility.setVisible(this, true)
                val reply = if (shown) {
                    "App icon wapas visible ho gaya."
                } else {
                    "App icon show nahi hua. Settings → Apps se app kholein."
                }
                api.sendMessage(incomingChatId, reply)
                config.lastStatus = if (shown) "App icon visible" else "Show failed"
            }

            "/status" -> {
                val status = statusText()
                api.sendMessage(incomingChatId, status)
                config.lastStatus = "Status sent to Telegram"
            }

            "/help", "/start" -> {
                api.sendMessage(incomingChatId, helpText())
                config.lastStatus = "Help sent to Telegram"
            }

            else -> {
                api.sendMessage(
                    incomingChatId,
                    "Unknown command: $command\n\n" + helpText()
                )
            }
        }
    }

    private fun statusText(): String {
        val config = Config(this)
        val smsGranted = checkSelfPermission(Manifest.permission.READ_SMS) ==
            PackageManager.PERMISSION_GRANTED
        val callsGranted = checkSelfPermission(Manifest.permission.READ_CALL_LOG) ==
            PackageManager.PERMISSION_GRANTED
        val batteryManager = getSystemService(POWER_SERVICE) as? PowerManager
        val batteryIgnored = batteryManager?.isIgnoringBatteryOptimizations(packageName) == true

        return buildString {
            append("SMS Call Bridge status\n")
            append("Service: Running\n")
            append("SMS permission: ").append(if (smsGranted) "Granted" else "Missing").append("\n")
            append("Call log permission: ").append(if (callsGranted) "Granted" else "Missing").append("\n")
            append("Battery optimization: ")
                .append(if (batteryIgnored) "Disabled (good)" else "Enabled (may delay)")
                .append("\n")
            append("Launcher icon: ")
                .append(if (LauncherVisibility.isVisible(this@CommandService)) "Visible" else "Hidden")
                .append("\n")
            append("Chat ID: ").append(config.chatId).append("\n")
            append("Device: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL).append("\n")
            append("Checked: ").append(SmsStore.formatDate(System.currentTimeMillis()))
        }
    }

    private fun helpText(): String = buildString {
        append("SMS Call Bridge commands\n\n")
        append("/sms - Saare SMS ek TXT file me\n")
        append("/calls - Call history CSV file me\n")
        append("         (incoming, outgoing, missed + duration + date/time)\n")
        append("/status - Service aur permission status\n")
        append("/hide - App icon launcher se hide karein\n")
        append("/show - App icon wapas visible karein\n")
        append("/help - Yeh command list\n\n")
        append("Naye SMS automatically forward hote hain.\n")
        append("Sirf is configured chat se commands chal sakte hain.")
    }

    private fun updateNotification(text: String) {
        try {
            notificationManager?.notify(
                NotificationHelper.NOTIFICATION_ID,
                NotificationHelper.build(this, text)
            )
        } catch (_: Exception) {
            // Notification permission may be missing on Android 13+.
        }
    }

    companion object {
        @Volatile
        var isRunning: Boolean = false
            private set
    }
}
