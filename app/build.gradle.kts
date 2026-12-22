plugins {
    // AGP 9.x's built-in Kotlin already registers the `kotlin` extension and compiles .kt
    // sources, so we must NOT also apply org.jetbrains.kotlin.jvm (or .android) here — doing
    // both throws "Cannot add extension with name 'kotlin', as there is an extension already
    // registered with that name." The kotlin-compose compiler plugin hooks into that built-in
    // compilation and needs no separate Kotlin plugin either.
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Release signing comes from the environment (CI secrets) or ~/.gradle/gradle.properties, never
// from the repository. Without it, release builds come out unsigned, which is fine for checks.
fun secret(env: String, prop: String): String? =
    System.getenv(env) ?: providers.gradleProperty(prop).orNull

android {
    namespace = "app.sortbox.sms"
    // Compose 1.13 and core 1.19 need the 37.1+ platform; 37.2 is the latest minor release.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "app.sortbox.sms"
        minSdk = 26
        targetSdk = 37
        versionCode = secret("SORTBOX_VERSION_CODE", "sortbox.versionCode")?.toInt() ?: 1
        versionName = secret("SORTBOX_VERSION_NAME", "sortbox.versionName") ?: "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // A fixed debug key, committed on purpose, so every CI build is signed the same way and
        // a newer test build installs over an older one on your phone. Never use it for release.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        val store = secret("SORTBOX_KEYSTORE", "sortbox.keystore")
        if (store != null) {
            create("release") {
                storeFile = file(store)
                storePassword = secret("SORTBOX_KEYSTORE_PASSWORD", "sortbox.keystorePassword")
                keyAlias = secret("SORTBOX_KEY_ALIAS", "sortbox.keyAlias")
                keyPassword = secret("SORTBOX_KEY_PASSWORD", "sortbox.keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
        resources.excludes.add("/META-INF/{AL2.0,LGPL2.1}")
    }
}

dependencies {
    implementation(project(":core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.compose.material3)
    implementation(libs.haze.core)
    implementation(libs.haze.blur)

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.room.runtime)
    implementation(libs.sqlite.framework)
    ksp(libs.room.compiler)

    implementation(libs.androidx.work.runtime)

    testImplementation(libs.junit)
    testImplementation(project(":core"))

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.uiautomator)
    debugImplementation(libs.compose.ui.test.manifest)
}
