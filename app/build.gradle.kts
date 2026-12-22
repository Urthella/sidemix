plugins {
    id("com.android.application") version "9.5.3"
}

android {
    namespace = "io.github.urthella.sidemix"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.urthella.sidemix"
        // The shell user may route audio since Android 13.
        minSdk = 33
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    signingConfigs {
        // A shared test key, so a new CI build installs over the last one. It never signs a release.
        getByName("debug") {
            storeFile = rootProject.file("debug.keystore")
            storeType = "pkcs12"
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug { applicationIdSuffix = ".debug" }
    }

    // Google's encrypted dependency list; F-Droid rejects it.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    testImplementation("junit:junit:4.13.2")
}
