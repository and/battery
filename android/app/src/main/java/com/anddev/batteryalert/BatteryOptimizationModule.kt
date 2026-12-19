package com.anddev.batteryalert

import android.app.Activity
import android.app.ActivityManager
import com.facebook.react.bridge.BaseActivityEventListener
import com.facebook.react.bridge.LifecycleEventListener
import java.util.concurrent.atomic.AtomicInteger
import android.content.Context
import android.content.Intent
import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.bridge.Promise

class BatteryOptimizationModule(reactContext: ReactApplicationContext) :
    ReactContextBaseJavaModule(reactContext) {

    override fun getName() = "BatteryOptimization"

    @ReactMethod
    fun isBackgroundRestricted(promise: Promise) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            promise.resolve(false)
            return
        }
        val manager = reactApplicationContext.getSystemService(ActivityManager::class.java)
        promise.resolve(manager?.isBackgroundRestricted ?: false)
    }

    @ReactMethod
    fun isIgnoringBatteryOptimizations(promise: Promise) {
        val pm = reactApplicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        promise.resolve(pm.isIgnoringBatteryOptimizations(reactApplicationContext.packageName))
    }

    @ReactMethod
    fun openBatterySettings() {
        val context = reactApplicationContext
        val packageUri = Uri.parse("package:${context.packageName}")
        val intents = listOf(
            Intent("android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL", packageUri),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        )
        for (intent in intents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
    }

    private val nextRequestCode = AtomicInteger(7240)

    @ReactMethod
    fun requestIgnoreBatteryOptimizations(promise: Promise) {
        val activity = reactApplicationContext.currentActivity ?: return promise.resolve(null)
        val request = nextRequestCode.getAndIncrement()
        var settled = false
        var activityListener: BaseActivityEventListener? = null
        var lifecycleListener: LifecycleEventListener? = null
        fun cleanup(error: String? = null) {
            if (settled) return
            settled = true
            activityListener?.let { reactApplicationContext.removeActivityEventListener(it) }
            lifecycleListener?.let { reactApplicationContext.removeLifecycleEventListener(it) }
            if (error != null) promise.reject("ERROR", error) else promise.resolve(null)
        }
        activityListener = object : BaseActivityEventListener() {
            override fun onActivityResult(activity: Activity, requestCode: Int, resultCode: Int, data: Intent?) {
                if (requestCode != request) return
                cleanup()
            }
        }
        lifecycleListener = object : LifecycleEventListener {
            override fun onHostResume() {}
            override fun onHostPause() {}
            override fun onHostDestroy() = cleanup()
        }
        reactApplicationContext.addActivityEventListener(activityListener)
        reactApplicationContext.addLifecycleEventListener(lifecycleListener)
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${reactApplicationContext.packageName}")
            }
            activity.startActivityForResult(intent, request)
        } catch (e: Exception) {
            cleanup(e.message)
        }
    }
}
