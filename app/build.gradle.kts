import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// One source of truth for the version: versionName here, and a generated Kotlin constant that
// both the app and the desktop check harness read, so the About card cannot drift from the build.
val taqwimVersionName = "0.4.45"
val taqwimGeneratedDir = rootProject.layout.buildDirectory.dir("generated/taqwim")

val generateBuildInfo by tasks.registering {
    val outDir = taqwimGeneratedDir
    val version = taqwimVersionName
    val sources = listOf(
        rootProject.file("app/src"),
        rootProject.file("desktop/src"),
    )
    // Declared as inputs, or Gradle calls the task up to date and the stamp goes stale — which is
    // the exact failure the stamp exists to prevent.
    inputs.files(sources.filter { it.exists() })
    // The version is an input too: without it, bumping the version and rebuilding leaves the
    // generated constant at the old value while the APK's manifest says the new one.
    inputs.property("taqwimVersion", taqwimVersionName)
    outputs.dir(outDir)
    doLast {
        // A fingerprint of the sources this build was made from: the check log prints it, so a
        // result can be tied to the tree that produced it instead of to the file's date.
        val digest = MessageDigest.getInstance("SHA-256")
        sources.filter { it.exists() }.forEach { root ->
            root.walkTopDown().filter { it.isFile }.sortedBy { it.path }.forEach { file ->
                digest.update(file.relativeTo(rootProject.projectDir).path.toByteArray())
                digest.update(file.readBytes())
            }
        }
        val stamp = digest.digest().joinToString("") { "%02x".format(it) }.take(16)
        val file = outDir.get().file("com/temzit/calender/BuildInfo.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            "package com.temzit.calender\n\n" +
                "/** Generated from versionName and the sources at build time. Do not edit by hand. */\n" +
                "object BuildInfo {\n    const val VERSION = \"$version\"\n    const val SOURCE_STAMP = \"$stamp\"\n}\n"
        )
    }
}

// The release key lives outside this tree, at a stable path on the build box, so a source archive
// never carries it and a rebuild signs with the same certificate. Its passwords are in the owner's
// vault; this properties file (mode 600, outside the source tree) is what the build reads.
val releaseKeystorePropertiesFile = file(
    System.getenv("TAQWIM_RELEASE_KEYSTORE_PROPERTIES")
        ?: "${System.getProperty("user.home")}/keystores/taqwim-release.properties",
)
val releaseKeystoreProperties = Properties().apply {
    if (releaseKeystorePropertiesFile.isFile) {
        releaseKeystorePropertiesFile.inputStream().use { load(it) }
    }
}
// Absent key means no signing config: a release build then comes out unsigned, which apksigner
// rejects, rather than silently falling back to the debug key.
val releaseKeystorePresent = releaseKeystoreProperties.getProperty("storeFile")
    ?.let { file(it).isFile } == true

android {
    namespace = "com.temzit.calender"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.temzit.calender"
        minSdk = 26
        targetSdk = 35
        versionCode = 52
        versionName = taqwimVersionName
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    signingConfigs {
        if (releaseKeystorePresent) {
            create("release") {
                storeFile = file(releaseKeystoreProperties.getProperty("storeFile"))
                storePassword = releaseKeystoreProperties.getProperty("storePassword")
                keyAlias = releaseKeystoreProperties.getProperty("keyAlias")
                keyPassword = releaseKeystoreProperties.getProperty("keyPassword")
            }
        }
    }

    // The first build she installs as a normal app rather than a debug one. Nothing about the app
    // changes here: no shrinking, no obfuscation, no debuggable flag, just the release signature.
    buildTypes {
        release {
            isDebuggable = false
            isMinifyEnabled = false
            isShrinkResources = false
            if (releaseKeystorePresent) signingConfig = signingConfigs.getByName("release")
        }
    }

    sourceSets["main"].manifest.srcFile("src/android/AndroidManifest.xml")
    sourceSets["main"].res.srcDirs("src/android/res")
    sourceSets["main"].kotlin.srcDirs(
        "src/main/kotlin",
        "src/android/kotlin",
        taqwimGeneratedDir.get().asFile.path,
    )
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    dependsOn(generateBuildInfo)
}

ksp {
    // Written out so the generated CREATE TABLE can be compared with the table the JVM
    // checks run against a real SQLite file.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")

    // Local storage, exactly as the document asks (p49): on-device SQLite through Room.
    // No network permission, no sync, nothing leaves the phone.
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
