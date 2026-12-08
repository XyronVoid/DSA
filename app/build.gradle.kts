plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.priyanshu.teji"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.zapstreamstudio.tejipapertrading"
        minSdk = 26
        targetSdk = 36
        versionCode = 21
        versionName = "1.0"
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("teji-debug.jks")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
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

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    // Chrome's network engine (Cronet) from Google Play services, for live price requests
    implementation("com.google.android.gms:play-services-cronet:18.0.1")
    // Google Play subscriptions
    implementation("com.android.billingclient:billing:8.2.1")
}
