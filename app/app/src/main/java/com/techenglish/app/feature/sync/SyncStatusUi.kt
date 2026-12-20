package com.techenglish.app.feature.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.techenglish.app.core.sync.SyncEngine
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.TechCard

/** 同步阶段文案（同步弹层与同步设置页共用）。 */
fun syncPhaseLabel(phase: SyncEngine.Phase): String? = when (phase) {
    SyncEngine.Phase.Idle -> null
    is SyncEngine.Phase.Pulling ->
        if (phase.full) "正在拉取概念、试卷与阅读文章…" else "正在更新概念、试卷与阅读文章…"
    SyncEngine.Phase.PushingWords -> "正在上传本地查词记录…"
    SyncEngine.Phase.PushingReading -> "正在上传阅读笔记与进度…"
    SyncEngine.Phase.Pushing -> "正在推送本机答题记录…"
    SyncEngine.Phase.PushingPractice -> "正在上传练习备份…"
    SyncEngine.Phase.Saving -> "正在写入本地数据库…"
    is SyncEngine.Phase.Done -> phase.error?.let { "同步失败：$it" } ?: "同步完成"
}

/** 手动同步时的全屏 loading 弹层：同步结束（成功或失败）后自动消失。 */
@Composable
fun SyncLoadingDialog(visible: Boolean, phase: SyncEngine.Phase, fallback: String?) {
    if (!visible) return
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        TechCard(Modifier.fillMaxWidth()) {
            Column(
                Modifier.padding(horizontal = 24.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CircularProgressIndicator(
                    color = Tech.colors.green,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(42.dp),
                )
                Text(
                    "正在同步数据",
                    style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold),
                    color = Tech.colors.ink,
                )
                Text(
                    syncPhaseLabel(phase) ?: fallback?.ifBlank { null } ?: "正在连接服务器…",
                    style = TechTypography.body,
                    color = Tech.colors.muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
