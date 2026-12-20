plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "aam.netstat.okhttp"
    compileSdk {
        version = release(37)
    }
    defaultConfig {
        minSdk = 28
        consumerProguardFiles("consumer-rules.pro")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

kotlin {
    // A public-library surface: nothing becomes API by default. Every public declaration says so.
    explicitApi()

    // No ABI dump yet: KGP's `abiValidation` is not wired under AGP built-in Kotlin (KGP 2.4.21 /
    // AGP 9.4.1): its setup action only runs from the kotlin-android/jvm/multiplatform plugins, so the
    // dump comes out empty and `checkKotlinAbi` passes on any change. Turn it on once KGP supports
    // built-in Kotlin, and confirm `api/*.api` is not empty before trusting it.
}

dependencies {
    api(project(":netstat"))

    // OkHttp — compileOnly so consumer provides their own version
    compileOnly(libs.okhttp)

    implementation(libs.okio)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.annotation)

    // Capture-accuracy tests run on a device against a local server, through a real client.
    androidTestImplementation(libs.okhttp)
    androidTestImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.junit)
}
