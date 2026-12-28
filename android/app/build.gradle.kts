import java.io.File

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.thaimcst.aohimonitor"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.thaimcst.aohimonitor"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "2.5.0"
    }

    signingConfigs {
        create("release") {
            val ksPath = System.getenv("AOHI_KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank() && File(ksPath).exists()) {
                storeFile = File(ksPath)
                storePassword = System.getenv("AOHI_KEYSTORE_PASS") ?: "aohi170w"
                keyAlias = System.getenv("AOHI_KEY_ALIAS") ?: "aohi"
                keyPassword = System.getenv("AOHI_KEY_PASS") ?: "aohi170w"
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            val relSign = signingConfigs.findByName("release")
            signingConfig = if (relSign?.storeFile != null) relSign else signingConfigs.getByName("debug")
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

val syncWebAsset by tasks.registering(Copy::class) {
    from(rootProject.file("../index.html"))
    into(file("src/main/assets"))
}

tasks.named("preBuild") {
    dependsOn(syncWebAsset)
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
}
