import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hasSigning = keystoreProps.getProperty("storeFile") != null
val defaultServerUrl = (project.findProperty("serverUrl") as String?)
    ?: System.getenv("MEDIAHUB_SERVER_URL")
    ?: "http://192.168.1.100:3000"

android {
    namespace = "local.mediahub.tv"
    compileSdk = 34

    defaultConfig {
        applicationId = "local.mediahub.tv"
        // Without this AGP uses the legacy JUnit3 runner, which finds none of
        // the Compose tests and reports "Starting 0 tests" — a green build that
        // ran nothing.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        minSdk = 28
        targetSdk = 34
        versionCode = 161
        versionName = "1.0.0"

        buildConfigField("String", "DEFAULT_SERVER_URL", "\"$defaultServerUrl\"")

        // Frame-time telemetry, off in shipped builds and switched on with
        //   ./gradlew :app:assembleRelease -PframeStats=true
        // so the same release build, with R8 and the real ABI, can be measured
        // on the television. Debug builds always have it on (see FrameStats).
        buildConfigField(
            "boolean",
            "FRAME_STATS",
            ((project.findProperty("frameStats") as String?)?.toBoolean() ?: false).toString()
        )

        // The Google TV Streamer this ships to runs 32-bit userspace
        // (zygote32, abilist = armeabi-v7a), so only that ABI is ever loaded.
        // Shipping the other three copies of VLC's native libraries cost ~139 MB
        // of APK for code no device here can execute.
        ndk {
            abiFilters += listOf("armeabi-v7a")
        }
    }

    signingConfigs {
        if (hasSigning) {
            create("mediahub") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile", "mediahub-tv.keystore").removePrefix("../"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            if (hasSigning) signingConfig = signingConfigs.getByName("mediahub")
            isDebuggable = true
            // The emulator this is tested on is x86; the television is 32-bit
            // ARM. Release keeps the ARM-only filter, so nothing extra ships.
            ndk {
                abiFilters.clear()
                abiFilters += listOf("armeabi-v7a", "x86")
            }
        }
        release {
            if (hasSigning) signingConfig = signingConfigs.getByName("mediahub")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            isDebuggable = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf("-opt-in=kotlin.RequiresOptIn")
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/DEPENDENCIES",
            "META-INF/*.kotlin_module"
        )
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.2")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Google TV home screen: Watch Next rows and "Recommended For You" channels.
    implementation("androidx.tvprovider:tvprovider:1.0.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // Playback: Media3/ExoPlayer primary, libVLC as a compatibility fallback.
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.4.1")
    implementation("androidx.media3:media3-extractor:1.4.1")
    implementation("org.videolan.android:libvlc-all:3.6.0")

    // Images
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-svg:2.7.0")

    // QR codes. The server only renders SVG, which Android cannot draw natively,
    // so the phone-facing sign-in and Watch Party codes are generated on-device.
    implementation("com.google.zxing:core:3.5.3")

    // Networking / serialisation / storage
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
