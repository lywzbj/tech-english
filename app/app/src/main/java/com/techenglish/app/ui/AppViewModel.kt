package com.techenglish.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.techenglish.app.Graph
import com.techenglish.app.core.db.AppUserEntity
import com.techenglish.app.core.db.LocalAccounts
import com.techenglish.app.core.network.ApiClient
import com.techenglish.app.core.network.AuthResponse
import com.techenglish.app.core.network.SetupRequest
import com.techenglish.app.core.network.UserDto
import com.techenglish.app.core.sync.SyncEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.Locale

enum class SyncStatus { IDLE, RUNNING, SUCCESS, ERROR }

/**
 * 应用级状态：启动后直接进入离线主界面（默认不登录），首次进入自动从服务端
 * 拉取公开学习内容（概念树 / 试卷 / 题库 / 单词缓存）到 SQLite。
 *
 * 登录只用于同步并查看自己的历史学习数据（试卷答题记录等）；本地校验仍走
 * app_user 表（Room + BCrypt），联网后换取远端会话。
 */
class AppViewModel : ViewModel() {

    data class State(
        val booting: Boolean = true,
        val needsSetup: Boolean? = null,
        val authenticated: Boolean = false,
        val user: UserDto? = null,
        val syncing: Boolean = false,
        /** 是否显示全屏 loading 弹层（手动同步时显示，首次后台自动同步不阻挡界面）。 */
        val syncOverlay: Boolean = false,
        val syncStatus: SyncStatus = SyncStatus.IDLE,
        val syncMessage: String? = null,
        val offlineReady: Boolean = false,
        val loginBusy: Boolean = false,
        val loginError: String? = null,
        /** 当前服务端地址（同步设置页读写）。 */
        val serverUrl: String = ApiClient.DEFAULT_BASE,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    init {
        viewModelScope.launch { bootstrap() }
    }

    suspend fun bootstrap() {
        LocalAccounts.ensureFixedAccounts(Graph.db.syncDao())
        val client = Graph.apiClient
        client.bootstrap()
        // 先把主界面放出来，不因为恢复会话/首次同步的网络请求卡在启动页。
        _state.value = _state.value.copy(
            booting = false,
            serverUrl = client.baseUrl,
        )
        viewModelScope.launch {
            val me = runCatching { client.restoreSession() }.getOrNull()
            if (me != null) {
                Graph.sessionStore.saveUser(me.user)
                _state.value = _state.value.copy(
                    authenticated = true,
                    user = me.user,
                )
                checkOfflineData()
                sync(showOverlay = false)
            } else {
                checkOfflineData()
                autoSyncIfNeeded()
            }
        }
    }

    /** 首次进入（或本地还没有内容）时自动同步公开内容，无需登录。 */
    private fun autoSyncIfNeeded() {
        viewModelScope.launch {
            val dao = Graph.db.syncDao()
            val needsContent = !Graph.sessionStore.contentSynced() ||
                !Graph.sessionStore.readingSynced() ||
                dao.conceptNodeCount() == 0 ||
                dao.paperCount() == 0
            if (needsContent) {
                // 首次进入的后台拉取，不弹全屏 loading；同步页/我的页仍会显示进行中状态。
                sync(showOverlay = false)
            }
        }
    }

    fun refreshSetupStatus() {
        viewModelScope.launch {
            _state.value = _state.value.copy(
                needsSetup = runCatching { Graph.apiClient.api.setupStatus().needsSetup }
                    .getOrDefault(false),
            )
        }
    }

    /** 服务器地址变更（仅 E2E 注入使用；普通用户在「数据同步」页修改）。 */
    fun setBaseUrl(url: String) {
        if (url.isNotBlank()) {
            Graph.apiClient.setBaseUrl(url.trim())
            _state.value = _state.value.copy(serverUrl = Graph.apiClient.baseUrl)
        }
    }

    /**
     * 同步设置页保存服务器 IP/端口。地址变化会重置公开内容游标并清掉旧服务器的
     * 登录会话与本地个人作答，然后立即触发一次公开内容同步。
     */
    fun saveServerAddress(hostInput: String, portInput: String, onResult: (String?) -> Unit) {
        val cleaned = hostInput.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .trimEnd('/')
        val hostPart: String
        val embeddedPort: Int?
        if (cleaned.count { it == ':' } == 1) {
            hostPart = cleaned.substringBefore(':')
            embeddedPort = cleaned.substringAfter(':').toIntOrNull()
        } else {
            hostPart = cleaned
            embeddedPort = null
        }
        if (hostPart.isBlank() || hostPart.contains('/') || hostPart.contains(' ')) {
            onResult("请填写正确的服务器 IP 地址或主机名")
            return
        }
        val port = embeddedPort ?: portInput.trim().toIntOrNull()
        if (port == null || port !in 1..65535) {
            onResult("端口需为 1–65535 的数字")
            return
        }
        val url = "http://$hostPart:$port"
        viewModelScope.launch {
            val changed = url != Graph.apiClient.baseUrl
            Graph.apiClient.setBaseUrl(url)
            Graph.sessionStore.saveBaseUrl(url)
            if (changed) {
                // 换服务器后旧游标/旧会话都不再可靠，重新全量拉公开内容。
                Graph.sessionStore.saveContentCursor("")
                Graph.sessionStore.saveContentSynced(false)
                Graph.sessionStore.saveReadingSynced(false)
                Graph.apiClient.clearLocalSession()
                Graph.db.syncDao().wipeAttempts()
                Graph.db.syncDao().wipeReadingPersonal()
                // 换服务器后本地已缓存单词与练习备份需要重新上传到新服务端。
                Graph.db.syncDao().markAllDictionaryWordsUnsynced()
                Graph.db.syncDao().markAllPracticeProgressDirty()
                _state.value = _state.value.copy(
                    authenticated = false,
                    user = null,
                    loginBusy = false,
                    loginError = null,
                    syncStatus = SyncStatus.IDLE,
                    syncOverlay = false,
                    syncMessage = null,
                )
            }
            _state.value = _state.value.copy(serverUrl = url)
            onResult(null)
            sync()
        }
    }

    fun login(email: String, password: String, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loginBusy = true, loginError = null)
            val normalized = email.trim().lowercase(Locale.ROOT)
            val local = runCatching { Graph.db.syncDao().userByEmail(normalized) }.getOrNull()
            if (local == null || local.enabled == 0 || local.deleted != 0 ||
                !LocalAccounts.verifyPassword(password, local.passwordHash)
            ) {
                val message = "邮箱或密码不正确"
                _state.value = _state.value.copy(loginBusy = false, loginError = message)
                onResult(false, message)
                return@launch
            }

            val user = UserDto(local.id, local.email, local.displayName)
            Graph.apiClient.rememberCredentials(local.email, password)
            Graph.sessionStore.saveUser(user)
            Graph.sessionStore.saveBaseUrl(Graph.apiClient.baseUrl)
            // 重新登录从全量拉取个人历史开始，避免沿用上一次账号/会话的游标。
            Graph.sessionStore.saveSyncCursor("")
            _state.value = _state.value.copy(
                authenticated = true,
                user = user,
                loginBusy = false,
                loginError = null,
                syncStatus = SyncStatus.IDLE,
                syncOverlay = false,
                syncMessage = null,
            )
            checkOfflineData()
            onResult(true, null)
            sync()
        }
    }

    fun register(email: String, password: String, displayName: String?, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loginBusy = true, loginError = null)
            val result = runCatching {
                Graph.apiClient.api.register(
                    SetupRequest(email.trim(), password, displayName)
                )
            }
            val response = result.getOrNull()
            if (response == null) {
                val message = friendlyError(result.exceptionOrNull())
                _state.value = _state.value.copy(loginBusy = false, loginError = message)
                onResult(false, message)
                return@launch
            }
            saveLocalAccount(response, password)
            afterAuthenticated(response)
            onResult(true, null)
        }
    }

    fun setup(email: String, password: String, displayName: String?, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loginBusy = true, loginError = null)
            val result = runCatching {
                Graph.apiClient.api.setup(
                    SetupRequest(email.trim(), password, displayName)
                )
            }
            val response = result.getOrNull()
            if (response == null) {
                val message = friendlyError(result.exceptionOrNull())
                _state.value = _state.value.copy(loginBusy = false, loginError = message)
                onResult(false, message)
                return@launch
            }
            saveLocalAccount(response, password)
            afterAuthenticated(response)
            onResult(true, null)
        }
    }

    private suspend fun saveLocalAccount(response: AuthResponse, password: String) {
        Graph.db.syncDao().upsertUsers(
            listOf(
                AppUserEntity(
                    id = response.user.id,
                    email = response.user.email.lowercase(Locale.ROOT),
                    passwordHash = LocalAccounts.hashPassword(password),
                    displayName = response.user.displayName ?: response.user.email.substringBefore('@'),
                )
            )
        )
    }

    private suspend fun afterAuthenticated(response: AuthResponse) {
        Graph.apiClient.onAuthenticated(response)
        Graph.sessionStore.saveUser(response.user)
        Graph.sessionStore.saveBaseUrl(Graph.apiClient.baseUrl)
        Graph.sessionStore.saveSyncCursor("")
        _state.value = _state.value.copy(
            authenticated = true,
            user = response.user,
            loginBusy = false,
            loginError = null,
            syncStatus = SyncStatus.IDLE,
            syncOverlay = false,
        )
        sync()
    }

    /**
     * 触发同步。手动触发默认显示全屏 loading；首次进入的后台同步传 false。
     * 进行中再次点击会补上 loading，而不是毫无反应。
     */
    fun sync(showOverlay: Boolean = true) {
        if (_state.value.syncing) {
            if (showOverlay) _state.value = _state.value.copy(syncOverlay = true)
            return
        }
        viewModelScope.launch {
            _state.value = _state.value.copy(
                syncing = true,
                syncOverlay = showOverlay,
                syncStatus = SyncStatus.RUNNING,
                syncMessage = "正在连接服务器…",
            )
            val authenticated = _state.value.authenticated
            if (authenticated && !ensureRemoteSession()) {
                // 登录态同步需要远端会话；换取失败直接报错，避免只同步一半数据。
                checkOfflineData()
                _state.value = _state.value.copy(
                    syncing = false,
                    syncOverlay = false,
                    syncStatus = SyncStatus.ERROR,
                    syncMessage = "无法登录服务器，个人历史未同步；请检查网络、服务器 IP 与端口或重新登录",
                )
                return@launch
            }
            val done = Graph.syncEngine.syncNow()
            checkOfflineData()
            if (done is SyncEngine.Phase.Done && done.error == null) {
                val message = buildString {
                    append("同步成功：已同步 ${done.pulled} 项")
                    if (done.pushed > 0) append(" · 推送 ${done.pushed} 份作答")
                    if (done.wordsPushed > 0) append(" · 上传 ${done.wordsPushed} 个单词")
                    if (done.practicePushed > 0) append(" · 上传 ${done.practicePushed} 份练习备份")
                    if (done.readingNotesPushed > 0) {
                        append(" · 上传 ${done.readingNotesPushed} 条阅读笔记")
                    }
                }
                _state.value = _state.value.copy(
                    syncing = false,
                    syncOverlay = false,
                    syncStatus = SyncStatus.SUCCESS,
                    syncMessage = message,
                )
            } else {
                val raw = (done as? SyncEngine.Phase.Done)?.error
                _state.value = _state.value.copy(
                    syncing = false,
                    syncOverlay = false,
                    syncStatus = SyncStatus.ERROR,
                    syncMessage = friendlySyncError(raw),
                )
            }
        }
    }

    /** 本地校验后的离线会话：用内存凭据或 refresh cookie 换取远端 token。 */
    private suspend fun ensureRemoteSession(): Boolean {
        if (!Graph.apiClient.ensureAuthenticated()) return false
        Graph.sessionStore.savedUser()?.let { saved ->
            _state.value = _state.value.copy(user = saved)
        }
        return true
    }

    fun logout() {
        viewModelScope.launch {
            Graph.apiClient.clearPendingCredentials()
            Graph.apiClient.logout()
            Graph.db.syncDao().wipeAttempts()
            _state.value = _state.value.copy(
                authenticated = false,
                user = null,
                loginBusy = false,
                loginError = null,
                syncing = false,
                syncOverlay = false,
                syncStatus = SyncStatus.IDLE,
                syncMessage = "已退出登录；概念与试卷仍可离线使用",
            )
            checkOfflineData()
        }
    }

    private suspend fun checkOfflineData() {
        val dao = Graph.db.syncDao()
        val hasData = dao.conceptNodeCount() > 0 && dao.paperCount() > 0
        _state.value = _state.value.copy(offlineReady = hasData)
    }

    private fun friendlySyncError(raw: String?): String {
        val text = raw.orEmpty()
        return when {
            text.contains("Failed to connect", ignoreCase = true) ||
                text.contains("Connection refused", ignoreCase = true) ||
                text.contains("timeout", ignoreCase = true) ||
                text.contains("Unable to resolve host", ignoreCase = true) ||
                text.contains("No route to host", ignoreCase = true) ||
                text.contains("Network is unreachable", ignoreCase = true) ->
                "同步失败：无法连接服务器（网络不通或 IP / 端口错误），本次改动已回滚，请在「数据同步」中检查设置"
            text.contains("401") ->
                "同步失败：登录会话已失效，请重新登录后再同步个人历史"
            else -> "同步失败：${text.ifBlank { "未知错误" }}（本地数据已回滚）"
        }
    }

    private fun friendlyError(t: Throwable?): String = when {
        t == null -> "未知错误"
        t.message?.contains("Failed to connect", ignoreCase = true) == true ->
            "无法连接服务器，请检查地址与网络"
        else -> t.message ?: "请求失败"
    }
}
