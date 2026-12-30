package com.anddev.batteryalert

import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/** Android 14 and later can stop an app from opening its alarm over the lock screen. */
internal object FullScreenAccess {
    fun allowed(context: Context) = Build.VERSION.SDK_INT < 34 ||
        context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    fun openSettings(context: Context) {
        if (Build.VERSION.SDK_INT < 34) return
        val app = Uri.parse("package:${context.packageName}")
        for (action in listOf(
            Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        )) {
            try {
                context.startActivity(Intent(action, app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
            }
        }
    }
}
