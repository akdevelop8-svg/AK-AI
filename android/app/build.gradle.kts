plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.akdevelop.akai"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.akdevelop.akai"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
    }
}
