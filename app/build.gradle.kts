plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "de.gainsferatu.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "de.gainsferatu.app"
        minSdk = 26
        targetSdk = 36
        // Immer 1000 höher als bei :wear. Beide Apps heißen für Android gleich, und eine niedrigere Nummer lehnt es ab:
        // So kann die Uhr-APK am Handy nicht mehr aus Versehen diese App ersetzen.
        versionCode = (findProperty("testCode") as String?)?.toInt() ?: 1028
        versionName = "1.7.0"
        // Öffentliches Repo nur mit APKs, siehe README. Zum Ausprobieren mit -PupdateUrl=... auf einen eigenen Server umlenkbar.
        manifestPlaceholders["cleartext"] = findProperty("updateUrl")?.toString()?.startsWith("http:") == true
        buildConfigField("String", "UPDATE_URL", "\"${findProperty("updateUrl") ?: "https://raw.githubusercontent.com/janbvb-byte/Gainsferatur-App/main/version.json"}\"")
    }

    signingConfigs {
        // Fester Testschlüssel, damit jede neue Testversion über die alte installiert werden kann.
        // Für den Play Store braucht es einen eigenen, geheimen Schlüssel.
        create("test") {
            storeFile = file("test.keystore")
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
        buildConfig = true
    }

    // Austauschformat mit der Uhr, dieselbe Quelle wie in :wear.
    sourceSets["main"].kotlin.srcDir("../link/src")

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.graphicsMode", "NATIVE")
            it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            // Robolectric lädt sein Android selbst nach, aus demselben Grund über den Spiegel.
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
            it.maxHeapSize = "3g"
            it.maxParallelForks = 2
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
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.health.connect)
    implementation(libs.play.services.wearable)
    implementation(libs.wear.remote.interactions)
    implementation(libs.guava)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
