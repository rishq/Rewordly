import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
    alias(libs.plugins.ktlint)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

/** Resolves a config value from env var, then local.properties, then Gradle properties. */
fun configValue(name: String): String? =
    System.getenv(name) ?: localProperties.getProperty(name) ?: providers.gradleProperty(name).orNull

val apiBaseUrl: String = configValue("REWORDLY_API_BASE_URL") ?: "https://api.rewordly.invalid/"
val releaseKeystorePath: String? = configValue("REWORDLY_KEYSTORE_PATH")

/**
 * The release workflow derives these from the git tag, so a published APK never claims the placeholder
 * version. Left unset, a local build keeps the values below.
 */
val versionNameOverride: String? = configValue("REWORDLY_VERSION_NAME")
val versionCodeOverride: Int? = configValue("REWORDLY_VERSION_CODE")?.toIntOrNull()

android {
    namespace = "com.rewordly.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.rewordly.app"
        minSdk = 26
        targetSdk = 35
        versionCode = versionCodeOverride ?: 7
        versionName = versionNameOverride ?: "0.1.5"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true
        manifestPlaceholders["appLabel"] = "@string/app_name"

        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")

        // Rewordly ships Russian (the default `values/`) and English (`values-en/`) only. Without this,
        // every AndroidX/Material library drags in its own translations for ~100 locales, which was the
        // single largest thing in the resource table. Keep the two locales the app actually speaks.
        resourceConfigurations += listOf("en", "ru")
    }

    signingConfigs {
        if (releaseKeystorePath != null) {
            create("release") {
                storeFile = file(releaseKeystorePath)
                storePassword = configValue("REWORDLY_KEYSTORE_PASSWORD")
                keyAlias = configValue("REWORDLY_KEY_ALIAS")
                keyPassword = configValue("REWORDLY_KEY_PASSWORD")
                // Explicit so key-rotation attestations survive updates even if AGP defaults change.
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            manifestPlaceholders["appLabel"] = "Rewordly TEST"
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        generateLocaleConfig = true
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
        lintConfig = file("lint.xml")
        htmlReport = true
        xmlReport = false
    }

    sourceSets {
        // Exported Room schemas let MigrationTestHelper replay every migration on a device.
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            // kotlinx-coroutines-core ships a debug-agent probe class that no device needs.
            excludes += "/DebugProbesKt.bin"
        }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

ktlint {
    android.set(true)
    filter {
        exclude { it.file.path.contains("/build/") }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)

    implementation(libs.retrofit.core)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp.core)
    debugImplementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
