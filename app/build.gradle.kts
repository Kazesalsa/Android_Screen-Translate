import java.util.Properties

plugins {
    id("com.android.application")
}

val hasGoogleServicesJson = file("google-services.json").exists()
    || file("src/debug/google-services.json").exists()
    || file("src/release/google-services.json").exists()
    || file("src/google-services.json").exists()

if (hasGoogleServicesJson) {
    apply(plugin = "com.google.gms.google-services")
} else {
    logger.lifecycle("ScreenTranslate: Chua co app/google-services.json -> Build che do Offline (Firebase tu dong bat khi them file).")
}

val localProperties = Properties().apply {
    val localFile = rootProject.file("local.properties")
    if (localFile.exists()) {
        localFile.inputStream().use { load(it) }
    }
}

fun getLocalProperty(key: String): String {
    return localProperties.getProperty(key, "").trim().replace("\"", "\\\"")
}

android {
    namespace = "com.dack.screentranslate"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.dack.screentranslate"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Doc key PayOS tu local.properties (khong hardcode trong source code)
        buildConfigField("String", "PAYOS_CLIENT_ID", "\"${getLocalProperty("PAYOS_CLIENT_ID")}\"")
        buildConfigField("String", "PAYOS_API_KEY", "\"${getLocalProperty("PAYOS_API_KEY")}\"")
        buildConfigField("String", "PAYOS_CHECKSUM_KEY", "\"${getLocalProperty("PAYOS_CHECKSUM_KEY")}\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
}

dependencies {
    // AndroidX Core & UI
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.activity:activity:1.9.3")
    implementation("androidx.fragment:fragment:1.8.5")

    // Lifecycle (ViewModel & LiveData)
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.8.7")
    implementation("androidx.lifecycle:lifecycle-livedata:2.8.7")

    // WorkManager (Nhắc ôn tập hằng ngày)
    implementation("androidx.work:work-runtime:2.10.0")

    // Firebase (Cloud Firestore & Authentication)
    implementation(platform("com.google.firebase:firebase-bom:35.2.0"))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-auth")

    // Room Database (Local cache / Từ điển offline)
    implementation("androidx.room:room-runtime:2.6.1")
    annotationProcessor("androidx.room:room-compiler:2.6.1")

    // Google ML Kit (OCR đa ngôn ngữ & On-device Translation)
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.mlkit:text-recognition-japanese:16.0.1")
    implementation("com.google.mlkit:text-recognition-korean:16.0.1")
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
    implementation("com.google.mlkit:translate:17.0.3")

    // Testing
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
}
