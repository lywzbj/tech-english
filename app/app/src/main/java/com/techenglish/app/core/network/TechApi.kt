package com.techenglish.app.core.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * /api/v1 端点（登录 / setup / me / sync）。业务数据全部经 /sync/pull 落库，
 * 页面只读本地 Room，不再直连业务端点——与离线优先架构一致。
 */
interface TechApi {

    @GET("api/v1/setup/status")
    suspend fun setupStatus(): SetupStatusResponse

    @POST("api/v1/setup")
    suspend fun setup(@Body body: SetupRequest): AuthResponse

    @POST("api/v1/auth/login")
    suspend fun login(@Body body: LoginRequest): AuthResponse

    @POST("api/v1/auth/register")
    suspend fun register(@Body body: SetupRequest): AuthResponse

    @POST("api/v1/auth/refresh")
    suspend fun refresh(): AuthResponse

    @POST("api/v1/auth/logout")
    suspend fun logout(): retrofit2.Response<Unit>

    @GET("api/v1/me")
    suspend fun me(): MeResponse

    // ---- sync ----

    @GET("api/v1/sync/status")
    suspend fun syncStatus(): StatusResponse

    /** 公开内容：概念树 + 全站试卷/题目 + 词标签，无需登录。 */
    @GET("api/v1/sync/content")
    suspend fun syncContent(@Query("since") since: String?): PullResponse

    /** 个人数据：当前账号的试卷与答题历史，需要登录。 */
    @GET("api/v1/sync/pull")
    suspend fun syncPull(@Query("since") since: String?): PullResponse

    /** 上传本地在线查词得到的单词（服务端缺失才插入），返回服务端规范行。 */
    @POST("api/v1/sync/words")
    suspend fun pushWords(@Body body: PushWordsRequest): PushWordsResponse

    @POST("api/v1/sync/attempts")
    suspend fun pushAttempt(@Body body: PushAttemptRequest): PushAttemptResponse

    // ---- vocabulary（生词本，需登录） ----

    @GET("api/v1/vocabulary")
    suspend fun vocabularyList(): VocabListResponse

    @GET("api/v1/vocabulary/due")
    suspend fun vocabularyDue(@Query("limit") limit: Int = 20): VocabDueResponse

    @POST("api/v1/vocabulary")
    suspend fun vocabularyAdd(@Body body: VocabAddRequest): VocabCardDto

    @POST("api/v1/vocabulary/batch")
    suspend fun vocabularyBatchAdd(@Body body: VocabBatchAddRequest): VocabBatchAddResponse

    @POST("api/v1/vocabulary/{userVocabId}/review")
    suspend fun vocabularyReview(
        @Path("userVocabId") userVocabId: Long,
        @Body body: VocabReviewRequest,
    ): VocabReviewResponse

    @GET("api/v1/vocabulary/lookup")
    suspend fun vocabularyLookup(@Query("word") word: String): VocabLookupResponse
}
