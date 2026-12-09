import java.util.Properties

plugins {
    id("com.android.application")
}

// The upload key lives outside version control; without it the release build is left unsigned.
val keystoreFile = rootProject.file("keystore.properties")
val keystore = Properties().apply {
    if (keystoreFile.exists()) keystoreFile.inputStream().use { load(it) }
}

android {
    namespace = "com.priyanshu.teer"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "arrowlightpicturepuzzle.app"
        minSdk = 24
        targetSdk = 36
        // Raise versionCode by one for every upload to Play.
        versionCode = 8
        versionName = "1.2.4"
    }

    signingConfigs {
        if (keystoreFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystore.getProperty("storeFile"))
                storePassword = keystore.getProperty("storePassword")
                keyAlias = keystore.getProperty("keyAlias")
                keyPassword = keystore.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    // "gradlew -Ppadded ..." packs android/padding/ in as well. It holds filler data that only
    // makes the download bigger; the game never reads it. The normal build leaves it out.
    if (project.hasProperty("padded")) {
        sourceSets["main"].assets.srcDir(rootProject.file("padding"))
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    // The game's text is English only, so library translations are dead weight.
    androidResources {
        localeFilters += "en"
    }

    dependenciesInfo {
        includeInApk = false
    }

    // Leftover metadata from libraries; nothing at runtime reads it.
    packaging {
        resources {
            excludes += setOf("kotlin/**", "META-INF/*.version", "META-INF/*.kotlin_module", "DebugProbesKt.bin")
        }
    }
}

dependencies {
    implementation("androidx.webkit:webkit:1.14.0")
}
