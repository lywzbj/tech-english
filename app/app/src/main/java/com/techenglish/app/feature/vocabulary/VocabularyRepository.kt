package com.techenglish.app.feature.vocabulary

import com.techenglish.app.core.network.ApiClient
import com.techenglish.app.core.network.ApiError
import com.techenglish.app.core.network.TechApi
import com.techenglish.app.core.network.VocabAddRequest
import com.techenglish.app.core.network.VocabBatchAddRequest
import com.techenglish.app.core.network.VocabBatchAddResponse
import com.techenglish.app.core.network.VocabCardDto
import com.techenglish.app.core.network.VocabDueResponse
import com.techenglish.app.core.network.VocabListResponse
import com.techenglish.app.core.network.VocabLookupResponse
import com.techenglish.app.core.network.VocabReviewRequest
import com.techenglish.app.core.network.VocabReviewResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException

/** 生词本接口错误（message 可直接展示给用户）。 */
class VocabApiException(message: String) : Exception(message)

/**
 * 生词本访问层：直接调用服务端 /api/v1/vocabulary 接口。
 * 生词本属于用户数据，需要登录；会话缺失时先由 ApiClient 换取远端 token。
 * 复习间隔与状态由服务端 SrsScheduler 统一计算，与 PC 端保持完全一致。
 */
class VocabularyRepository(private val client: ApiClient) {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    suspend fun list(): VocabListResponse = call("加载生词本") { vocabularyList() }

    suspend fun due(limit: Int = 20): VocabDueResponse = call("加载复习队列") { vocabularyDue(limit) }

    suspend fun lookup(word: String): VocabLookupResponse =
        call("查询单词") { vocabularyLookup(word) }

    suspend fun add(request: VocabAddRequest): VocabCardDto =
        call("加入生词本") { vocabularyAdd(request) }

    suspend fun batchAdd(items: List<VocabAddRequest>): VocabBatchAddResponse =
        call("加入生词本") { vocabularyBatchAdd(VocabBatchAddRequest(items)) }

    suspend fun review(userVocabId: Long, rating: Int): VocabReviewResponse =
        call("保存复习结果") { vocabularyReview(userVocabId, VocabReviewRequest(rating)) }

    private suspend fun <T> call(action: String, block: suspend TechApi.() -> T): T {
        val ready = runCatching { client.ensureAuthenticated() }.getOrDefault(false)
        if (!ready) {
            throw VocabApiException("登录状态已失效或无法连接服务器，请重新登录后重试")
        }
        return try {
            withContext(Dispatchers.IO) { client.api.block() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: HttpException) {
            throw VocabApiException(httpMessage(e, action))
        } catch (e: IOException) {
            throw VocabApiException("无法连接服务器，请检查网络后重试")
        } catch (e: Exception) {
            throw VocabApiException("${action}失败：${e.message ?: "未知错误"}")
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
            404 -> "${action}：没有找到对应数据"
            else -> "${action}失败（HTTP ${e.code()}）"
        }
    }
}
