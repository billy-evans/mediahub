import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Signing material lives OUTSIDE the repo. Either point at it with
// -PwatchtowerKeystoreProps=/path/to/keystore.properties, drop a
// keystore.properties in the repo root (gitignored), or keep it at
// ~/.config/watchtower/keystore.properties. If none is found, debug builds are
// signed with the Android debug key and release builds are left unsigned.
val keystoreProps = Properties().apply {
    val candidates = listOfNotNull(
        (project.findProperty("watchtowerKeystoreProps") as String?)?.let { file(it) },
        rootProject.file("keystore.properties").takeIf { it.exists() },
        File(System.getProperty("user.home"), ".config/watchtower/keystore.properties").takeIf { it.exists() }
    )
    candidates.firstOrNull()?.inputStream()?.use { load(it) }
}
val hasSigning = keystoreProps.getProperty("storeFile") != null

android {
    namespace = "local.mediahub.watchtower"
    // 36 so the API 36 test stack (androidx.test 1.7 / Espresso 3.7) resolves;
    // targetSdk stays 34 so runtime behaviour is unchanged.
    compileSdk = 36

    defaultConfig {
        applicationId = "local.mediahub.watchtower"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        minSdk = 26
        targetSdk = 34
        versionCode = 15
        versionName = "1.8.0"
        resourceConfigurations += listOf("en")

        val defaultUrl = (project.findProperty("defaultServerUrl") as String?) ?: System.getenv("MEDIAHUB_SERVER_URL") ?: "http://192.168.1.100:3000"
        val prodUrl = (project.findProperty("productionServerUrl") as String?) ?: defaultUrl
        val stagingUrl = (project.findProperty("stagingServerUrl") as String?) ?: "http://192.168.1.100:3001"
        val funnelUrl = (project.findProperty("funnelUrl") as String?) ?: System.getenv("MEDIAHUB_FUNNEL_URL") ?: ""
        buildConfigField("String", "DEFAULT_SERVER_URL", "\"$defaultUrl\"")
        buildConfigField("String", "PRODUCTION_SERVER_URL", "\"$prodUrl\"")
        buildConfigField("String", "STAGING_SERVER_URL", "\"$stagingUrl\"")
        buildConfigField("String", "FUNNEL_URL", "\"$funnelUrl\"")
        vectorDrawables.useSupportLibrary = true
    }

    signingConfigs {
        if (hasSigning) {
            create("watchtower") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            isDebuggable = true
            if (hasSigning) signingConfig = signingConfigs.getByName("watchtower")
        }
        release {
            if (hasSigning) signingConfig = signingConfigs.getByName("watchtower")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            isDebuggable = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf("-opt-in=kotlin.RequiresOptIn", "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api", "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi")
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/DEPENDENCIES", "META-INF/*.kotlin_module")
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-process:2.8.2")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.biometric:biometric:1.1.0")

    implementation("androidx.glance:glance-appwidget:1.1.0")
    implementation("androidx.glance:glance-material3:1.1.0")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.google.zxing:core:3.5.3")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    // Espresso 3.6.1 and older reflect InputManager.getInstance(), which was
    // removed in API 35; 3.7.0 is the first release that runs on the API 36
    // S24 Ultra image. Requires compileSdk 35+.
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}
