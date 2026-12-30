package com.anddev.batteryalert

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.anddev.batteryalert.ui.HomeScreen
import com.anddev.batteryalert.ui.Onboarding

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Every page paints its own colour behind the navigation buttons.
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        val alarms = Alarms(this)
        if (!alarms.needsSetup) alarms.apply()
        setContent {
            var setup by remember { mutableStateOf(alarms.needsSetup) }
            if (setup) Onboarding(alarms) { alarms.finishSetup(); setup = false }
            else HomeScreen(alarms)
        }
    }
}
