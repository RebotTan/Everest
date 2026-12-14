plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.script"
    compileSdk { version = release(37) }
    defaultConfig {
        minSdk = 26
        consumerProguardFiles += file("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(libs.mozilla.rhino)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.okhttp)
    implementation(libs.androidx.collection)
}
