import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    api("com.squareup.okhttp3:okhttp:4.12.0")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    systemProperty("live", providers.gradleProperty("live").orNull ?: "false")
    providers.gradleProperty("screen").orNull?.let { systemProperty("screen", it) }
    providers.gradleProperty("pbsyms").orNull?.let { systemProperty("pbsyms", it) }
    providers.gradleProperty("my").orNull?.let { systemProperty("my", it) }
    testLogging { showStandardStreams = true }
}
