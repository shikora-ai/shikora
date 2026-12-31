import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Development-only settings, read from the untracked local.properties file.
// They are compiled into debug builds only; release builds get empty strings.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val devSettings = listOf(
    "VOICE_PROVIDER",
    "AZURE_OPENAI_ENDPOINT",
    "AZURE_OPENAI_API_KEY",
    "AZURE_OPENAI_DEPLOYMENT",
    "OPENAI_API_KEY",
    "GEMINI_API_KEY",
)

android {
    namespace = "app.shikora"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.shikora"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }

    flavorDimensions += "distribution"
    productFlavors {
        // Follows Google Play policy.
        create("play") {
            dimension = "distribution"
            isDefault = true
        }
        // GitHub Releases; may request extra permissions later.
        create("full") {
            dimension = "distribution"
            applicationIdSuffix = ".full"
        }
    }

    buildTypes {
        debug {
            devSettings.forEach { name ->
                val value = localProperties.getProperty(name, "").trim()
                buildConfigField("String", "DEV_$name", "\"$value\"")
            }
        }
        release {
            devSettings.forEach { name ->
                buildConfigField("String", "DEV_$name", "\"\"")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Lets unit tests run code that writes to Logcat.
    testOptions { unitTests.isReturnDefaultValues = true }

    buildFeatures {
        buildConfig = true
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.okhttp)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.okhttp.mockwebserver)
}
