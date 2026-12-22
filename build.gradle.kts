buildscript {
    repositories {
        google()
        // Use Google's public Maven Central mirror first to reduce CI failures
        // when repo.maven.apache.org rate-limits shared GitHub-hosted runners.
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2") }
        mavenCentral()
    }
    dependencies {
        classpath("com.android.tools.build:gradle:8.9.0")
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:1.9.22")
    }
}

allprojects {
    repositories {
        google()
        // Use Google's public Maven Central mirror first to reduce CI failures
        // when repo.maven.apache.org rate-limits shared GitHub-hosted runners.
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2") }
        mavenCentral()
        maven { url = uri("https://artifact.bytedance.com/repository/AwemeOpenSDK") }
    }
}
