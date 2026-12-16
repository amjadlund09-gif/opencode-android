plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.opencode.android"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.opencode.android"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "1.0.1"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        create("opencode") {
            storeFile = file("opencode.keystore")
            storePassword = "opencode"
            keyAlias = "opencode"
            keyPassword = "opencode"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("opencode")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("opencode")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        jniLibs {
            // PRoot binaries in jniLibs must be extracted to nativeLibraryDir to exec
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.commons.compress)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
