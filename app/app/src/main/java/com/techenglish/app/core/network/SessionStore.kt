package com.techenglish.app.core.network

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.sessionDataStore by preferencesDataStore(name = "session")

/**
 * 会话持久化：refresh cookie、服务器地址、当前用户信息、主题选择、同步游标。
 * accessToken 特意不落盘（与前端 http.ts 同策略：token 只在内存）。
 */
class SessionStore(private val context: Context) {

    private val refreshKey = stringPreferencesKey("refresh_cookie")
    private val refreshExpiresKey = longPreferencesKey("refresh_expires")
    private val baseKey = stringPreferencesKey("base_url")
    private val userIdKey = longPreferencesKey("user_id")
    private val userEmailKey = stringPreferencesKey("user_email")
    private val userNameKey = stringPreferencesKey("user_name")
    private val themeKey = stringPreferencesKey("theme_mode")
    private val syncCursorKey = stringPreferencesKey("sync_cursor")
    private val contentCursorKey = stringPreferencesKey("content_cursor")
    private val contentSyncedKey = booleanPreferencesKey("content_synced")
    private val readingSyncedKey = booleanPreferencesKey("reading_synced")
    private val youdaoVersionKey = stringPreferencesKey("youdao_version")

    suspend fun saveRefreshCookie(value: String, expiresAtMillis: Long) {
        context.sessionDataStore.edit {
            it[refreshKey] = value
            it[refreshExpiresKey] = expiresAtMillis
        }
    }

    suspend fun hasRefreshCookie(): Boolean {
        val expires = context.sessionDataStore.data.map { it[refreshExpiresKey] ?: 0L }.first()
        return expires > System.currentTimeMillis()
    }

    suspend fun refreshCookie(): Pair<String, Long>? {
        val prefs = context.sessionDataStore.data.first()
        val value = prefs[refreshKey] ?: return null
        val expires = prefs[refreshExpiresKey] ?: 0L
        return if (expires > System.currentTimeMillis()) value to expires else null
    }

    suspend fun clearSession() {
        context.sessionDataStore.edit {
            it.remove(refreshKey)
            it.remove(refreshExpiresKey)
            it.remove(userIdKey)
            it.remove(userEmailKey)
            it.remove(userNameKey)
        }
    }

    suspend fun saveUser(user: UserDto) {
        context.sessionDataStore.edit {
            it[userIdKey] = user.id
            it[userEmailKey] = user.email
            it[userNameKey] = user.displayName ?: ""
        }
    }

    suspend fun savedUser(): UserDto? {
        val prefs = context.sessionDataStore.data.first()
        val id = prefs[userIdKey] ?: return null
        return UserDto(id, prefs[userEmailKey] ?: "", prefs[userNameKey]?.ifBlank { null })
    }

    suspend fun baseUrl(): String? =
        context.sessionDataStore.data.map { it[baseKey] }.first()

    suspend fun saveBaseUrl(url: String) {
        context.sessionDataStore.edit { it[baseKey] = url }
    }

    suspend fun themeMode(): String? =
        context.sessionDataStore.data.map { it[themeKey] }.first()

    suspend fun saveThemeMode(mode: String) {
        context.sessionDataStore.edit { it[themeKey] = mode }
    }

    /** 上次增量同步游标（服务端 serverTime ISO 字符串）。 */
    suspend fun syncCursor(): String? =
        context.sessionDataStore.data.map { it[syncCursorKey] }.first()

    suspend fun saveSyncCursor(cursor: String) {
        context.sessionDataStore.edit { it[syncCursorKey] = cursor }
    }

    /** 公开内容（概念树/试卷/题库）的增量游标，与个人历史游标互不影响。 */
    suspend fun contentCursor(): String? =
        context.sessionDataStore.data.map { it[contentCursorKey] }.first()

    suspend fun saveContentCursor(cursor: String) {
        context.sessionDataStore.edit { it[contentCursorKey] = cursor }
    }

    /** 是否完成过至少一次公开内容同步（判断首次进入 App）。 */
    suspend fun contentSynced(): Boolean =
        context.sessionDataStore.data.map { it[contentSyncedKey] ?: false }.first()

    suspend fun saveContentSynced(synced: Boolean) {
        context.sessionDataStore.edit { it[contentSyncedKey] = synced }
    }

    /**
     * 阅读实验室数据是否已做过一次全量基线同步。阅读同步是后加入的功能，
     * 旧安装的内容/个人游标已推进到历史文章与阅读数据之后，必须强制全量补一次。
     */
    suspend fun readingSynced(): Boolean =
        context.sessionDataStore.data.map { it[readingSyncedKey] ?: false }.first()

    suspend fun saveReadingSynced(synced: Boolean) {
        context.sessionDataStore.edit { it[readingSyncedKey] = synced }
    }

    suspend fun youdaoVersion(): String? =
        context.sessionDataStore.data.map { it[youdaoVersionKey] }.first()

    suspend fun saveYoudaoVersion(version: String) {
        context.sessionDataStore.edit { it[youdaoVersionKey] = version }
    }
}
