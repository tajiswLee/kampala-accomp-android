// 핵심 로직(곡 파일·코드·편곡·인도). 안드로이드에 묶이지 않은 순수 Kotlin이라 맥에서 바로 시험한다: ./gradlew :core:test
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}
// 맥에 있는 JDK(Android Studio 내장, 25)로 돌리고 결과물은 17 수준으로 만든다(앱과 맞춤)
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
java { targetCompatibility = JavaVersion.VERSION_17; sourceCompatibility = JavaVersion.VERSION_17 }
dependencies {
    implementation(libs.kotlinx.serialization.json)
    testImplementation(kotlin("test"))
}
tasks.test { useJUnitPlatform() }
