plugins {
    id("com.android.application")
}

val versionNameFromFile = rootProject.file("../version.txt").let {
    if (it.exists()) it.readText().trim().ifEmpty { "2.8.0" } else "2.8.0"
}
val versionParts = versionNameFromFile.split(".").map { it.toIntOrNull() ?: 0 }
val computedVersionCode = versionParts.getOrElse(0) { 0 } * 10000 +
    versionParts.getOrElse(1) { 0 } * 100 +
    versionParts.getOrElse(2) { 0 }

android {
    namespace = "ai.omnijarvis.phone"
    compileSdk = 35

    defaultConfig {
        applicationId = "ai.omnijarvis.phone"
        minSdk = 26
        targetSdk = 35
        versionCode = computedVersionCode
        versionName = versionNameFromFile
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("com.google.zxing:core:3.5.3")
}
