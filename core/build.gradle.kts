// Android-free agent core shared by the Android app (:app) and the desktop app (:desktop):
// LLM clients and streaming, routing/fallback, ToolGate, system prompt, AgentEngine, the portable tools, MCP client,
// Room entities/DAOs (annotations only; each app builds its own database) and the settings model.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    api(libs.okhttp)
    api(libs.kotlinx.coroutines.core)
    api(libs.room.common)
    // Android ships org.json in the platform. Compile against a JVM copy of Android's own org.json API so core never
    // calls a method that only exists in the Maven org.json (e.g. put(String, Collection)); the desktop app ships it at runtime.
    compileOnly(libs.android.json)
    testImplementation(libs.android.json)
    testImplementation(libs.junit)
}
