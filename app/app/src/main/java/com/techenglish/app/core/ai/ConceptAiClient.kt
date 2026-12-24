package com.techenglish.app.core.ai

import com.aallam.openai.api.chat.ChatCompletionRequest
import com.aallam.openai.api.chat.ChatMessage
import com.aallam.openai.api.chat.ChatResponseFormat
import com.aallam.openai.api.logging.LogLevel
import com.aallam.openai.api.model.ModelId
import com.aallam.openai.api.http.Timeout
import com.aallam.openai.client.LoggingConfig
import com.aallam.openai.client.OpenAIConfig
import com.aallam.openai.client.OpenAIHost
import com.aallam.openai.client.OpenAI
import com.techenglish.app.core.network.QuickPracticePrepareResponse
import kotlin.time.Duration.Companion.seconds

/**
 * App 直连 OpenAI 兼容模型的唯一出口。
 * 连接配置（baseUrl / model / apiKey）在打包时内置进 App（[AppAiConfig]），
 * 不在服务端下发，不写 DataStore/Room，也不输出日志。
 */
class ConceptAiClient(
    private val aiConfig: AppAiConfig = AppAiConfig.embedded(),
) {
    val isConfigured: Boolean
        get() = aiConfig.isConfigured

    @Suppress("DEPRECATION")
    suspend fun complete(prepared: QuickPracticePrepareResponse): String {
        if (!aiConfig.isConfigured) {
            throw QuickPracticeException(
                "当前安装包未内置 AI 配置，请在打包前于 app/ai.properties 配置 AI_API_KEY 后重新打包",
            )
        }
        val timeout = prepared.timeoutSeconds.coerceAtLeast(30).seconds
        val config = OpenAIConfig(
            token = aiConfig.apiKey,
            logging = LoggingConfig(logLevel = LogLevel.None),
            timeout = Timeout(
                request = timeout,
                socket = timeout,
                connect = 10.seconds,
            ),
            host = OpenAIHost(baseUrl = aiConfig.normalizedBaseUrl().ensureTrailingSlash()),
        )
        val request = ChatCompletionRequest(
            model = ModelId(aiConfig.model),
            messages = listOf(
                ChatMessage.System(prepared.systemPrompt),
                ChatMessage.User(prepared.userPrompt),
            ),
            temperature = 0.2,
            maxTokens = prepared.maxOutputTokens,
            responseFormat = ChatResponseFormat.JsonObject,
        )
        val openAI = OpenAI(config)
        try {
            val completion = openAI.chatCompletion(request)
            return completion.choices.firstOrNull()?.message?.content?.trim().orEmpty()
                .ifBlank { throw QuickPracticeException("AI 没有返回题目内容，请重试") }
        } finally {
            openAI.close()
        }
    }

    private fun String.ensureTrailingSlash(): String =
        if (endsWith("/")) this else "$this/"
}
