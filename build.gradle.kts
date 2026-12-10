plugins {
    java
    application
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(17) }
}

repositories {
    mavenCentral()
}

val cucumberVersion = "7.15.0"
val junitVersion = "5.10.2"

dependencies {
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
