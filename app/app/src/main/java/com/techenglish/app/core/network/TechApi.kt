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

    /** 上传未提交的练习备份；服务端复用/创建练习 attempt 并保存进度。 */
    @POST("api/v1/sync/practice")
    suspend fun pushPractice(@Body body: PushPracticeRequest): PushPracticeResponse

    /** 上传本地阅读笔记（新建/删除），返回服务端规范行。 */
    @POST("api/v1/sync/reading-notes")
    suspend fun pushReadingNotes(@Body body: PushReadingNotesRequest): PushReadingNotesResponse

    /** 上传本地阅读进度。 */
    @POST("api/v1/sync/reading-progress")
    suspend fun pushReadingProgress(@Body body: PushReadingProgressRequest): PushReadingProgressResponse

    /** 上传离线完成阅读记录，由服务端重算并生成阅读会话。 */
    @POST("api/v1/sync/reading-sessions")
    suspend fun pushReadingSessions(@Body body: PushReadingSessionsRequest): PushReadingSessionsResponse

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

    // ---- concept quick practice（需登录；模型由 App 直连） ----

    @GET("api/v1/concepts/nodes/{id}/exercises")
    suspend fun conceptExerciseSetup(@Path("id") id: Long): ConceptExerciseSetupResponse

    @POST("api/v1/concepts/nodes/{id}/quick-practice/prepare")
    suspend fun prepareQuickPractice(
        @Path("id") id: Long,
        @Body body: QuickPracticePrepareRequest,
    ): QuickPracticePrepareResponse

    @POST("api/v1/concepts/nodes/{id}/quick-practice")
    suspend fun saveQuickPractice(
        @Path("id") id: Long,
        @Body body: QuickPracticeSaveRequest,
    ): ConceptExerciseSetDetail

    @GET("api/v1/concepts/exercises/{setId}")
    suspend fun conceptExerciseDetail(@Path("setId") setId: Long): ConceptExerciseSetDetail

    @POST("api/v1/concepts/exercises/{setId}/attempts")
    suspend fun submitConceptExercise(
        @Path("setId") setId: Long,
        @Body body: ConceptSubmitRequest,
    ): ConceptSubmitResponse
}
