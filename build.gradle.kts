plugins {
    java
    application
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(17) }
}

repositories {
    mavenCentral()
    // chesslib is published only on JitPack; nothing else may come from there
    exclusiveContent {
        forRepository { maven("https://jitpack.io") }
        filter { includeGroup("com.github.bhlangonijr") }
    }
}

val cucumberVersion = "7.15.0"
val junitVersion = "5.10.2"

dependencies {
    implementation("com.github.bhlangonijr:chesslib:1.3.7") // Apache-2.0, rules engine (only via meshcorechess.rules)
    // Bluetooth (only via meshcorechess.ble). 1.4.0 is under BUSL-1.1, accepted by the owner; 1.5.0 and later
    // move to NCSL-1.0: check before upgrading. Bundles native libraries for macOS, Windows and Linux.
    implementation("org.simpleble:simplejavable:1.4.0")
    testImplementation(platform("org.junit:junit-bom:$junitVersion"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("io.cucumber:cucumber-java:$cucumberVersion")
    testImplementation("io.cucumber:cucumber-junit-platform-engine:$cucumberVersion")
    testImplementation("io.cucumber:cucumber-picocontainer:$cucumberVersion")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

application {
    mainClass = "meshcorechess.Main"
}

val appVersion = "1.0.0"
tasks.jar {
    manifest { attributes("Implementation-Title" to "MeshCore Chess", "Implementation-Version" to appVersion) }
}

tasks.test {
    useJUnitPlatform {
        excludeTags("radio")
    }
    // Scenarios live outside the source tree, in specs/scenarios (see CLAUDE.md).
    systemProperty("cucumber.features", file("specs/scenarios").absolutePath)
    systemProperty("cucumber.glue", "meshcorechess.steps")
    systemProperty("cucumber.plugin", "pretty, summary")
    systemProperty("cucumber.ansi-colors.disabled", "true")
    systemProperty("cucumber.filter.tags", "not @radio")
    inputs.dir("specs")
    testLogging {
        events("passed", "skipped", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = true
    }
}

// Two players on fake radios, in two windows: no real radio is used (MES-17).
tasks.register<JavaExec>("demo") {
    group = "application"
    description = "Opens two client windows playing each other over fake radios (no real radio)."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "meshcorechess.demo.TwoPlayerDemo"
    javaLauncher = javaToolchains.launcherFor(java.toolchain)
}

// The README's pictures: two fictional players on fake radios, windows saved as PNGs (nothing transmitted).
tasks.register<JavaExec>("screenshots") {
    group = "documentation"
    description = "Saves the README screenshots in docs/screenshots (fake radios only)."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "meshcorechess.demo.ReadmeScreenshots"
    javaLauncher = javaToolchains.launcherFor(java.toolchain)
    args(layout.projectDirectory.dir("docs/screenshots").asFile.path)
}

// Tests on the owner's real radio (MES-18): run only by the owner. Without -Psend=yes nothing is transmitted.
// ./gradlew radioTest -Pradio="MeshCore-..." [-Psend=yes -Pcontact="..."] [-Plistener="MeshCore-..."]
tasks.register<Test>("radioTest") {
    group = "verification"
    description = "Tests on a real radio over Bluetooth (owner only; see RealRadioTest)."
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform { includeTags("radio") }
    filter { includeTestsMatching("meshcorechess.radio.*") }
    outputs.upToDateWhen { false }
    for (p in listOf("radio", "send", "contact", "listener")) {
        project.findProperty(p)?.let { systemProperty(p, it.toString()) }
    }
    testLogging {
        events("passed", "skipped", "failed")
        showStandardStreams = true
    }
}

// An installer with its own Java runtime, for the system this runs on (jpackage cannot build for another one):
// .dmg on macOS, .msi on Windows (needs the WiX Toolset), .deb on Linux. Output in build/installer. (MES-18)
tasks.register("packageApp") {
    group = "distribution"
    description = "Builds an installer for this system with jpackage."
    dependsOn("installDist")
    val launcher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(17) }
    doLast {
        val bin = launcher.get().metadata.installationPath.file("bin").asFile
        val os = System.getProperty("os.name").lowercase()
        val exe = if (os.startsWith("windows")) "jpackage.exe" else "jpackage"
        val jpackage = File(bin, exe).absolutePath
        val lib = layout.buildDirectory.dir("install/meshcorechess/lib").get().asFile
        val out = layout.buildDirectory.dir("installer").get().asFile
        out.deleteRecursively()
        val mainJar = lib.listFiles()!!.first { it.name.startsWith("meshcorechess") }.name
        // icons made from packaging/icon/icon-1024.png (see packaging/icon/README.md)
        val iconType = if (os.startsWith("mac")) "icns" else if (os.startsWith("windows")) "ico" else "png"
        val common = listOf(
            "--name", "MeshCore Chess", "--app-version", appVersion, "--vendor", "MeshCore Chess",
            "--description", "Chess over MeshCore direct messages",
            "--input", lib.absolutePath, "--main-jar", mainJar, "--main-class", "meshcorechess.Main",
            "--icon", file("packaging/icon/MeshCoreChess." + iconType).absolutePath,
            "--dest", out.absolutePath)
        fun run(args: List<String>) {
            val p = ProcessBuilder(listOf(jpackage) + args).inheritIO().start()
            check(p.waitFor() == 0) { "jpackage failed" }
        }
        when {
            os.startsWith("mac") -> {
                // macOS asks before an app uses Bluetooth, and stops an app that does not say why.
                val image = File(out, "image")
                run(common.map { if (it == out.absolutePath) image.absolutePath else it } +
                    listOf("--type", "app-image", "--mac-package-identifier", "meshcorechess.app"))
                val app = File(image, "MeshCore Chess.app")
                val plist = File(app, "Contents/Info.plist").absolutePath
                val why = "MeshCore Chess talks to your MeshCore radio over Bluetooth."
                check(ProcessBuilder("/usr/libexec/PlistBuddy", "-c",
                    "Add :NSBluetoothAlwaysUsageDescription string $why", plist).inheritIO().start()
                    .waitFor() == 0)
                run(listOf("--type", "dmg", "--app-image", app.absolutePath, "--name", "MeshCore Chess",
                    "--app-version", appVersion, "--dest", out.absolutePath))
            }
            os.startsWith("windows") -> run(common + listOf("--type", "msi", "--win-menu", "--win-shortcut",
                "--win-dir-chooser"))
            else -> run(common + listOf("--type", "deb", "--linux-shortcut"))
        }
        println("Installer in " + out.absolutePath)
    }
}
