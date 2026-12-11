// The game, the protocol and the client, shared by every app: plain Java with chesslib only. No Swing, AWT,
// Android or Bluetooth library here (CoreBoundaryTest). The fakes (test fixtures) are shared with the apps' tests.
plugins {
    `java-library`
    `java-test-fixtures`
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(17) }
}

base {
    archivesName = "meshcorechess-core"
}

val cucumberVersion = "7.15.0"
val junitVersion = "5.10.2"

dependencies {
    implementation("com.github.bhlangonijr:chesslib:1.3.7") // Apache-2.0, rules engine (only via meshcorechess.rules)
    testFixturesImplementation(platform("org.junit:junit-bom:$junitVersion"))
    testFixturesImplementation("org.junit.jupiter:junit-jupiter-api")
    testImplementation(platform("org.junit:junit-bom:$junitVersion"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("io.cucumber:cucumber-java:$cucumberVersion")
    testImplementation("io.cucumber:cucumber-junit-platform-engine:$cucumberVersion")
    testImplementation("io.cucumber:cucumber-picocontainer:$cucumberVersion")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform {
        excludeTags("radio")
    }
    // Tests read specs/ and ../MeshMac from the project's top folder.
    workingDir = rootProject.projectDir
    // Scenarios live outside the source tree, in specs/scenarios (see CLAUDE.md).
    systemProperty("cucumber.features", rootProject.file("specs/scenarios").absolutePath)
    systemProperty("cucumber.glue", "meshcorechess.steps")
    systemProperty("cucumber.plugin", "pretty, summary")
    systemProperty("cucumber.ansi-colors.disabled", "true")
    systemProperty("cucumber.filter.tags", "not @radio")
    inputs.dir(rootProject.file("specs"))
    testLogging {
        events("passed", "skipped", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = true
    }
}
