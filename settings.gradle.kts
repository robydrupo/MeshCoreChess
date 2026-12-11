pluginManagement {
    repositories {
        gradlePluginPortal()
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.google.*")
            }
        }
    }
    plugins {
        id("com.android.application") version "9.5.3"
        id("org.jetbrains.kotlin.plugin.compose") version "2.5.0"
        id("ru.vyarus.animalsniffer") version "2.0.1"
    }
}

plugins {
    // Downloads a Java 17 for the toolchain when none is installed where Gradle looks (e.g. VS Code's Gradle, or a
    // Homebrew JDK that macOS does not know about). An installed Java 17 is used first.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "meshcorechess"

// core: the game, protocol and client in plain Java, shared by every app. desktop: the Swing app (MES-21).
include("core", "desktop")

// android: the Android app (MES-22). Built only where an Android SDK is installed, so the desktop app and the tests
// still build with Java alone.
val androidSdk = listOf(System.getenv("ANDROID_HOME"), System.getenv("ANDROID_SDK_ROOT"))
    .firstOrNull { !it.isNullOrBlank() }
    ?: file("local.properties").takeIf { it.isFile }?.readLines()
        ?.firstOrNull { it.startsWith("sdk.dir=") }?.substringAfter("=")
if (androidSdk != null && file(androidSdk).isDirectory) {
    include("android")
} else {
    println("No Android SDK found (ANDROID_HOME or sdk.dir in local.properties): the android module is skipped.")
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.google.*")
            }
        }
        // chesslib is published only on JitPack; nothing else may come from there
        exclusiveContent {
            forRepository { maven("https://jitpack.io") }
            filter { includeGroup("com.github.bhlangonijr") }
        }
    }
}
