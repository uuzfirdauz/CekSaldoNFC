import java.util.Properties

plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

// Kunci tanda tangan release dibaca dari keystore.properties (tidak ikut repo)
val keyProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.ceksaldo.nfc"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.ceksaldo.nfc"
        minSdk = 21; targetSdk = 34
        versionCode = 3; versionName = "1.1.1"
    }
    signingConfigs {
        create("release") {
            if (keyProps.isNotEmpty()) {
                storeFile = rootProject.file(keyProps.getProperty("storeFile"))
                storePassword = keyProps.getProperty("storePassword")
                keyAlias = keyProps.getProperty("keyAlias")
                keyPassword = keyProps.getProperty("keyPassword")
            }
        }
    }
    buildTypes { release {
        if (keyProps.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
        isMinifyEnabled = true; isShrinkResources = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")) } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
}
