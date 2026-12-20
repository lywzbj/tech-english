package com.techenglish.app.feature.sync

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.techenglish.app.Graph
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.Eyebrow
import com.techenglish.app.core.ui.PillTone
import com.techenglish.app.core.ui.TechCard
import com.techenglish.app.core.ui.TechPill
import com.techenglish.app.feature.auth.FieldLabel
import com.techenglish.app.feature.auth.PrimaryButton
import com.techenglish.app.feature.auth.TechTextField
import com.techenglish.app.ui.AppViewModel
import com.techenglish.app.ui.SyncStatus

/**
 * 数据同步页：配置服务端 IP + 端口，查看本地内容数量与同步状态，手动触发同步。
 * 首次进入 App 会自动同步公开内容（概念知识、试卷、单词缓存）；登录后额外同步个人答题记录。
 */
@Composable
fun SyncSettingsScreen(app: AppViewModel, onBack: () -> Unit) {
    val state by app.state.collectAsState()
    val phase by Graph.syncEngine.phase.collectAsState()
    val concepts by remember { Graph.db.syncDao().conceptNodes() }
        .collectAsState(initial = emptyList())
    val papers by remember { Graph.db.syncDao().papersWithStats() }
        .collectAsState(initial = emptyList())
    val cachedWords by remember { Graph.db.syncDao().dictionaryWordCount() }
        .collectAsState(initial = 0)
    val readingArticles by remember { Graph.db.syncDao().readingArticleCount() }
        .collectAsState(initial = 0)
    val readingNotes by remember { Graph.db.syncDao().readingNoteCount() }
        .collectAsState(initial = 0)

    val initial = remember { splitServer(state.serverUrl) }
    var host by remember { mutableStateOf(initial.first) }
    var port by remember { mutableStateOf(initial.second) }
    var formError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.serverUrl) {
        val parsed = splitServer(state.serverUrl)
        host = parsed.first
        port = parsed.second
    }
    BackHandler(onBack = onBack)

    Column(Modifier.fillMaxSize().background(Tech.colors.bg).statusBarsPadding()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "‹ 我的",
                color = Tech.colors.green,
                style = TechTypography.body,
                modifier = Modifier.clickable { onBack() },
            )
            Spacer(Modifier.weight(1f))
            Text(
                "数据同步",
                style = TechTypography.body,
                color = Tech.colors.ink,
            )
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TechCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Eyebrow("SERVER · 服务器")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "服务端地址",
                        style = TechTypography.pageTitle.copy(fontSize = 24.sp),
                        color = Tech.colors.ink,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "首次进入 App 会自动从服务器拉取概念知识、试卷与阅读文章；查词直接请求有道在线词典，并缓存到本地后与服务端同步。这里可修改服务端的 IP 地址和端口。",
                        style = TechTypography.body,
                        color = Tech.colors.muted,
                    )
                    FieldLabel("服务器 IP 地址 / 主机名")
                    TechTextField(
                        value = host,
                        onValueChange = { host = it; formError = null },
                        placeholder = "10.0.2.2",
                    )
                    FieldLabel("端口")
                    TechTextField(
                        value = port,
                        onValueChange = { port = it; formError = null },
                        placeholder = "8080",
                        keyboardType = KeyboardType.Number,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "保存后地址：http://${host.trim().ifBlank { "…" }}:${port.trim().ifBlank { "…" }}",
                        style = TechTypography.mono.copy(fontSize = 11.sp),
                        color = Tech.colors.faint,
                    )
                    if (formError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(formError!!, color = Tech.colors.rose, style = TechTypography.body)
                    }
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton(
                        text = if (state.syncing) "同步中…" else "保存并同步",
                        enabled = host.isNotBlank() && port.isNotBlank(),
                        busy = state.syncing,
                    ) {
                        app.saveServerAddress(host, port) { error ->
                            formError = error
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "修改服务器地址会退出当前账号并清空本机个人答题缓存，再重新拉取内容。",
                        style = TechTypography.mono.copy(fontSize = 10.sp),
                        color = Tech.colors.faint,
                    )
                }
            }

            TechCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Eyebrow("SYNC · 同步状态")
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "本地内容",
                            style = TechTypography.body,
                            color = Tech.colors.ink,
                            modifier = Modifier.weight(1f),
                        )
                        if (state.offlineReady) {
                            TechPill("离线数据就绪")
                        } else {
                            TechPill("等待同步", tone = PillTone.AMBER)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${concepts.size} 个概念节点 · ${papers.size} 份试卷 · " +
                            "${papers.sumOf { it.questionCount }} 道题目 · ${readingArticles} 篇阅读 · " +
                            "${readingNotes} 条阅读笔记 · ${cachedWords} 个已缓存单词",
                        style = TechTypography.body,
                        color = Tech.colors.inkSoft,
                    )
                    Spacer(Modifier.height(10.dp))
                    val statusText = when {
                        state.syncing -> syncPhaseLabel(phase)
                            ?: state.syncMessage
                            ?: "正在连接服务器…"
                        !state.syncMessage.isNullOrBlank() -> state.syncMessage!!
                        else -> "尚未同步"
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
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (state.authenticated) {
                            "已登录 ${state.user?.email.orEmpty()}：答题记录、阅读笔记与阅读进度会同步到账号。"
                        } else {
                            "未登录：只同步公开内容；登录后可同步并查看自己的历史答题记录与阅读笔记。"
                        },
                        style = TechTypography.body,
                        color = Tech.colors.muted,
                    )
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton(
                        text = if (state.syncing) "同步中…" else "立即同步",
                        enabled = !state.syncing,
                        busy = state.syncing,
                    ) {
                        app.sync()
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun splitServer(url: String): Pair<String, String> {
    val noScheme = url.trim()
        .removePrefix("http://")
        .removePrefix("https://")
        .trimEnd('/')
    val idx = noScheme.lastIndexOf(':')
    return if (idx > 0) {
        noScheme.substring(0, idx) to noScheme.substring(idx + 1)
    } else {
        noScheme to "8080"
    }
}
