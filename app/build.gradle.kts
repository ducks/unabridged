plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.kotlin)
    alias(libs.plugins.compose)
    alias(libs.plugins.ksp)
}
android {
    namespace = "dev.getmoist.unabridged"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "dev.getmoist.unabridged"
        minSdk = 34
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}
kotlin { jvmToolchain(21) }
dependencies {
    implementation(libs.material)
    implementation(libs.activity)
    implementation(libs.coroutines)
    implementation(libs.room)
    ksp(libs.compiler)
    implementation(libs.player)
    implementation(libs.session)
    implementation(libs.http)
    implementation(libs.zip)
    testImplementation(libs.junit)
    testImplementation(libs.mock)
}
