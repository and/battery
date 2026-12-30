package com.anddev.batteryalert

import android.app.Application
import android.graphics.Typeface
import android.os.Build

class MainApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        LegacySettings.import(this)
    }

    /** The app's variable font. Phones before Android 8 fall back to the system font. */
    fun archivo(weight: Int, width: Float = 100f): Typeface {
        if (Build.VERSION.SDK_INT < 26) return if (weight >= 700) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        return Typeface.Builder(assets, "fonts/Archivo.ttf")
            .setFontVariationSettings("'wght' $weight, 'wdth' $width")
            .build() ?: Typeface.DEFAULT_BOLD
    }
}
