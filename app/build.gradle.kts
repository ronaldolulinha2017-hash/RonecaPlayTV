
plugins {
    id("com.android.application")
}

android {
    namespace = "br.com.ronecaplaytv"
    compileSdk = 35

    defaultConfig {
        applicationId = "br.com.ronecaplaytv"
        minSdk = 23
        targetSdk = 28
        versionCode = 1
        versionName = "1.0"
    }
}

dependencies {
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
}
