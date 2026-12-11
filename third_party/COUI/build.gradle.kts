import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    android {
        namespace = "io.github.suqi8.coui.kmp.ui"
        compileSdk = 37
        minSdk = 31
        androidResources.enable = true
        compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
    }

    sourceSets {
        androidMain.dependencies {
            api("org.jetbrains.compose.foundation:foundation:1.11.1")
            implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
            implementation("androidx.navigationevent:navigationevent-compose:1.1.2")
            implementation("com.materialkolor:material-color-utilities:5.0.0")
        }
    }
}
