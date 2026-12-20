package com.techenglish.app

import android.app.Application
import com.techenglish.app.core.db.AppDatabase
import com.techenglish.app.core.network.ApiClient
import com.techenglish.app.core.network.SessionStore
import com.techenglish.app.core.sync.SyncEngine

/** 全局单例持有者：网络栈 / Room / 同步引擎。 */
object Graph {
    lateinit var app: Application
        private set
    lateinit var sessionStore: SessionStore
        private set
    lateinit var apiClient: ApiClient
        private set
    lateinit var db: AppDatabase
        private set
    lateinit var syncEngine: SyncEngine
        private set

    fun init(application: Application) {
        app = application
        sessionStore = SessionStore(application)
        apiClient = ApiClient.get(sessionStore)
        db = SyncEngine.database(application)
        syncEngine = SyncEngine(apiClient, sessionStore, db)
    }
}
