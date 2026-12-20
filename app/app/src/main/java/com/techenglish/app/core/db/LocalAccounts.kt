package com.techenglish.app.core.db

import org.mindrot.jbcrypt.BCrypt

/**
 * 从后端 app_user 迁移过来的本地登录账号。
 * 登录时 App 直接查 Room（app.db）里的 app_user 表并用 BCrypt 校验密码；
 * 离线也能完成登录，联网后再用同一份凭据换远端会话做同步。
 */
object LocalAccounts {
    /** 内置账号固定 id，与服务端 app_user.id（luoyu@163.com = 1）保持一致。 */
    const val FIXED_USER_ID = 1L

    private const val LUOYU_PASSWORD_HASH =
        "\$2a\$10\$QoV8dzna5q3wTKeyKjrQDe7gIIHAQ3xDhVJpWc4nk4mazuR8UloCW"

    private val FIXED_USERS = listOf(
        AppUserEntity(
            id = FIXED_USER_ID,
            email = "luoyu@163.com",
            passwordHash = LUOYU_PASSWORD_HASH,
            displayName = "Tom",
        ),
    )

    /**
     * 每次启动都确保内置账号存在且字段固定（尤其是 id=1）：
     * 旧安装可能残留其他本地账号、同邮箱不同 id 的行或已删除行，
     * 先清理冲突再写入，避免表非空时跳过种子导致无法登录。
     */
    suspend fun ensureFixedAccounts(dao: SyncDao) {
        for (fixed in FIXED_USERS) {
            val byId = dao.userById(fixed.id)
            if (byId != null && !byId.email.equals(fixed.email, ignoreCase = true)) {
                dao.deleteUserById(fixed.id)
            }
            val byEmail = dao.userByEmailAny(fixed.email)
            if (byEmail != null && byEmail.id != fixed.id) {
                dao.deleteUserById(byEmail.id)
            }
        }
        dao.upsertUsers(FIXED_USERS)
    }

    fun verifyPassword(password: String, hash: String): Boolean =
        runCatching { BCrypt.checkpw(password, hash) }.getOrDefault(false)

    fun hashPassword(password: String): String =
        BCrypt.hashpw(password, BCrypt.gensalt())
}
