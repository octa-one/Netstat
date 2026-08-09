plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "aam.netstat"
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
    buildFeatures {
        compose = true
    }
    testOptions {
        // The JVM tests exercise rules that log when they refuse something (a preset the parser
        // could not read, a built-in a saved name shadows). Without this, android.util.Log throws
        // "not mocked" and the refusal path — the one worth testing — is the one that cannot run.
        unitTests.isReturnDefaultValues = true
    }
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
}
