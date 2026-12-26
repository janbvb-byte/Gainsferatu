plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "de.gainsferatu.uhr"
    compileSdk = 36

    defaultConfig {
        // Name und Schlüssel müssen dieselben sein wie bei :app, sonst lässt Android die beiden nicht miteinander reden.
        applicationId = "de.gainsferatu.app"
        minSdk = 30
        targetSdk = 36
        // Muss unter der Nummer von :app bleiben, siehe dort.
        versionCode = 19
        versionName = "0.12.2"
    }

    signingConfigs {
        create("test") {
            storeFile = file("../app/test.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("test")
        }
        release {
            signingConfig = signingConfigs.getByName("test")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    sourceSets["main"].apply {
        kotlin.srcDir("../link/src")
        // Schriften, Symbol und Übungsbilder kommen aus der Handy-App. Was die Uhr nicht nutzt, fällt beim Bauen weg.
        res.srcDir("../app/src/main/res")
        assets.srcDir("../app/src/main/assets")
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.graphicsMode", "NATIVE")
            it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
            it.maxHeapSize = "2g"
        }
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.wear.compose.foundation)
    implementation(libs.wear)
    implementation(libs.wear.ongoing)
    implementation(libs.play.services.wearable)
    // Die Play-Dienste brächten sonst eine Fassung mit, die Erlaubnisabfragen verschluckt.
    implementation(libs.androidx.fragment)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
