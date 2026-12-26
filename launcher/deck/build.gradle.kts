// Deckie inside Dusk: the Sessions screen and the home line. The engine (SSH, tmux polling, the
// terminal, key storage, the watch service) is not copied: this module compiles Deckie's own
// sources from ../../android, under Deckie's namespace so their R references resolve. Only the
// screens in src/main are new.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val deckie = "../../android/app/src/main"

android {
    namespace = "com.chuatzeyee.deck"
    compileSdk = 37
    defaultConfig { minSdk = 29 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    // The screenshot tests draw the real pages on this machine (Robolectric), no phone needed. Pictures land in build/shots.
    testOptions { unitTests { isIncludeAndroidResources = true; all { it.systemProperty("roborazzi.test.record", "true") } } }
    sourceSets {
        getByName("main") {
            // Every package of Deckie except its two root files, MainActivity and DeckApp: the
            // launcher is the activity and the application here.
            listOf("core", "data", "poll", "ssh", "ui", "watch").forEach {
                kotlin.srcDir("$deckie/java/com/chuatzeyee/deck/$it")
            }
            // Deckie's notification icon and its Google Sans (the same file the kit ships).
            res.srcDir("$deckie/res")
        }
    }
}

// Versions are Deckie's (../android/gradle/libs.versions.toml). They are written here rather than
// in the launcher's catalog so this module adds nothing to files the other modules share.
dependencies {
    implementation(project(":kit"))
    implementation(libs.activity.compose)
    implementation(libs.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    implementation("com.hierynomus:sshj:0.41.2")
    // Pinned to the version sshj 0.41.2 declares: a newer bcprov duplicates classes with its bcutil.
    implementation("org.bouncycastle:bcprov-jdk18on:1.84")
    implementation("org.connectbot:termlib:0.3.14")
    // Deckie's reused composables (the terminal pane and its key chips) are Material. It stays in this module.
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.animation:animation")

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
