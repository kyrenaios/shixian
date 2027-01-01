import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.kyrenaios.shixian"
    compileSdk = 36
    defaultConfig {
        applicationId = "io.kyrenaios.shixian"
        minSdk = 31
        targetSdk = 35
        versionCode = 17
        versionName = "2.0.2"
    }
    // The release key and its password stay outside the project. Without them, release builds come out unsigned.
    val signing = rootProject.file("../Android/signing/shixian.properties")
    if (signing.exists()) signingConfigs.create("release") {
        val p = Properties().apply { signing.inputStream().use { load(it) } }
        storeFile = file(p.getProperty("storeFile")); storePassword = p.getProperty("storePassword")
        keyAlias = p.getProperty("keyAlias"); keyPassword = p.getProperty("keyPassword")
    }
    buildTypes {
        debug { applicationIdSuffix = ".test" } // can sit beside the real one
        release {
            isMinifyEnabled = true
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    androidResources { noCompress += "otf" }
    sourceSets["test"].resources.srcDir("src/main/assets")
}

dependencies {
    implementation("com.google.android.gms:play-services-location:21.3.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
