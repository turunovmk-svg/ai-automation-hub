plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.minis.aiautomationhub"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.minis.aiautomationhub"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
        // Раннер для инструментальных тестов (реальный SQLite на устройстве)
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.compose.ui:ui:1.6.4")
    implementation("androidx.compose.foundation:foundation:1.6.4")
    implementation("androidx.compose.material:material:1.6.4")

    testImplementation("junit:junit:4.13.2")
    // org.json доступен в Android SDK без зависимости, но для JVM unit-тестов требуется явная библиотека
    testImplementation("org.json:json:20231013")

    // WorkManager для локального выполнения сценариев
    implementation("androidx.work:work-runtime-ktx:2.9.0")

    // WorkManager для локального выполнения сценариев

    // WorkManager для локального выполнения сценариев

    // WorkManager для локального выполнения сценариев

    // Инструментальные тесты (реальный SQLite на устройстве/эмуляторе).
    // Обоснование: JVM-тесты не могут проверить android.database.sqlite.SQLiteOpenHelper —
    // android.jar в unit-тестах содержит только заглушки ("Method not mocked").
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:runner:1.5.2")
    // work-testing: TestListenableWorkerBuilder для прямого запуска Worker в тестах
    androidTestImplementation("androidx.work:work-testing:2.9.0")
}
