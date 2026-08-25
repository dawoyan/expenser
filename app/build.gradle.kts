import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.kapt")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val localProps = Properties().also { props ->
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { props.load(it) }
}

android {
    namespace = "com.davoyans.expenser"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.davoyans.expenser"
        minSdk = 26
        targetSdk = 36
        versionCode = 31
        versionName = "2.4.8"

        buildConfigField(
            "String", "BUILD_TIME",
            "\"${SimpleDateFormat("d MMM yyyy, HH:mm", Locale.ENGLISH).format(Date())}\""
        )
    }

    signingConfigs {
        create("release") {
            val storePath = localProps.getProperty("RELEASE_STORE_FILE", "")
            if (storePath.isNotEmpty()) storeFile = file(storePath)
            storePassword = localProps.getProperty("RELEASE_STORE_PASSWORD", "")
            keyAlias = localProps.getProperty("RELEASE_KEY_ALIAS", "")
            keyPassword = localProps.getProperty("RELEASE_KEY_PASSWORD", "")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

val outputDir = File(System.getProperty("user.home"), "android")

fun copyArtifact(src: File, destName: String) {
    if (!src.exists()) return
    outputDir.mkdirs()
    src.copyTo(outputDir.resolve(destName), overwrite = true)
}

tasks.register("exportDebugApk") {
    doLast {
        val version = android.defaultConfig.versionName
        val src = layout.buildDirectory.dir("outputs/apk/debug").get().asFile.resolve("app-debug.apk")
        copyArtifact(src, "Expenser-$version-debug.apk")
    }
}
tasks.register("exportReleaseApk") {
    doLast {
        val version = android.defaultConfig.versionName
        val src = layout.buildDirectory.dir("outputs/apk/release").get().asFile.resolve("app-release.apk")
        copyArtifact(src, "Expenser-$version.apk")
    }
}
tasks.register("exportReleaseAab") {
    doLast {
        val version = android.defaultConfig.versionName
        val src = layout.buildDirectory.dir("outputs/bundle/release").get().asFile.resolve("app-release.aab")
        copyArtifact(src, "Expenser-$version.aab")
    }
}

val adb = "${System.getProperty("user.home")}/Library/Android/sdk/platform-tools/adb"

tasks.register("deployDebug") {
    dependsOn("assembleDebug")
    doLast {
        val version = android.defaultConfig.versionName
        val apk = outputDir.resolve("Expenser-$version-debug.apk")
        ProcessBuilder(adb, "install", "-r", apk.absolutePath)
                .inheritIO().start().waitFor()
    }
}

tasks.matching { it.name == "assembleDebug" }.configureEach { finalizedBy("exportDebugApk") }
tasks.matching { it.name == "assembleRelease" }.configureEach { finalizedBy("exportReleaseApk") }
tasks.matching { it.name == "bundleRelease" }.configureEach { finalizedBy("exportReleaseAab") }

kotlin { jvmToolchain(17) }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.04.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.navigation:navigation-compose:2.9.0")

    // Room
    val roomVersion = "2.7.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    kapt("androidx.room:room-compiler:$roomVersion")

    // Kotlinx Serialization
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // AppCompat
    implementation("androidx.appcompat:appcompat:1.7.0")

    // WorkManager
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // DocumentFile (for SAF-based file creation)
    implementation("androidx.documentfile:documentfile:1.0.1")

    // On-device text recognition for photo import
    implementation("com.google.mlkit:text-recognition:16.0.1")

    testImplementation("junit:junit:4.13.2")
}
