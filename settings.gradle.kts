pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "kampala-accomp-android"
include(":core")
// 앱 모듈은 Android SDK가 있어야 구성됨. SDK가 없는 PC에서도 핵심 로직 시험(:core:test)은 돌도록 SDK가 있을 때만 넣는다
val sdk = System.getenv("ANDROID_HOME") ?: "${System.getProperty("user.home")}/Library/Android/sdk"
if (file("local.properties").exists() || file(sdk).exists()) include(":app")
