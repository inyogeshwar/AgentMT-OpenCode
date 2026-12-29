import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Release signing: read rootProject/keystore.properties (gitignored) when present, else the release APK is unsigned.
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}

android {
    namespace = "com.inyogeshwar.agentmt"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.inyogeshwar.agentmt.open"
        minSdk = 26
        targetSdk = 36
        versionCode = 38
        versionName = "0.14.12"
    }

    // full: everything (GitHub / F-Droid style release, like Termux). play: Google Play policy-safe build
    // without downloaded Linux binaries, All files access or the battery-exemption request.
    flavorDimensions += "dist"
    productFlavors {
        // full targets API 28: Android only lets apps targeting <= 28 execute binaries they wrote to their own storage
        // (W^X, API 29+), which AgentMT Linux (native Termux packages) needs (D-048).
        // full also uses the short id "in.openamt": 10 characters, the same length as "com.termux", so Termux packages are
        // relocated byte-for-byte (D-047). It installs as a separate app next to in.agentmt.
        create("full") { dimension = "dist"; applicationId = "in.openamt"; targetSdk = 28
            buildConfigField("boolean", "FULL", "true"); buildConfigField("boolean", "NATIVE_LINUX", "true") }
        create("play") { dimension = "dist"; targetSdk = 36
            buildConfigField("boolean", "FULL", "false"); buildConfigField("boolean", "NATIVE_LINUX", "false"); versionNameSuffix = "-play" }
    }

    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = !project.hasProperty("noMinify")
            isShrinkResources = !project.hasProperty("noMinify")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without keystore.properties, sign with the debug key so a fast (R8 + baseline profile, non-debuggable)
            // build can still be installed for testing. Real releases always use keystore.properties.
            signingConfig = if (keystorePropsFile.exists()) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    // The UI is English-only; drop the ~70 localized resource configs Material/AndroidX ship.
    androidResources { localeFilters += listOf("en") }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        resources.excludes += "/META-INF/versions/**"
        // uproot and proot ship as lib*.so so Android extracts it to nativeLibraryDir, the only place an app may exec its own binaries.
        jniLibs.useLegacyPackaging = true
        // Our 16 KB-aligned rebuild of Termux's libtermux.so (native/termux-jni) replaces the AAR's 4 KB one.
        jniLibs.pickFirsts += "**/libtermux.so"
    }
    lint {
        // The full flavor deliberately targets API 28 (see D-048); it is not published on Google Play.
        disable += "ExpiredTargetSdkVersion"
        disable += "OldTargetApi"
    }
    testOptions { unitTests.isReturnDefaultValues = true; unitTests.isIncludeAndroidResources = true
        unitTests.all { it.maxHeapSize = "1536m"; it.systemProperty("agentmt.sqliteDriver", "androidx.sqlite.driver.bundled.BundledSQLiteDriver"); it.systemProperty("robolectric.logging.enabled", "true") } }
    sourceSets["test"].assets.srcDirs("$projectDir/schemas")
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.webkit:webkit:1.12.1")
    // In-chat video/audio player for generated media (v0.14).
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    // Installs baseline-prof.txt on sideloaded installs too, so release builds start and scroll compiled.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.okhttp)
    implementation("com.github.mwiede:jsch:0.2.18")
    implementation("com.github.termux.termux-app:terminal-view:v0.118.1")
    debugImplementation(libs.androidx.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.sqlite:sqlite-bundled-jvm:2.5.2")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
