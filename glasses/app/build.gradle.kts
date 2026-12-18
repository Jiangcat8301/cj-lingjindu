import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.youthimpacthub.lingjindu.rokid"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.youthimpacthub.lingjindu.rokid"
        minSdk = 31
        targetSdk = 34
        versionCode = 13
        versionName = "0.5.10"
    }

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
    // 静默拍照：CameraX（ImageCapture，无预览）
    implementation("androidx.camera:camera-core:1.3.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
}
