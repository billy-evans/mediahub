import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

val keystoreProps = Properties().apply {
    val candidates = listOfNotNull(
        (project.findProperty("mobileKeystoreProps") as String?)?.let { file(it) },
        rootProject.file("keystore.properties").takeIf { it.exists() },
        File(System.getProperty("user.home"), ".config/watchtower/keystore.properties").takeIf { it.exists() }
    )
    candidates.firstOrNull()?.inputStream()?.use { load(it) }
}
val hasSigning = keystoreProps.getProperty("storeFile") != null

fun buildDefaultUrl(propName: String, vararg envNames: String): String {
    val envVal = envNames.firstNotNullOfOrNull { System.getenv(it)?.trim()?.takeIf(String::isNotEmpty) }
    val v = (localProps.getProperty(propName) ?: envVal ?: "").trim()
    return v.replace("\"", "\\\"")
}

android {
    namespace = "local.mediahub.mobile"
    compileSdk = 36

    defaultConfig {
        applicationId = "local.mediahub.mobile"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "2.0.0"

        // Zero localhost defaults and zero personal URLs in public source.
        // Optional build-time defaults can be injected via local.properties or env.
        buildConfigField("String", "DEFAULT_PRIMARY_URL", "\"${buildDefaultUrl("mediahub.primaryUrl", "MEDIAHUB_DEFAULT_PRIMARY_URL", "DEFAULT_PRIMARY_URL")}\"")
        buildConfigField("String", "DEFAULT_FALLBACK_URL", "\"${buildDefaultUrl("mediahub.fallbackUrl", "MEDIAHUB_DEFAULT_FALLBACK_URL", "DEFAULT_FALLBACK_URL")}\"")
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("direct") {
            dimension = "distribution"
        }
        create("playStore") {
            dimension = "distribution"
        }
    }

    signingConfigs {
        if (hasSigning) {
            create("release") {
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
            if (hasSigning) signingConfig = signingConfigs.getByName("release")
        }
        release {
            if (hasSigning) signingConfig = signingConfigs.getByName("release")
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

    testOptions {
        unitTests.isReturnDefaultValues = true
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
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Media3 ExoPlayer (universal ABI — runs natively on arm64 phones & x86_64 emulators)
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.4.1")

    // Images
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Networking / serialisation / storage
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
