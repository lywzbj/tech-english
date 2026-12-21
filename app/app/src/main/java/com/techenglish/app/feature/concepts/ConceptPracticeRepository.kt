package com.techenglish.app.feature.concepts

import com.techenglish.app.core.ai.ConceptAiClient
import com.techenglish.app.core.ai.QuickPracticeException
import com.techenglish.app.core.ai.QuickPracticeParser
import com.techenglish.app.core.network.ApiClient
import com.techenglish.app.core.network.ApiError
import com.techenglish.app.core.network.ConceptAnswerItem
import com.techenglish.app.core.network.ConceptExerciseSetDetail
import com.techenglish.app.core.network.ConceptExerciseSetupResponse
import com.techenglish.app.core.network.ConceptSubmitRequest
import com.techenglish.app.core.network.ConceptSubmitResponse
import com.techenglish.app.core.network.QuickPracticePrepareRequest
import com.techenglish.app.core.network.QuickPracticePrepareResponse
import com.techenglish.app.core.network.QuickPracticeQuestion
import com.techenglish.app.core.network.QuickPracticeSaveRequest
import com.techenglish.app.core.network.TechApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException

/** 概念速练接口错误（message 可直接展示给用户）。 */
class ConceptPracticeException(message: String) : Exception(message)

/**
 * 概念随堂速练访问层。
 * 服务端接口复用现有登录态与 Retry/Auth；AI 请求由 [ConceptAiClient] 直连，
 * 密钥等连接配置来自打包时内置的 app/ai.properties（BuildConfig），不落盘。
 */
class ConceptPracticeRepository(
    private val client: ApiClient,
    private val aiClient: ConceptAiClient = ConceptAiClient(),
) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    /** 当前安装包是否内置了可用的 AI 连接配置。 */
    val aiConfigured: Boolean
        get() = aiClient.isConfigured

    suspend fun setup(nodeId: Long): ConceptExerciseSetupResponse =
        serverCall("加载练习信息") { conceptExerciseSetup(nodeId) }

    suspend fun prepare(nodeId: Long, questionCount: Int): QuickPracticePrepareResponse =
        serverCall("准备 AI 出题") {
            prepareQuickPractice(nodeId, QuickPracticePrepareRequest(questionCount))
        }

    /** Calls the provider directly and validates the result; retries once on malformed output. */
    suspend fun generateQuestions(prepared: QuickPracticePrepareResponse): List<QuickPracticeQuestion> {
        var lastError: QuickPracticeException? = null
        repeat(2) { attempt ->
            try {
                val raw = withContext(Dispatchers.IO) { aiClient.complete(prepared) }
                val parsed = QuickPracticeParser.parse(raw)
                return QuickPracticeParser.validate(
                    parsed,
                    prepared.questionCount,
                    prepared.mcqCount,
                    prepared.trueFalseCount,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: QuickPracticeException) {
                lastError = e
            } catch (e: Exception) {
                lastError = QuickPracticeException(aiErrorMessage(e))
            }
        }
        throw lastError ?: QuickPracticeException("AI 出题失败，请重试")
    }

    suspend fun save(
        nodeId: Long,
        prepared: QuickPracticePrepareResponse,
        questions: List<QuickPracticeQuestion>,
    ): ConceptExerciseSetDetail = serverCall("保存练习") {
        saveQuickPractice(
            nodeId,
            QuickPracticeSaveRequest(
                questionCount = prepared.questionCount,
                promptVersion = prepared.promptVersion,
                questions = questions,
            ),
        )
    }

    suspend fun detail(setId: Long): ConceptExerciseSetDetail =
        serverCall("加载练习") { conceptExerciseDetail(setId) }

    suspend fun submit(setId: Long, answers: Map<Int, String>): ConceptSubmitResponse =
        serverCall("提交练习") {
            submitConceptExercise(
                setId,
                ConceptSubmitRequest(
                    answers = answers.map { (index, answer) ->
                        ConceptAnswerItem(index = index, answer = answer)
                    },
                ),
            )
        }

    private suspend fun <T> serverCall(action: String, block: suspend TechApi.() -> T): T {
        val ready = runCatching { client.ensureAuthenticated() }.getOrDefault(false)
        if (!ready) {
            throw ConceptPracticeException("登录状态已失效或无法连接服务器，请重新登录后重试")
        }
        return try {
            withContext(Dispatchers.IO) { client.api.block() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            throw ConceptPracticeException(httpMessage(e, action))
        } catch (e: IOException) {
            throw ConceptPracticeException("无法连接服务器，请检查网络后重试")
        } catch (e: Exception) {
            throw ConceptPracticeException("${action}失败：${e.message ?: "未知错误"}")
        }
    }

    private fun httpMessage(e: HttpException, action: String): String {
        val body = runCatching { e.response()?.errorBody()?.string() }.getOrNull()
        val serverMessage = body?.let {
            runCatching { json.decodeFromString<ApiError>(it).message }.getOrNull()
        }
        if (!serverMessage.isNullOrBlank()) return serverMessage
        return when (e.code()) {
            401 -> "登录状态已失效，请重新登录"
            403 -> "当前账号没有权限执行该操作"
            404 -> "${action}：没有找到对应数据"
            429 -> "AI 服务请求过于频繁，请稍后重试"
            else -> "${action}失败（HTTP ${e.code()}）"
        }
    }

    private fun aiErrorMessage(error: Throwable): String {
        val detail = buildString {
            append(error.message.orEmpty())
            append(' ')
            error.cause?.message?.let { append(it) }
        }.lowercase()
        return when {
            "401" in detail || "403" in detail -> "AI 服务鉴权失败，请检查 App 打包时内置的 API Key 是否正确"
            "429" in detail -> "AI 服务限流，请稍后重试"
            "timeout" in detail || "timed out" in detail -> "AI 服务响应超时，请稍后重试"
            "unable to resolve host" in detail || "connect" in detail -> "无法连接 AI 服务，请检查网络后重试"
            else -> "AI 出题失败，请重试"
        }
    }
}
