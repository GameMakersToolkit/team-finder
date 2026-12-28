import java.net.URI

val ktorVersion: String by project
val mongoDriverVersion: String by project
val kotlinVersion: String by project
val logbackVersion: String by project
val mockkVersion: String by project

plugins {
    application
    kotlin("jvm") version "2.3.10"
    kotlin("plugin.serialization") version "2.3.10"
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

kotlin {
    jvmToolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

group = "com.gmtkgamejam"
version = "1.1.0"

application {
    mainClass.set("com.gmtkgamejam.ApplicationKt")
}

repositories {
    mavenCentral()
    maven {
        url = URI("https://jitpack.io")
    }
}

dependencies {
    constraints {
        implementation("org.asynchttpclient:async-http-client:3.0.14") {
            because("avoid known credential and cookie leakage issues in older async-http-client versions")
        }
        implementation("io.netty:netty-codec-http:4.2.17.Final") {
            because("avoid known Netty HTTP/1.x security issues in older transitive versions")
        }
        implementation("io.netty:netty-codec-http2:4.2.17.Final") {
            because("avoid known Netty HTTP/2 security issues in older transitive versions")
        }
        implementation("com.fasterxml.jackson.core:jackson-core:2.21.7") {
            because("avoid known jackson-core async parser DoS issues in older transitive versions")
        }
    }

    implementation("ch.qos.logback:logback-classic:$logbackVersion")

    // Logging support for Javacord
    implementation("org.apache.logging.log4j:log4j-to-slf4j:2.25.3")

    // Image upload for jam styling
    implementation("com.github.Dev-Siri:uploadthing4j:1.0.2")

    // DB (official MongoDB Kotlin coroutine driver + kotlinx.serialization BSON codec)
    implementation("org.mongodb:mongodb-driver-kotlin-coroutine:$mongoDriverVersion")
    implementation("org.mongodb:bson-kotlinx:$mongoDriverVersion")

    // Discord bot
    implementation("org.javacord:javacord:3.8.0")

    // Ktor server core, DI, auth, etc
    implementation("io.ktor:ktor-server-core-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-di-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-netty-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-auth-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-auth-jwt-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-cors:$ktorVersion")
    implementation("io.ktor:ktor-server-status-pages-jvm:$ktorVersion")

    // Ktor core for making web requests
    implementation("io.ktor:ktor-client-core-jvm:$ktorVersion")
    implementation("io.ktor:ktor-client-cio-jvm:$ktorVersion")

    // Ktor serialisation
    implementation("io.ktor:ktor-serialization-kotlinx-json:$ktorVersion")
    implementation("io.ktor:ktor-client-content-negotiation-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-content-negotiation-jvm:$ktorVersion")

    testImplementation("org.testcontainers:testcontainers-mongodb:2.0.5")
    testImplementation("org.jetbrains.kotlin:kotlin-test:$kotlinVersion")
    testImplementation("io.ktor:ktor-server-test-host:$ktorVersion")
    testImplementation("io.mockk:mockk:$mockkVersion")
}

tasks.test {
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showCauses = true
        showStackTraces = true
    }
}
