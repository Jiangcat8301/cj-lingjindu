import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.youthimpacthub.lingjindu.mobile"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.youthimpacthub.lingjindu.mobile"
        minSdk = 30        // Android 11（2026-12-12 定：会话 SQLite + DataStore + 双语）
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
        // 只打 arm64-v8a：sherpa-onnx 的 4 个 ABI 全带上 APK 会多 100MB
        ndk { abiFilters += "arm64-v8a" }
    }

    // 2026-12-14：模型不再捆在 assets 里（首次启动下载到 filesDir），不需要 noCompress onnx

    // BuildConfig.VERSION_NAME 要用（握手里交换版本号）→ AGP 8 默认关闭 buildConfig
    buildFeatures { buildConfig = true }

    // 签名配置来自全局 ~/.gradle/gradle.properties（不入库）
    // 属性缺失时保持未配置状态 —— unsigned 构建（CI 的 build job）不能因为缺 storeFile 失败
    signingConfigs {
        create("release") {
            val storePath = project.findProperty("LINGJINDU_STORE_FILE") as String?
            if (storePath != null) {
                storeFile = file(storePath)
                storePassword = project.findProperty("LINGJINDU_STORE_PASSWORD") as String?
                keyAlias = project.findProperty("LINGJINDU_KEY_ALIAS") as String?
                keyPassword = project.findProperty("LINGJINDU_KEY_PASSWORD") as String?
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (project.findProperty("LINGJINDU_STORE_FILE") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")

    // 设置项：会话时间显示方式 / 语言
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    // 扫码：ML Kit bundled（不依赖 GMS）+ CameraX
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    implementation("androidx.camera:camera-core:1.3.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // sherpa-onnx 官方 AAR（含 onnxruntime + jniLibs，随 APK 打进手机）
    implementation(files("libs/sherpa-onnx-2.0.4.aar"))
}
