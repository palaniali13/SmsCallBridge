package com.palaniali13.smscallbridge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val config = Config(context)
        if (!config.isConfigured || !config.serviceEnabled) return
        try {
            ContextCompat.startForegroundService(
                context,
                Intent(context, CommandService::class.java)
            )
        } catch (_: Exception) {
            // Some OEMs block background foreground-service starts; user can open the app.
        }
    }
}
