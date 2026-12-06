package com.palaniali13.smscallbridge

import android.content.Context
import android.content.SharedPreferences

class Config(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var botToken: String
        get() = prefs.getString(KEY_BOT_TOKEN, "").orEmpty()
            .ifBlank { BuildConfig.DEFAULT_BOT_TOKEN }
        set(value) {
            val trimmed = value.trim()
            val changed = trimmed != botToken
            val editor = prefs.edit().putString(KEY_BOT_TOKEN, trimmed)
            if (changed) {
                // Update IDs belong to the bot; a new bot starts from a clean offset.
                editor.putLong(KEY_LAST_UPDATE_ID, 0L)
            }
            editor.apply()
        }

    var chatId: String
        get() = prefs.getString(KEY_CHAT_ID, "").orEmpty()
            .ifBlank { BuildConfig.DEFAULT_CHAT_ID }
        set(value) = prefs.edit().putString(KEY_CHAT_ID, value.trim()).apply()

    var lastUpdateId: Long
        get() = prefs.getLong(KEY_LAST_UPDATE_ID, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_UPDATE_ID, value).apply()

    var serviceEnabled: Boolean
        get() = prefs.getBoolean(KEY_SERVICE_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_SERVICE_ENABLED, value).apply()

    var autoStartDone: Boolean
        get() = prefs.getBoolean(KEY_AUTO_START_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_START_DONE, value).apply()

    var lastStatus: String
        get() = prefs.getString(KEY_LAST_STATUS, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_LAST_STATUS, value).apply()

    val isConfigured: Boolean
        get() = botToken.isNotBlank() && chatId.isNotBlank()

    companion object {
        private const val PREFS_NAME = "sms_call_bridge"
        private const val KEY_BOT_TOKEN = "bot_token"
        private const val KEY_CHAT_ID = "chat_id"
        private const val KEY_LAST_UPDATE_ID = "last_update_id"
        private const val KEY_SERVICE_ENABLED = "service_enabled"
        private const val KEY_AUTO_START_DONE = "auto_start_done"
        private const val KEY_LAST_STATUS = "last_status"
    }
}
