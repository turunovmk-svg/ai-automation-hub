plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// ---------------------------------------------------------------------------
// Native build (llama.cpp v1.0.0 + JNI layer in src/main/cpp).
//
// The llama.cpp source tree is resolved by CMakeLists in this order:
//   1. src/main/cpp/local.cmake        (generated below if -Pllama.cpp.dir is given)
//   2. environment variable LLAMA_CPP_DIR (set by GitHub Actions)
// Without any of these the module builds a plain Kotlin APK (no lib/*.so) —
// useful for Kotlin-only verification. CI always supplies the source tree.
// ---------------------------------------------------------------------------
val llamaCppDir: String? = project.findProperty("llama.cpp.dir") as String?
    ?: System.getenv("LLAMA_CPP_DIR")

if (llamaCppDir != null && !file(llamaCppDir).isDirectory) {
    throw GradleException(
        "llama.cpp source not found at '${llamaCppDir}' " +
            "(pass -Pllama.cpp.dir=/path/to/llama.cpp or set LLAMA_CPP_DIR)"
    )
}
if (llamaCppDir != null && !file("$llamaCppDir/common/common.cpp").isFile) {
    throw GradleException(
        "llama.cpp checkout at '${llamaCppDir}' looks incomplete (common/common.cpp is missing)."
    )
}

// Write the resolved path for CMake (CI relies on the env var instead).
val localCmake = file("src/main/cpp/local.cmake")
if (llamaCppDir != null) {
    localCmake.parentFile.mkdirs()
    localCmake.writeText("set(LLAMA_CPP_DIR \"${llamaCppDir}\")\n")
} else if (localCmake.exists()) {
    localCmake.delete()
}

android {
    namespace = "com.minis.llama.diagnostic"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.minis.llama.diagnostic"
        minSdk = 33
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        ndk {
            // Target device: arm64 (Poco M5). One ABI keeps CI compile time short.
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlinOptions {
        jvmTarget = "1.8"
    }

    if (llamaCppDir != null) {
        ndkVersion = "29.0.13113456"
        externalNativeBuild {
            // C++17 (CMAKE_CXX_STANDARD) and ANDROID_STL=c++_shared (AGP default)
            // are handled in CMakeLists; the source path comes from local.cmake
            // or $LLAMA_CPP_DIR.
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = "3.31.6"
            }
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "**/*.gguf"
            excludes += "**/*.ggml"
        }
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.7.0")
}