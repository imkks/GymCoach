import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

fun propOrEnv(name: String): String =
    (System.getenv(name) ?: localProps.getProperty(name) ?: "").trim()

val deepseekApiKey: String = propOrEnv("DEEPSEEK_API_KEY")
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

val releaseKeystorePath: String = propOrEnv("KEYSTORE_PATH")
val releaseKeystoreFile = releaseKeystorePath.takeIf { it.isNotBlank() }?.let { file(it) }
val hasReleaseSigning = releaseKeystoreFile != null && releaseKeystoreFile.exists()

val appVersionName: String = (project.findProperty("versionName") as String?)?.takeIf { it.isNotBlank() } ?: "1.0.0"
val appVersionCode: Int = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1

android {
    namespace = "com.evertrail.gymcoach"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.evertrail.gymcoach"
        minSdk = 28 // Android 9+ (Samsung S23 is Android 13-16 / API 33-36)
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = propOrEnv("KEYSTORE_PASSWORD")
                keyAlias = propOrEnv("KEY_ALIAS")
                keyPassword = propOrEnv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            // Dev convenience only: the LLM key is never baked into release
            // builds (production uses a backend proxy; see product plan).
            buildConfigField("String", "DEEPSEEK_API_KEY", "\"$deepseekApiKey\"")
        }
        release {
            buildConfigField("String", "DEEPSEEK_API_KEY", "\"\"")
            // Release hardening: R8 minify + resource shrinking with the
            // conservative keep rules in proguard-rules.pro (Room *_Impl,
            // MediaPipe/ONNX JNI, DataStore). Explicitly non-debuggable
            // so a stray manifest/property change can't ship a debug APK.
            isDebuggable = false
            isJniDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        htmlReport = true
        xmlReport = true
        abortOnError = true
        checkReleaseBuilds = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Backend 1: MediaPipe Pose Landmarker (GPU + CPU delegates, 2D + 3D world landmarks, 16KB page aligned)
    implementation("com.google.mediapipe:tasks-vision:0.10.29")

    // Backend 2: ONNX Runtime Mobile (NNAPI + XNNPACK CPU for RTMPose-s COCO-17)
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")

    // HTTP client for one-time model downloads & DeepSeek coaching API
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // CameraX for Live Guided Capture
    val cameraxVersion = "1.4.1"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")

    // Batch 0 foundation: Room (offline-first data layer), DataStore
    // (persisted settings), ViewModel for Compose.
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    // Batch 7: workout reminders (approximate delivery; no exact alarms).
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.xerial:sqlite-jdbc:3.41.2.2")
}
