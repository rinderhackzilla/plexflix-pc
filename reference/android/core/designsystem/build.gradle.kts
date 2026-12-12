plugins {
    id("plexcinema.android.library")
    id("plexcinema.android.compose")
}

android {
    namespace = "com.plexcinema.core.designsystem"
}

dependencies {
    implementation(project(":domain"))
    implementation(libs.zxing.core)
    implementation(libs.coil.compose)
    api(libs.androidx.compose.material.icons)
    testImplementation(libs.junit)
}
