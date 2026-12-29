// AgentMT for Windows, macOS and Linux: Compose Multiplatform UI over the shared :core agent.
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.ksp)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

ksp {
    arg("room.generateKotlin", "true")
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.room.runtime)
    implementation(libs.sqlite.bundled)
    ksp(libs.room.compiler)
    // org.json at run time (Android has it built in); same API core compiles against.
    implementation(libs.android.json)
    testImplementation(libs.junit)
}

// Bundled provider catalog and skills come straight from the Android app's assets, plus an index of skill folders
// (a jar can't list a directory).
val desktopAssets = layout.buildDirectory.dir("generated/agentmtAssets")
val copyAssets by tasks.registering {
    val src = rootProject.file("app/src/main/assets")
    inputs.dir(src)
    outputs.dir(desktopAssets)
    doLast {
        val out = desktopAssets.get().asFile
        out.deleteRecursively()
        val res = File(out, "agentmt")
        File(src, "catalog").copyRecursively(File(res, "catalog"), overwrite = true)
        // No skills are bundled: the agent gets them from the user, plugins and the project.
        File(res, "skills").mkdirs()
        File(res, "skills/index.txt").writeText("")
    }
}
sourceSets.main { resources.srcDir(copyAssets) }

compose.desktop {
    application {
        mainClass = "com.inyogeshwar.agentmt.desktop.MainKt"
        jvmArgs += listOf("-Xmx1g")
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Deb, TargetFormat.Rpm)
            packageName = "AgentMT"
            packageVersion = "1.0.0"
            description = "AgentMT: a coding agent for your computer"
            vendor = "inyogeshwar"
            copyright = "© 2026 Yogeshwar Kumar"
            modules("java.sql", "java.naming", "java.net.http", "jdk.crypto.ec", "jdk.unsupported", "jdk.charsets", "jdk.zipfs", "jdk.localedata")
            val iconDir = project.file("icons")
            linux {
                iconFile.set(iconDir.resolve("agentmt.png"))
                debMaintainer = "inyogeshwar@users.noreply.github.com"
                menuGroup = "Development"
                shortcut = true
            }
            windows {
                iconFile.set(iconDir.resolve("agentmt.ico"))
                menuGroup = "AgentMT"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "8f1f2b8e-5d1a-4a3e-9c0b-6e2f7a1d4c11"
            }
            macOS {
                iconFile.set(iconDir.resolve("agentmt.icns"))
                bundleID = "com.inyogeshwar.agentmt.desktop"
            }
        }
    }
}

tasks.test {
    // ./gradlew :desktop:test -Dagentmt.render=/some/dir renders the main screens to PNGs (RenderPreviewTest).
    systemProperty("agentmt.render", System.getProperty("agentmt.render") ?: "")
}
