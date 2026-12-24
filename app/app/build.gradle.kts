import org.gradle.api.JavaVersion
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// App 端概念随堂速练直连模型的连接配置（含 API Key）。
// 打包时写入 BuildConfig 随 APK 内置；优先级：Gradle 属性 > 环境变量 > app/ai.properties。
val aiConfigFile = rootProject.file("ai.properties")
val aiConfig = Properties().apply {
    if (aiConfigFile.exists()) {
        aiConfigFile.inputStream().use { load(it) }
    }
}

fun aiConfigValue(name: String, default: String = ""): String {
    val gradleValue = (project.findProperty(name) as String?)?.trim().orEmpty()
    if (gradleValue.isNotEmpty()) return gradleValue
    val envValue = System.getenv(name)?.trim().orEmpty()
    if (envValue.isNotEmpty()) return envValue
    val fileValue = aiConfig.getProperty(name)?.trim().orEmpty()
    if (fileValue.isNotEmpty()) return fileValue
    return default
}

fun buildConfigString(value: String): String =
    "\"" + value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "\\r") + "\""

val appAiBaseUrl = aiConfigValue("AI_BASE_URL", "https://api.deepseek.com/v1")
val appAiModel = aiConfigValue("AI_MODEL", "deepseek-chat")
val appAiApiKey = aiConfigValue("AI_API_KEY")
if (appAiApiKey.isBlank()) {
    logger.warn("AI_API_KEY 未配置：概念随堂速练将不可用，请参考 app/ai.properties.example 配置 app/ai.properties 后重新打包。")
}

android {
    namespace = "com.techenglish.app"
    // 本机 SDK 只有 android-36.1 平台目录（API 36 修订 1）；用目录名直指。
    compileSdk = 36

    defaultConfig {
        applicationId = "com.techenglish.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "AI_BASE_URL", buildConfigString(appAiBaseUrl))
        buildConfigField("String", "AI_MODEL", buildConfigString(appAiModel))
        buildConfigField("String", "AI_API_KEY", buildConfigString(appAiApiKey))
    }

    buildFeatures {
        buildConfig = true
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
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation.compose)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore.preferences)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.openai.client)
    implementation(libs.ktor.client.cio)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.commonmark)
    implementation(libs.commonmark.gfm)
    implementation(libs.jbcrypt)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.compose.ui.tooling.preview)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.espresso.core)
}
