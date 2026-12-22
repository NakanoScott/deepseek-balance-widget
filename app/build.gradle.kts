plugins {
    id("com.android.application")
}

android {
    namespace = "com.geek.deepseekbalance"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.geek.deepseekbalance"
        minSdk = 26
        targetSdk = 35
        versionCode = 10
        versionName = "2.3.3"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("debug")
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
}
