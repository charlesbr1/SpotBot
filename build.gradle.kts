plugins {
    java
    application
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }

    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(libs.jda)
    implementation(libs.netty)
    implementation(libs.log4j.api)
    implementation(libs.log4j.core)
    runtimeOnly(libs.log4j.slf4j.impl)
    implementation(libs.hsqldb)
    runtimeOnly(libs.sqlite.jdbc)
    implementation(libs.jdbi3.core)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.mockito.core)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

application {
    mainClass = "org.sbot.SpotBot"
    applicationDistribution.from("spotbot.properties", "README.md", "README.fr.md")
}

tasks.named<Test>("test") {
    useJUnitPlatform()
}
