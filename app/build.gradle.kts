plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.gyroscop"
    compileSdk = 35

    defaultConfig {
        // Unchanged from the Flutter build so this installs as an upgrade over
        // the existing app rather than as a second copy.
        applicationId = "com.example.gyroscop"
        minSdk = 24
        targetSdk = 35
        versionCode = 2
        versionName = "2.0"
    }

    androidResources {
        // Drops the translated framework strings this app never shows.
        localeFilters += listOf("en")
    }

    buildTypes {
        release {
            // TODO: replace with your own upload/signing config before publishing.
            signingConfig = signingConfigs.getByName("debug")

            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    kotlinOptions {
        jvmTarget = "11"
    }

    // There is no native code, no Compose, no databinding, no test fixtures.
    buildFeatures {
        buildConfig = false
        resValues = false
        shaders = false
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/*.version",
                "META-INF/*.kotlin_module",
                "kotlin/**",
                "DebugProbesKt.bin"
            )
        }
    }

    sourceSets {
        getByName("main") {
            java.srcDirs("src/main/kotlin")
        }
    }
}

// No dependencies at all. The UI uses framework widgets and the Kotlin stdlib
// is bundled by the Kotlin plugin and shrunk by R8.
dependencies {
}
