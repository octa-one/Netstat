plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "aam.netstat"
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
    buildFeatures {
        compose = true
    }
    testOptions {
        // The JVM tests exercise rules that log when they refuse something (a preset the parser
        // could not read, a built-in a saved name shadows). Without this, android.util.Log throws
        // "not mocked" and the refusal path — the one worth testing — is the one that cannot run.
        unitTests.isReturnDefaultValues = true
        // The UI tests wait on content, not on transitions; animations only make them slower.
        animationsDisabled = true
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
    // Core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.collection)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.room.paging)
    ksp(libs.androidx.room.compiler)

    // Paging
    implementation(libs.androidx.paging.runtime)
    implementation(libs.androidx.paging.compose)

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.compose.ui.tooling.preview)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // Activity (for NetstatActivity)
    implementation(libs.androidx.activity.compose)

    // Lifecycle
    implementation(libs.androidx.lifecycle.runtime.ktx)

    // Moshi — streaming JSON + codegen adapters
    implementation(libs.moshi)
    ksp(libs.moshi.codegen)

    // Okio — streaming I/O for body capture + exports (previously transitive via Moshi/OkHttp)
    implementation(libs.okio)

    implementation(libs.dagger)
    ksp(libs.dagger.compiler)

    // Coroutines — Flow-based incremental text search (FileTextSearcher)
    implementation(libs.kotlinx.coroutines.core)

    // Unit tests (JVM only) for the text-search engine
    testImplementation(libs.junit)

    // Storage tests: the repository's SQL against a real (in-memory) SQLite, on a device
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.junit)
    // UI smoke tests: the real NetstatActivity, driven through Compose semantics. No
    // ui-test-manifest — that would ship a test activity in the library's debug variant, and the
    // tests launch NetstatActivity, which the library's own manifest declares.
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    // Compose brings 3.5.0, which crashes on Android 16 (InputManager.getInstance is gone).
    androidTestImplementation(libs.androidx.test.espresso)
}
