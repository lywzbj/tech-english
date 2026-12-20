package com.techenglish.app.core.network

import kotlinx.coroutines.Dispatchers

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import java.util.concurrent.TimeUnit

/**
 * 网络栈：Retrofit + OkHttp。
 * - accessToken 存内存（与前端 http.ts 一致，不落盘）；
 * - refresh_token HttpOnly cookie 持久化到 DataStore，重启恢复会话；
 * - 401 时 authenticator 调 /auth/refresh 轮换并重放（复刻前端拦截器行为）。
 *
 * 基地址可配置（模拟器默认 http://10.0.2.2:8080，真机填局域网 IP）。
 */
class ApiClient private constructor(
    private val sessionStore: SessionStore,
) {
    var baseUrl: String = DEFAULT_BASE
        private set

    @Volatile private var accessToken: String? = null
    /** 本地 SQLite 校验通过后的凭据，仅保存在内存中，用于联网时换取远端会话。 */
    @Volatile private var pendingEmail: String? = null
    @Volatile private var pendingPassword: String? = null
    private val sessionMutex = Mutex()
    private val refreshMutex = Mutex()
    private val authEvents = MutableStateFlow<AuthEvent>(AuthEvent.Idle)
    val events: StateFlow<AuthEvent> = authEvents

    private val cookieJar = PersistentCookieJar(sessionStore)

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    private val okHttp: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS) // 同步 pull/词库下载都走这条链
        .addInterceptor { chain ->
            val request = chain.request()
            val token = accessToken
            val authorized = if (token != null && request.header("Authorization") == null) {
                request.newBuilder().header("Authorization", "Bearer $token").build()
            } else {
                request
            }
            chain.proceed(authorized)
        }
        .authenticator { _, response ->
            // 401 → 刷新一次并重放；刷新失败广播 auth:expired 等价事件。
            // 登录/刷新等认证端点自身的 401 直接放行，避免刷新请求再次 401 递归死锁。
            val request = response.request
            if (request.header(RETRY_HEADER) != null) return@authenticator null
            val path = request.url.encodedPath
            if (path.startsWith("/api/v1/auth/") || path.startsWith("/api/v1/setup")) {
                return@authenticator null
            }
            val refreshed = runBlockingRefresh(request)
            if (refreshed != null) {
                request.newBuilder()
                    .header("Authorization", "Bearer $refreshed")
                    .header(RETRY_HEADER, "1")
                    .build()
            } else {
                null
            }
        }
        .build()

    var api: TechApi = buildApi()
        private set

    private fun buildApi(): TechApi = Retrofit.Builder()
        .baseUrl(baseUrl.ensureSlash())
        .client(okHttp)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(TechApi::class.java)

    fun setBaseUrl(url: String) {
        baseUrl = url.trim().trimEnd('/').ifEmpty { DEFAULT_BASE }
        // baseUrl 变更后 Retrofit 实例失效，重建；cookie 恢复域名也跟随新地址。
        api = buildApi()
        cookieJar.bindHost(baseUrlHost())
    }

    /** 启动时恢复：读保存的 baseUrl + refresh cookie。 */
    suspend fun bootstrap() {
        sessionStore.baseUrl()?.let { saved ->
            baseUrl = saved
            api = buildApi()
        }
        cookieJar.bindHost(baseUrlHost())
        cookieJar.restore()
    }

    private fun baseUrlHost(): String =
        baseUrl.toHttpUrlOrNull()?.host ?: "localhost"

    fun setAccessToken(token: String?) {
        accessToken = token
    }

    fun currentToken(): String? = accessToken

    /** 登录/注册/setup 成功后调用。 */
    fun onAuthenticated(response: AuthResponse) {
        accessToken = response.accessToken
        clearPendingCredentials()
        authEvents.value = AuthEvent.LoggedIn(response.user)
    }

    /** 本地登录校验通过后暂存凭据，联网换取远端 token 后自动清除。 */
    fun rememberCredentials(email: String, password: String) {
        pendingEmail = email
        pendingPassword = password
    }

    fun clearPendingCredentials() {
        pendingEmail = null
        pendingPassword = null
    }

    /**
     * 确保当前有可用的远端会话：已有 accessToken 直接通过；否则用本地登录
     * 暂存的凭据换取 token，再退回用持久化的 refresh cookie 恢复。
     * 用于同步与生词本等需要登录的个人数据接口。
     */
    suspend fun ensureAuthenticated(): Boolean = sessionMutex.withLock {
        if (accessToken != null) return@withLock true
        val email = pendingEmail
        val password = pendingPassword
        if (email != null && password != null) {
            val response = withContext(Dispatchers.IO) {
                runCatching { api.login(LoginRequest(email, password)) }.getOrNull()
            }
            if (response != null) {
                onAuthenticated(response)
                sessionStore.saveUser(response.user)
                return@withLock true
            }
        }
        if (sessionStore.hasRefreshCookie()) {
            val me = restoreSession()
            if (me != null) {
                sessionStore.saveUser(me.user)
                return@withLock true
            }
        }
        false
    }

    suspend fun logout() {
        withContext(Dispatchers.IO) {
            runCatching { api.logout() }
        }
        clearLocalSession()
    }

    /**
     * 清除本机会话与个人同步游标（不访问网络）。退出登录或切换服务器地址时使用；
     * 公开内容游标保留，避免切换账号后重复拉取概念与试卷。
     */
    suspend fun clearLocalSession() {
        accessToken = null
        clearPendingCredentials()
        cookieJar.clear()
        sessionStore.clearSession()
        sessionStore.saveSyncCursor("")
        authEvents.value = AuthEvent.Expired
    }

    /** 用持久化的 refresh cookie 恢复会话（App 启动时）。 */
    suspend fun restoreSession(): MeResponse? = withContext(Dispatchers.IO) {
        if (!sessionStore.hasRefreshCookie()) return@withContext null
        val refreshed = doRefresh()
        if (refreshed == null) {
            null
        } else {
            accessToken = refreshed.accessToken
            runCatching { api.me() }.getOrNull()
        }
    }

    private suspend fun doRefresh(): AuthResponse? = refreshMutex.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                api.refresh()
            }.getOrElse {
                null
            }
        }
    }

    private fun runBlockingRefresh(original: Request): String? {
        // OkHttp authenticator 在 IO 线程同步执行；用 runBlocking 快速完成一次 refresh。
        val refreshed = kotlinx.coroutines.runBlocking { doRefresh() }
        if (refreshed == null) {
            accessToken = null
            authEvents.value = AuthEvent.Expired
            return null
        }
        accessToken = refreshed.accessToken
        return refreshed.accessToken
    }

    /** 词库文件下载：直接走 OkHttp 流式写文件。 */
    fun downloadYoudao(target: java.io.File, version: String?, onProgress: (Long, Long) -> Unit) {
        val url = "${baseUrl.ensureSlash()}api/v1/sync/youdao" +
            (if (version.isNullOrBlank()) "" else "?version=${java.net.URLEncoder.encode(version, "UTF-8")}")
        val request = Request.Builder().url(url).get()
            .also { accessToken?.let { t -> it.header("Authorization", "Bearer $t") } }
            .build()
        okHttp.newCall(request).execute().use { response ->
            if (response.code == 304) {
                throw NotModifiedException()
            }
            if (!response.isSuccessful) {
                throw IllegalStateException("词库下载失败 HTTP ${response.code}")
            }
            val body = response.body ?: throw IllegalStateException("空响应体")
            val total = body.contentLength()
            val tmp = java.io.File(target.parentFile, target.name + ".tmp")
            body.byteStream().use { input ->
                java.io.FileOutputStream(tmp).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var read: Int
                    var done = 0L
                    while (input.read(buffer).also { read = it } >= 0) {
                        output.write(buffer, 0, read)
                        done += read
                        onProgress(done, if (total > 0) total else done)
                    }
                }
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                throw IllegalStateException("词库文件改名失败")
            }
        }
    }

    companion object {
        const val DEFAULT_BASE = "http://10.0.2.2:8080"
        private const val RETRY_HEADER = "X-Tech-Retry"

        @Volatile private var instance: ApiClient? = null

        fun get(store: SessionStore): ApiClient =
            instance ?: synchronized(this) {
                instance ?: ApiClient(store).also { instance = it }
            }
    }
}

sealed interface AuthEvent {
    data object Idle : AuthEvent
    data class LoggedIn(val user: UserDto) : AuthEvent
    data object Expired : AuthEvent
}

class NotModifiedException : Exception("youdao.db 未变化")

/** refresh_token cookie 的持久化 jar：只有 /api/v1/auth 路径会设置它。 */
private class PersistentCookieJar(private val store: SessionStore) : CookieJar {
    @Volatile private var refreshCookie: Cookie? = null
    @Volatile private var host: String = ""

    fun bindHost(urlHost: String) {
        host = urlHost
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val cookie = refreshCookie ?: return emptyList()
        return if (cookie.matches(url)) listOf(cookie) else emptyList()
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        for (cookie in cookies) {
            if (cookie.name == AuthServiceCookieName) {
                refreshCookie = cookie
                kotlinx.coroutines.runBlocking {
                    store.saveRefreshCookie(cookie.value, cookie.expiresAt)
                }
            }
        }
    }

    /** App 启动时从 DataStore 恢复：host 以当前 baseUrl 为准重建 cookie。 */
    suspend fun restore() {
        val saved = store.refreshCookie() ?: return
        refreshCookie = Cookie.Builder()
            .name(AuthServiceCookieName)
            .value(saved.first)
            .hostOnlyDomain(host.ifBlank { "localhost" })
            .path("/api/v1/auth")
            .expiresAt(saved.second)
            .httpOnly()
            .build()
    }

    fun clear() {
        refreshCookie = null
    }
}

private const val AuthServiceCookieName = "refresh_token"

private fun String.ensureSlash(): String =
    if (endsWith("/")) this else "$this/"
