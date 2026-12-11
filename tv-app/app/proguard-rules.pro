# MediaHub TV — R8 keep rules.
#
# The goal is to shrink the APK without changing behaviour. Everything here is
# either (a) reached only through reflection/JNI/serialisation, so R8 cannot see
# the edge, or (b) a library whose own consumer rules are incomplete.

# ---------------------------------------------------------------- serialisation
# kotlinx.serialization generates a `$serializer` per @Serializable class and
# resolves it through the companion. R8 must not rename or strip either.
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class local.mediahub.tv.**$$serializer { *; }
-keepclassmembers class local.mediahub.tv.** {
    *** Companion;
}
-keepclasseswithmembers class local.mediahub.tv.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# ------------------------------------------------------------------ media / VLC
# libVLC talks to its native side over JNI by class and method name.
-keep class org.videolan.libvlc.** { *; }
-keep class org.videolan.medialibrary.** { *; }
-dontwarn org.videolan.**

# Media3/ExoPlayer resolves some components reflectively.
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# -------------------------------------------------------------- networking
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# ------------------------------------------------------------------- images
-dontwarn coil.**
-dontwarn coil3.**

# --------------------------------------------------------------- QR / zxing
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**

# --------------------------------------------------------------- misc warnings
-dontwarn kotlinx.coroutines.**
-dontwarn org.slf4j.**

# ---------------------------------------------------------- compose lifecycle
# R8 full mode can strip the CompositionLocal provider that ComponentActivity
# installs, which leaves LocalLifecycleOwner absent at runtime and crashes on
# launch. Keep the provider entry points.
-keep class androidx.compose.ui.platform.AndroidCompositionLocals_androidKt { *; }
-keep class androidx.lifecycle.compose.LocalLifecycleOwnerKt { *; }
