// Top-level build file. Plugins are declared here with "apply false" so every
// module uses the same versions; each module then applies what it needs.
plugins {
    alias(libs.plugins.android.application) apply false
    // AGP 9 compiles Kotlin by itself ("built-in Kotlin"). Declaring the Kotlin
    // plugin here (not applying it) only pins the Kotlin version so it matches
    // the Compose compiler plugin below.
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.google.services) apply false
}
