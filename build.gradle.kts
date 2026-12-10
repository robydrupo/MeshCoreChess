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
