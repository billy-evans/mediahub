// Toolchain pinned to the versions already proven on this machine (the MediaHub
// TV app builds with these), so the Watchtower build does not have to fetch a
// new Android Gradle Plugin, Kotlin or Compose compiler onto a 9 GB box.
plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "1.9.24" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "1.9.24" apply false
}
