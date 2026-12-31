import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
// La firma de la tienda vive fuera del proyecto. Con -Pplay se firma para Google Play; sin eso, con la de pruebas.
val playKey = File(System.getProperty("user.home"), "ControlTV-firma/firma.properties")
val forPlay = providers.gradleProperty("play").isPresent
android {
    namespace = "com.controltv.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.controltv.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 14
        versionName = "1.4.2"
    }
    if (forPlay) signingConfigs.create("play") {
        val key = Properties().apply { playKey.inputStream().use { load(it) } }
        storeFile = File(playKey.parentFile, "control-tv.jks")
        storePassword = key.getProperty("clave")
        keyAlias = "control-tv"
        keyPassword = key.getProperty("clave")
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName(if (forPlay) "play" else "debug")
        }
    }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    androidResources { noCompress += "scrcpy-server" }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
}
