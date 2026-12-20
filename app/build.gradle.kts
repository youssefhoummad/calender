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

/**
 * Reads `res/values/strings.xml` and generates the three tables that make it the only place a
 * word is written:
 *
 *  - `StrKeys` for both modules, so a call site names a key the compiler can check;
 *  - `StrDesktopValues` for the JVM harness, which has no Android resources;
 *  - `StrAndroidIds` for the app, mapping each key to its `R.string` id.
 *
 * All three come out of the same XML in the same task, so they cannot disagree.
 */
val stringsXml = rootProject.file("app/src/android/res/values/strings.xml")
val stringsSharedDir = rootProject.layout.buildDirectory.dir("generated/strings-shared")
val stringsDesktopDir = rootProject.layout.buildDirectory.dir("generated/strings-desktop")
val stringsAndroidDir = rootProject.layout.buildDirectory.dir("generated/strings-android")

val generateStrings by tasks.registering {
    inputs.file(stringsXml)
    outputs.dirs(stringsSharedDir, stringsDesktopDir, stringsAndroidDir)
    doLast {
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance()
        val document = factory.newDocumentBuilder().parse(stringsXml)
        val nodes = document.getElementsByTagName("string")
        data class Entry(val key: String, val text: String)
        /** Android's own escapes and its optional surrounding quotes, turned into plain text. */
        fun plain(raw: String): String {
            var t = raw
            if (t.length >= 2 && t.startsWith("\"") && t.endsWith("\"")) t = t.substring(1, t.length - 1)
            return t.replace("\\n", "\n").replace("\\t", "\t")
                .replace("\\'", "'").replace("\\\"", "\"").replace("\\\\", "\\")
        }
        val entries = (0 until nodes.length).map { i ->
            val node = nodes.item(i)
            val key = node.attributes.getNamedItem("name").nodeValue
            Entry(key, plain(node.textContent))
        }
        fun write(dir: File, name: String, body: String) {
            val file = File(dir, "com/temzit/calender/strings/$name")
            file.parentFile.mkdirs()
            file.writeText(body)
        }
        val header = "// Generated from res/values/strings.xml. Do not edit by hand.\npackage com.temzit.calender.strings\n\n"
        val arrayNodes = document.getElementsByTagName("string-array")
        val arrays = (0 until arrayNodes.length).map { i ->
            val node = arrayNodes.item(i)
            val key = node.attributes.getNamedItem("name").nodeValue
            val items = node.childNodes
            val values = (0 until items.length).mapNotNull { k ->
                val item = items.item(k)
                if (item.nodeName != "item") null else plain(item.textContent)
            }
            key to values
        }
        write(stringsSharedDir.get().asFile, "StrKeys.kt", header +
            "object StrKeys {\n" +
            entries.joinToString("") { "    const val ${it.key} = \"${it.key}\"\n" } +
            arrays.joinToString("") { "    const val ${it.first} = \"${it.first}\"\n" } +
            "}\n")
        write(stringsDesktopDir.get().asFile, "StrDesktopValues.kt", header +
            "internal object StrDesktopValues {\n    val all: Map<String, String> = mapOf(\n" +
            entries.joinToString("") {
                val escaped = it.text
                    .replace("\\", "\\\\")
                    .replace("\"", "\\\"")
                    .replace("\n", "\\n")
                    .replace("$", "\\$")
                "        StrKeys.${it.key} to \"$escaped\",\n"
            } +
            "    )\n}\n")
        write(stringsDesktopDir.get().asFile, "StrDesktopArrays.kt", header +
            "internal object StrDesktopArrays {\n    val all: Map<String, List<String>> = mapOf(\n" +
            arrays.joinToString("") { (key, values) ->
                "        StrKeys.$key to listOf(" + values.joinToString(", ") { "\"${it.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$")}\"" } + "),\n"
            } +
            "    )\n}\n")
        write(stringsAndroidDir.get().asFile, "StrAndroidIds.kt", header +
            "import com.temzit.calender.R\n\ninternal object StrAndroidIds {\n    val all: Map<String, Int> = mapOf(\n" +
            entries.joinToString("") { "        StrKeys.${it.key} to R.string.${it.key},\n" } +
            "    )\n\n    val arrays: Map<String, Int> = mapOf(\n" +
            arrays.joinToString("") { "        StrKeys.${it.first} to R.array.${it.first},\n" } +
            "    )\n}\n")
    }
}

// The release key lives outside this tree, at a stable path on the build box, so a source archive
// never carries it and a rebuild signs with the same certificate. Its passwords are in the owner's
// vault; this properties file (mode 600, outside the source tree) is what the build reads.
val releaseKeystorePropertiesFile = file(
    System.getenv("TAQWIM_RELEASE_KEYSTORE_PROPERTIES")
        ?: "${System.getProperty("user.home")}/keystores/calender-release.properties",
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
        stringsSharedDir.get().asFile.path,
        stringsAndroidDir.get().asFile.path,
    )
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    dependsOn(generateBuildInfo, generateStrings)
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
