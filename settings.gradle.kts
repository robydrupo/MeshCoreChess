plugins {
    // Downloads a Java 17 for the toolchain when none is installed where Gradle looks (e.g. VS Code's Gradle, or a
    // Homebrew JDK that macOS does not know about). An installed Java 17 is used first.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "meshcorechess"

// core: the game, protocol and client in plain Java, shared by every app. desktop: the Swing app (MES-21).
include("core", "desktop")

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        // chesslib is published only on JitPack; nothing else may come from there
        exclusiveContent {
            forRepository { maven("https://jitpack.io") }
            filter { includeGroup("com.github.bhlangonijr") }
        }
    }
}
