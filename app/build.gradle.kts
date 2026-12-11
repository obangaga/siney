plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "id.oban.siney"
    compileSdk = 35
    defaultConfig {
        applicationId = "id.oban.siney"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        // INTEGRATION POINT (native llama.cpp):
        // Setelah submodule llama.cpp ditambahkan (lihat README), aktifkan blok ini:
        // ndk { abiFilters += listOf("arm64-v8a") }
        // externalNativeBuild { cmake { cppFlags += "-std=c++17" } }
    }
    // externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt") } }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}
dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.core:core-ktx:1.15.0")
}
