# R8 / ProGuard rules for Watchtower.

# Tink (via androidx.security:security-crypto) references Error Prone annotations
# that are compile-time only and absent from the runtime classpath. They are not
# needed at runtime; silence the missing-class check.
-dontwarn com.google.errorprone.annotations.**
-dontwarn com.google.crypto.tink.**

# Tink registers its primitives reflectively; keep the implementation classes.
-keep class com.google.crypto.tink.** { *; }
-keep class com.google.crypto.tink.subtle.** { *; }

# kotlinx.serialization: keep generated serializers for our models.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class local.mediahub.watchtower.domain.**$$serializer { *; }
-keepclassmembers class local.mediahub.watchtower.domain.** {
    *** Companion;
}
-keepclasseswithmembers class local.mediahub.watchtower.domain.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp / Okio platform warnings.
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Glance widget receivers and tile service are referenced from the manifest.
-keep class local.mediahub.watchtower.work.** { *; }

# Compose < 1.7 + lifecycle 2.8: androidx.lifecycle.compose.LocalLifecycleOwner is
# provided by a reflection bridge into the older androidx.compose.ui.platform
# one. R8 strips that class, so reading the CompositionLocal throws
# "CompositionLocal LocalLifecycleOwner not present" in release builds only.
# The app reads the Activity's lifecycle directly now, but keep the bridge target
# so a future collectAsStateWithLifecycle() cannot reintroduce the crash.
-keep class androidx.compose.ui.platform.AndroidCompositionLocals_androidKt { *; }
