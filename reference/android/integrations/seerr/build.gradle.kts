plugins {
    id("plexcinema.android.library")
    id("plexcinema.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.plexcinema.integrations.seerr"
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":domain"))
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.hilt.android)
    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
}
