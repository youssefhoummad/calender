plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
    application
}

kotlin {
    jvmToolchain(17)
    sourceSets["main"].kotlin.srcDir("../app/src/main/kotlin")
    // The generated version constant, so the harness renders the same version the APK carries.
    sourceSets["main"].kotlin.srcDir("../build/generated/taqwim")
    // The same strings.xml the app is built from, so the harness renders the shipped words.
    sourceSets["main"].kotlin.srcDir("../build/generated/strings-shared")
    sourceSets["main"].kotlin.srcDir("../build/generated/strings-desktop")
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.foundation)
    implementation(compose.material3)
    implementation(compose.ui)

    // The checks run the same schema against a real SQLite file, so the round-trip and the
    // time rules are verified against a database, not against a list in memory.
    implementation("org.xerial:sqlite-jdbc:3.47.1.0")
}

tasks.named("compileKotlin") { dependsOn(":app:generateBuildInfo", ":app:generateStrings") }

application {
    mainClass.set("com.temzit.calender.shots.MainKt")
}
