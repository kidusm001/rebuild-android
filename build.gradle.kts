// The Android Gradle Plugin asks for older versions of these. They only run on the build machine; none is in the app.
buildscript {
    dependencies {
        constraints {
            add("classpath", "org.bouncycastle:bcprov-jdk18on:1.85")
            add("classpath", "org.bouncycastle:bcpkix-jdk18on:1.85")
            add("classpath", "com.google.guava:guava:33.7.2-jre")
        }
    }
}

plugins {
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.1.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.20" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.1.20" apply false
}
