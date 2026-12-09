plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Release builds pass both from the android-vX.Y.Z tag (.github/workflows/release-android.yml);
// local builds use the defaults. versionCode = major * 10000 + minor * 100 + patch, so
// 1.0.0 -> 10000, and it must grow with every release or Android refuses the update.
val appVersionName = providers.gradleProperty("versionName").orElse("1.0.0").get()
val appVersionCode = providers.gradleProperty("versionCode").orElse("10000").get().toInt()

// The release signing key: a Gradle property or environment variable of the same name.
// Without ANDROID_KEYSTORE_PATH (e.g. on a developer machine) the release build stays
// unsigned and debug builds are unaffected. The keystore itself is never committed.
fun signingValue(name: String): String? =
    providers.gradleProperty(name).orElse(providers.environmentVariable(name)).orNull

val releaseKeystore = signingValue("ANDROID_KEYSTORE_PATH")

android {
    namespace = "eu.schicht8.aiquota"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "eu.schicht8.aiquota"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.compileSdk.get().toInt()
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = signingValue("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = signingValue("ANDROID_KEY_ALIAS")
                keyPassword = signingValue("ANDROID_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        // Its own application ID, so a debug build installs next to the release APK (#22) and
        // never touches its accounts and history.
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += listOf("META-INF/LICENSE*", "META-INF/NOTICE*")
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.activity.compose)
    implementation(libs.browser)
    implementation(libs.work.runtime.ktx)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.ui.text.google.fonts)
    debugImplementation(libs.compose.ui.tooling)
}
