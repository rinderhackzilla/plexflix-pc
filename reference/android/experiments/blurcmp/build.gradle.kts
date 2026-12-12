plugins {
    id("plexcinema.android.library")
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.ezoushen.blur.cmp"
    buildFeatures {
        buildConfig = true
        compose = true
    }
    defaultConfig {
        buildConfigField("boolean", "BLUR_PERF_ENABLED", "true")
    }
    // Vendored code: the API 26 capture class only exists behind SDK_INT checks, which lint cannot follow.
    lint { disable += "NewApi" }
    sourceSets {
        getByName("main") {
            java.srcDir("vendor/kotlin")
            res.srcDir("vendor/res")
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation("androidx.graphics:graphics-core:1.0.2")
}
