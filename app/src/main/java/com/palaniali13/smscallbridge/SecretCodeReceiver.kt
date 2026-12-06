package com.palaniali13.smscallbridge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

/**
 * Backup way to bring the launcher icon back:
 * dial *#*#4433#*#* from the phone dialer.
 */
class SecretCodeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "android.provider.Telephony.SECRET_CODE") return
        if (intent.data?.host != "4433") return

        val shown = LauncherVisibility.setVisible(context, true)
        Toast.makeText(
            context,
            if (shown) "SMS Call Bridge icon visible" else "Could not show app icon",
            Toast.LENGTH_LONG
        ).show()
    }
}
