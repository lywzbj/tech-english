package com.techenglish.app.core.ai

import com.techenglish.app.BuildConfig

/**
 * App 打包时内置的 AI 连接配置（由 app/ai.properties 写入 BuildConfig）。
 * 不写日志、不落盘，仅在 App 直连模型时使用。
 */
data class AppAiConfig(
    val baseUrl: String,
    val model: String,
    val apiKey: String,
) {
    val isConfigured: Boolean
        get() = baseUrl.isNotBlank() && model.isNotBlank() && apiKey.isNotBlank()

    fun normalizedBaseUrl(): String {
        val raw = baseUrl.trim().trimEnd('/')
        if (raw.isEmpty()) return ""
        return if (raw.endsWith("/v1")) raw else "$raw/v1"
    }

    override fun toString(): String =
        "AppAiConfig(baseUrl=$baseUrl, model=$model, apiKey=***)"

    companion object {
        fun embedded(): AppAiConfig = AppAiConfig(
            baseUrl = BuildConfig.AI_BASE_URL.trim(),
            model = BuildConfig.AI_MODEL.trim(),
            apiKey = BuildConfig.AI_API_KEY.trim(),
        )
    }
}
