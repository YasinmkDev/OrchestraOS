// Root build file — plugin versions only; applied per-module.
// Versions verified as existing releases at authoring time (2026-11-27);
// re-verify at first Gradle sync.
plugins {
    id("com.android.application") version "8.13.1" apply false
    id("org.jetbrains.kotlin.android") version "2.2.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21" apply false
    id("com.google.gms.google-services") version "4.4.3" apply false
}
