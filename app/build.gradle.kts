import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

/**
 * Grab Public Partner API credentials are intentionally not committed. They are read from
 * the git-ignored local.properties file (or environment variables) and injected into BuildConfig.
 *
 * Shipping a client_secret inside an APK is only acceptable for local development/sideload
 * builds. A production deployment must proxy these calls through a backend.
 */
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) {
        file.inputStream().use { load(it) }
    }
}

fun configValue(key: String, envName: String, default: String = ""): String =
    localProperties.getProperty(key) ?: System.getenv(envName) ?: default

fun buildConfigString(value: String): String =
    "\"" + value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "\\r") + "\""

android {
    namespace = "sg.tehhanlin.ridecompare"
    compileSdk = 35

    defaultConfig {
        applicationId = "sg.tehhanlin.ridecompare"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "0.2.0"

        // Direct partner credentials are debug-only; release builds must use GRAB_PROXY_URL.
        buildConfigField("String", "GRAB_CLIENT_ID", "\"\"")
        buildConfigField("String", "GRAB_CLIENT_SECRET", "\"\"")
        buildConfigField("String", "GRAB_TOKEN_URL", buildConfigString(configValue("grab.tokenUrl", "GRAB_TOKEN_URL")))
        buildConfigField("String", "GRAB_ESTIMATE_URL", buildConfigString(configValue("grab.estimateUrl", "GRAB_ESTIMATE_URL")))
        buildConfigField("String", "GRAB_PROXY_URL", buildConfigString(configValue("grab.proxyUrl", "GRAB_PROXY_URL")))
    }

    buildTypes {
        debug {
            // Local prototyping only. See README; Grab requires secrets to stay in a backend.
            buildConfigField("String", "GRAB_CLIENT_ID", buildConfigString(configValue("grab.clientId", "GRAB_CLIENT_ID")))
            buildConfigField("String", "GRAB_CLIENT_SECRET", buildConfigString(configValue("grab.clientSecret", "GRAB_CLIENT_SECRET")))
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = false
        }
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
