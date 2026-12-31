plugins {
    alias(libs.plugins.android.application) apply false
    // Also pins the Kotlin version used by AGP's built-in Kotlin support.
    alias(libs.plugins.kotlin.compose) apply false
}
