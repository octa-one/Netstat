plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "aam.netstat.okhttp"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }
    defaultConfig {
        minSdk = 28
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    api(project(":netstat"))

    // OkHttp — compileOnly so consumer provides their own version
    compileOnly(libs.okhttp)

    implementation(libs.okio)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.annotation)
}
