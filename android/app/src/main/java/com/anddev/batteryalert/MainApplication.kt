package com.anddev.batteryalert

import android.app.Application
import com.facebook.react.PackageList
import com.facebook.react.ReactApplication
import com.facebook.react.ReactHost
import com.facebook.react.ReactNativeApplicationEntryPoint.loadReactNative
import com.facebook.react.defaults.DefaultReactHost.getDefaultReactHost

class MainApplication : Application(), ReactApplication {

  override val reactHost: ReactHost by lazy {
    getDefaultReactHost(
      context = applicationContext,
      packageList =
        PackageList(this).packages.apply {
          add(BatteryOptimizationPackage())
          add(NativeSettingsPackage())
        },
    )
  }

  override fun onCreate() {
    super.onCreate()
    loadReactNative(this)
    val fonts = com.facebook.react.common.assets.ReactFontManager.getInstance()
    fonts.setTypeface("ArchivoBold", 0, archivo(700))
    fonts.setTypeface("ArchivoNarrow", 0, archivo(900, 62.5f))
  }

  fun archivo(weight: Int, width: Float = 100f): android.graphics.Typeface {
    if (android.os.Build.VERSION.SDK_INT < 26) return android.graphics.Typeface.DEFAULT_BOLD
    return android.graphics.Typeface.Builder(assets, "fonts/Archivo.ttf")
      .setFontVariationSettings("'wght' $weight, 'wdth' $width")
      .build() ?: android.graphics.Typeface.DEFAULT_BOLD
  }
}
