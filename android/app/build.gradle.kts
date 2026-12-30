plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

fun secret(name: String): String =
    System.getenv(name) ?: providers.gradleProperty(name).orNull ?: ""

android {
    namespace = "com.anddev.batteryalert"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.anddev.batteryalert"
        minSdk = 24
        targetSdk = 36
        versionCode = 20
        versionName = "2.0.0"
    }
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        create("release") {
            storeFile = file("battery-alert-release.keystore")
            storePassword = secret("BATTERY_ALERT_STORE_PASSWORD")
            keyAlias = "battery-alert"
            keyPassword = secret("BATTERY_ALERT_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")

    testImplementation("junit:junit:4.13.2")
}
