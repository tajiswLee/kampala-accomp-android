import java.util.Properties

// AGP 9부터 Kotlin은 AGP에 내장(org.jetbrains.kotlin.android 플러그인을 쓰지 않음)
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "app.kampala.accomp"
    compileSdk = 37      // 이 맥에 설치된 SDK 플랫폼(android-37)
    defaultConfig {
        applicationId = "app.kampala.accomp"
        minSdk = 31        // 갤럭시탭 S9(안드로이드 16)만 대상이라 넉넉히
        targetSdk = 36   // 갤럭시탭 S9: 안드로이드 16(API 36)
        versionCode = 10
        versionName = "1.0"
        ndk { abiFilters += "arm64-v8a" }   // 갤럭시탭 S9(arm64)만. FluidSynth .so도 arm64만 넣음
        externalNativeBuild { cmake { arguments += "-DANDROID_STL=c++_shared" } } // FluidSynth·Oboe가 libc++_shared.so를 씀
    }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt") } }
    androidResources { noCompress += "sf2" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    // 정식 APK 서명: release-key/keystore.properties(git 제외, 이 맥에만). 키를 잃으면 같은 앱으로 업데이트할 수 없음(지우고 다시 설치)
    val keyProps = rootProject.file("release-key/keystore.properties").takeIf { it.exists() }?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }
    signingConfigs {
        if (keyProps != null) create("release") {
            storeFile = rootProject.file(keyProps.getProperty("storeFile"))
            storePassword = keyProps.getProperty("storePassword")
            keyAlias = keyProps.getProperty("keyAlias")
            keyPassword = keyProps.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false // 줄이기를 하면 JNI(NativeEngine) 함수 이름이 바뀔 수 있음
            if (keyProps != null) signingConfig = signingConfigs.getByName("release")
        }
    }
}
dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
}
