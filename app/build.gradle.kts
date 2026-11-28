plugins {
    id("com.android.application")
}

android {
    namespace = "com.kiyansh1425.pioneerblueplayer"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.kiyansh1425.pioneerblueplayer"
        minSdk = 21
        targetSdk = 33
        versionCode = 3
        versionName = "1.2"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = false
        }
    }
}
