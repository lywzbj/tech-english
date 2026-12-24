package com.techenglish.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.techenglish.app.Graph
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.Eyebrow
import com.techenglish.app.core.ui.PillTone
import com.techenglish.app.core.ui.TechCard
import com.techenglish.app.core.ui.TechPill
import com.techenglish.app.feature.auth.LoginScreen
import com.techenglish.app.feature.concepts.ConceptsRoute
import com.techenglish.app.feature.dictionary.DictionarySearchRoute
import com.techenglish.app.feature.exams.ExamsRoute
import com.techenglish.app.feature.reading.ReadingRoute
import com.techenglish.app.feature.sync.SyncLoadingDialog
import com.techenglish.app.feature.sync.SyncSettingsScreen
import com.techenglish.app.feature.vocabulary.VocabularyRoute

/**
 * 主壳：默认不登录直接进入底部四 Tab（概念 / 查词 / 试卷 / 我的）。
 * 概念知识与试卷在首次进入时自动从服务端拉取到本地 SQLite；
 * 登录只用于同步并查看自己的历史学习数据，登录页/同步设置页以子页面形式按需打开。
 */
@Composable
fun TechEnglishApp(
    e2eEmail: String? = null,
    e2ePassword: String? = null,
    e2eBaseUrl: String? = null,
) {
    val app: AppViewModel = viewModel()
    val state by app.state.collectAsState()
    val syncPhase by Graph.syncEngine.phase.collectAsState()

    // E2E 注入：一次性的登录驱动（LaunchedEffect 恰好执行一次）。
    LaunchedEffect(e2eEmail, e2ePassword, e2eBaseUrl) {
        if (e2eEmail != null && e2ePassword != null) {
            e2eBaseUrl?.let { app.setBaseUrl(it) }
            app.login(e2eEmail, e2ePassword) { _, _ -> }
        }
    }

    if (state.booting) {
        Box(Modifier.fillMaxSize().background(Tech.colors.bg), contentAlignment = Alignment.Center) {
            Text("Tech English", style = TechTypography.pageTitle, color = Tech.colors.green)
        }
        return
    }

    Box(Modifier.fillMaxSize()) {
        Shell(app)
        SyncLoadingDialog(
            visible = state.syncing && state.syncOverlay,
            phase = syncPhase,
            fallback = state.syncMessage,
        )
    }
}

private enum class Overlay { NONE, LOGIN, SYNC }

@Composable
private fun Shell(app: AppViewModel) {
    val state by app.state.collectAsState()
    var tab by remember { mutableStateOf(Tab.CONCEPTS) }
    var overlay by remember { mutableStateOf(Overlay.NONE) }

    when (overlay) {
        Overlay.LOGIN -> {
            LaunchedEffect(Unit) { app.refreshSetupStatus() }
            LoginScreen(
                needsSetup = state.needsSetup,
                onLogin = { email, password ->
                    app.login(email, password) { ok, _ -> if (ok) overlay = Overlay.NONE }
                },
                onRegister = { email, password, name ->
                    app.register(email, password, name) { ok, _ -> if (ok) overlay = Overlay.NONE }
                },
                onSetup = { email, password, name ->
                    app.setup(email, password, name) { ok, _ -> if (ok) overlay = Overlay.NONE }
                },
                error = state.loginError,
                busy = state.loginBusy,
                onBack = { overlay = Overlay.NONE },
            )
            return
        }
        Overlay.SYNC -> {
            SyncSettingsScreen(app = app, onBack = { overlay = Overlay.NONE })
            return
        }
        Overlay.NONE -> Unit
    }

    Column(Modifier.fillMaxSize().background(Tech.colors.bg)) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                Tab.CONCEPTS -> ConceptsRoute(
                    authenticated = state.authenticated,
                    onLogin = { overlay = Overlay.LOGIN },
                    onOpenSync = { overlay = Overlay.SYNC },
                )
                Tab.READING -> ReadingRoute(
                    authenticated = state.authenticated,
                    onLogin = { overlay = Overlay.LOGIN },
                    onOpenSync = { overlay = Overlay.SYNC },
                )
                Tab.DICTIONARY -> DictionarySearchRoute(
                    authenticated = state.authenticated,
                    onLogin = { overlay = Overlay.LOGIN },
                )
                Tab.EXAMS -> ExamsRoute(
                    authenticated = state.authenticated,
                    onLogin = { overlay = Overlay.LOGIN },
                    onOpenSync = { overlay = Overlay.SYNC },
                )
                Tab.VOCABULARY -> VocabularyRoute(
                    authenticated = state.authenticated,
                    userId = state.user?.id,
                    onLogin = { overlay = Overlay.LOGIN },
                )
                Tab.ME -> MeRoute(
                    app = app,
                    onLogin = { overlay = Overlay.LOGIN },
                    onOpenSync = { overlay = Overlay.SYNC },
                )
            }
        }
        BottomBar(tab) { tab = it }
    }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    CONCEPTS("概念", Icons.Filled.MenuBook),
    READING("阅读", Icons.Filled.AutoStories),
    DICTIONARY("查词", Icons.Filled.Search),
    EXAMS("试卷", Icons.Filled.Quiz),
    VOCABULARY("生词", Icons.Filled.Bookmarks),
    ME("我的", Icons.Filled.Settings),
}

@Composable
private fun BottomBar(current: Tab, onPick: (Tab) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Tech.colors.surface)
            .padding(vertical = 8.dp),
    ) {
        Tab.entries.forEach { tab ->
            val active = tab == current
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .clickable { onPick(tab) }
                    .padding(vertical = 6.dp),
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = tab.label,
                    tint = if (active) Tech.colors.green else Tech.colors.faint,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    tab.label,
                    style = TechTypography.eyebrow.copy(fontSize = 10.sp),
                    color = if (active) Tech.colors.green else Tech.colors.faint,
                )
            }
        }
    }
}

/** 「我的」：按需登录 + 同步设置入口 + 账号信息。 */
@Composable
private fun MeRoute(app: AppViewModel, onLogin: () -> Unit, onOpenSync: () -> Unit) {
    val state by app.state.collectAsState()
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TechCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Eyebrow("ACCOUNT · 账号")
                Spacer(Modifier.height(6.dp))
                if (state.authenticated) {
                    Text(
                        state.user?.displayName ?: state.user?.email ?: "",
                        style = TechTypography.pageTitle.copy(fontSize = 24.sp),
                        color = Tech.colors.ink,
                    )
                    Text(state.user?.email.orEmpty(), style = TechTypography.body, color = Tech.colors.muted)
                    Spacer(Modifier.height(8.dp))
                    if (state.offlineReady) TechPill("离线数据就绪")
                    else TechPill("离线数据未就绪", tone = PillTone.AMBER)
                } else {
                    Text(
                        "未登录",
                        style = TechTypography.pageTitle.copy(fontSize = 24.sp),
                        color = Tech.colors.ink,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "概念知识与试卷无需登录即可使用；登录只用于同步并查看自己的答题记录与快照。",
                        style = TechTypography.body,
                        color = Tech.colors.muted,
                    )
                    Spacer(Modifier.height(14.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .background(Tech.colors.greenSolid, TechShapes.sm)
                            .clickable { onLogin() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("登录 / 注册", color = Color.White)
                    }
                }
            }
        }

        TechCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Eyebrow("SYNC · 数据同步")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("服务器地址", style = TechTypography.body, color = Tech.colors.muted)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            state.serverUrl,
                            style = TechTypography.mono.copy(fontSize = 12.sp),
                            color = Tech.colors.inkSoft,
                        )
                    }
                    if (state.offlineReady) TechPill("已就绪") else TechPill("待同步", tone = PillTone.AMBER)
                }
                val statusText = when {
                    state.syncing -> state.syncMessage ?: "正在同步…"
                    !state.syncMessage.isNullOrBlank() -> state.syncMessage!!
                    else -> "首次进入会自动同步概念知识与试卷"
                }
                val statusBg = when (state.syncStatus) {
                    SyncStatus.SUCCESS -> Tech.colors.greenSoft
                    SyncStatus.ERROR -> Tech.colors.roseSoft
                    SyncStatus.RUNNING -> Tech.colors.greenSoft
                    SyncStatus.IDLE -> Tech.colors.surface2
                }
                val statusFg = when (state.syncStatus) {
                    SyncStatus.ERROR -> Tech.colors.rose
                    SyncStatus.SUCCESS -> Tech.colors.green
                    else -> Tech.colors.inkSoft
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(statusBg, TechShapes.sm)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.syncing) {
                        CircularProgressIndicator(
                            color = Tech.colors.green,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        statusText,
                        style = TechTypography.body,
                        color = statusFg,
                        modifier = Modifier.weight(1f),
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(Tech.colors.greenSolid, TechShapes.sm)
                        .clickable { app.sync() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (state.syncing) "同步中…" else "立即同步", color = Color.White)
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(Tech.colors.greenSoft, TechShapes.sm)
                        .clickable { onOpenSync() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("服务器与同步设置（IP / 端口）›", color = Tech.colors.green)
                }
            }
        }

        if (state.authenticated) {
            TechCard(Modifier.fillMaxWidth()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clickable { app.logout() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("退出登录", color = Tech.colors.rose)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}
