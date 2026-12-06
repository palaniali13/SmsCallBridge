package com.palaniali13.smscallbridge

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * The launcher entry is an activity-alias, so it can be disabled/enabled at
 * runtime without killing the app or its foreground service.
 */
object LauncherVisibility {

    private fun alias(context: Context): ComponentName =
        ComponentName(context.packageName, context.packageName + ".LauncherAlias")

    fun isVisible(context: Context): Boolean {
        return try {
            context.packageManager.getComponentEnabledSetting(alias(context)) !=
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        } catch (_: Exception) {
            true
        }
    }

    fun setVisible(context: Context, visible: Boolean): Boolean {
        return try {
            context.packageManager.setComponentEnabledSetting(
                alias(context),
                if (visible) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                },
                PackageManager.DONT_KILL_APP
            )
            true
        } catch (_: Exception) {
            false
        }
    }
}
