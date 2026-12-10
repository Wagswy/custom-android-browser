plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val customPackageName = (project.findProperty("appPackageName") as String?)
    ?.trim()
    ?.takeIf { it.isNotEmpty() }
    ?: "com.wagswy.custombrowser"

val customAppLabel = (project.findProperty("appLabel") as String?)
    ?.trim()
    ?.takeIf { it.isNotEmpty() }
    ?: "Wagswy Browser"

val customVersionName = (project.findProperty("appVersionName") as String?)
    ?.trim()
    ?.takeIf { it.isNotEmpty() }
    ?: "1.0.0"

android {
    namespace = "com.wagswy.custombrowser"
    compileSdk = 34

    defaultConfig {
        applicationId = customPackageName
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = customVersionName
        resValue("string", "app_name", customAppLabel.replace("'", "\\'"))
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.webkit:webkit:1.11.0")
}
