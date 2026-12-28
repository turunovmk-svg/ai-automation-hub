plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val llamaCppDir: String? = project.findProperty("llama.cpp.dir") as String? ?: System.getenv("LLAMA_CPP_DIR")
if (llamaCppDir != null && !file(llamaCppDir).isDirectory) throw GradleException("llama.cpp source not found at '$llamaCppDir'")
if (llamaCppDir != null && !file("$llamaCppDir/common/common.cpp").isFile) throw GradleException("llama.cpp checkout at '$llamaCppDir' is incomplete")

android {
    if (llamaCppDir != null) {
        ndkVersion = "29.0.13113456"
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = "3.31.6"
            }
        }
    }
    namespace = "com.minis.aiautomationhub"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.minis.aiautomationhub"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        if (llamaCppDir != null) {
            ndk { abiFilters += listOf("arm64-v8a") }
            externalNativeBuild {
                cmake {
                    arguments += listOf("-DLLAMA_CPP_DIR=$llamaCppDir")
                }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
        debug {
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlinOptions {
        jvmTarget = "1.8"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // ПУТЬ К СБОРКЕ: Compose Compiler 1.5.14 совместим с Kotlin 1.9.22
    // (дефолт AGP 8.1.1 = 1.3.2 требует Kotlin 1.7.20 -> compile error)
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.10"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.6.2")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.compose.ui:ui:1.6.4")
    implementation("androidx.compose.foundation:foundation:1.6.4")
    implementation("androidx.compose.material3:material3:1.2.1")
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    implementation("com.google.code.gson:gson:2.10.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.compose.material:material-icons-extended:1.6.4")
    implementation("androidx.compose.material:material-icons-core:1.6.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("com.tiktok.open.sdk:tiktok-open-sdk-core:2.2.0")
    implementation("com.tiktok.open.sdk:tiktok-open-sdk-auth:2.2.0")
implementation("androidx.compose.animation:animation:1.6.4")
implementation("androidx.compose.material3:material3-window-size-class:1.2.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlin:kotlin-test:1.9.22")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")
    testImplementation("org.json:json:20231013")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.work:work-testing:2.9.0")

    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:runner:1.5.2")
    androidTestImplementation("androidx.work:work-testing:2.9.0")
}

// Robolectric downloads instrumented Android runtimes at test execution time.
// Use Google's public Maven Central mirror to avoid intermittent HTTP 429 throttling
// from repo.maven.apache.org on GitHub-hosted runners. This affects JVM tests only.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
}
