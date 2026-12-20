package com.techenglish.app.feature.exams

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.techenglish.app.Graph
import com.techenglish.app.core.db.AttemptEntity
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.Eyebrow
import com.techenglish.app.core.ui.PillTone
import com.techenglish.app.core.ui.TechCard
import com.techenglish.app.core.ui.TechPill
import com.techenglish.app.feature.auth.PrimaryButton
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 试卷详情：开始做题 + 个人答题历史（登录后可见，点击回看当时作答与解析）。
 */
@Composable
fun ExamDetailScreen(
    vm: ExamsViewModel,
    paperId: Long,
    authenticated: Boolean,
    onLogin: () -> Unit,
    onBack: () -> Unit,
) {
    val state by vm.state.collectAsState()
    val attempts by remember(paperId) {
        Graph.db.syncDao().submittedAttemptsForPaper(paperId)
    }.collectAsState(initial = emptyList())
    BackHandler(onBack = onBack)

    Column(
        Modifier
            .fillMaxSize()
            .background(Tech.colors.bg)
            .statusBarsPadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "‹ 试卷",
                color = Tech.colors.green,
                style = TechTypography.body,
                modifier = Modifier.clickable { onBack() },
            )
            Spacer(Modifier.weight(1f))
            Text("试卷详情", style = TechTypography.body, color = Tech.colors.ink)
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val paper = state.detailPaper
            if (paper == null) {
                Text("加载中…", style = TechTypography.body, color = Tech.colors.muted)
            } else {
                TechCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp)) {
                        Eyebrow("EXAM PAPER · 试卷")
                        Spacer(Modifier.height(6.dp))
                        Text(
                            paper.name,
                            style = TechTypography.pageTitle.copy(fontSize = 26.sp, lineHeight = 34.sp),
                            color = Tech.colors.ink,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TechPill(tagLabel(paper.tag), tone = PillTone.BLUE)
                            TechPill("${state.detailQuestionCount} 题", tone = PillTone.PLAIN)
                            TechPill("总分 ${trimDouble(paper.totalScore)}", tone = PillTone.GREEN)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "限时 ${paper.durationMinutes} 分钟 · 判分在本机完成",
                            style = TechTypography.mono.copy(fontSize = 11.sp),
                            color = Tech.colors.muted,
                        )
                        Spacer(Modifier.height(16.dp))
                        PrimaryButton(
                            text = "开始做题",
                            enabled = state.detailQuestionCount > 0,
                        ) {
                            vm.startPractice(paperId)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "登录后可将本机成绩同步到账号历史；未登录成绩仅保存在本机。",
                            style = TechTypography.mono.copy(fontSize = 10.sp),
                            color = Tech.colors.faint,
                        )
                    }
                }
            }

            TechCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Eyebrow("HISTORY · 答题记录")
                    if (!authenticated) {
                        Text(
                            "登录后查看自己的历史答题记录与快照。",
                            style = TechTypography.body,
                            color = Tech.colors.inkSoft,
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .background(Tech.colors.greenSoft, TechShapes.sm)
                                .clickable { onLogin() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("去登录", color = Tech.colors.green)
                        }
                    } else if (attempts.isEmpty()) {
                        Text(
                            "还没有答题记录",
                            style = TechTypography.body,
                            color = Tech.colors.muted,
                        )
                    } else {
                        attempts.forEach { attempt ->
                            AttemptRow(attempt = attempt, onClick = { vm.reviewAttempt(attempt.id) })
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun AttemptRow(attempt: AttemptEntity, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Tech.colors.surface2, TechShapes.sm)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                formatAttemptTime(attempt.startedAt),
                style = TechTypography.mono.copy(fontSize = 12.sp),
                color = Tech.colors.ink,
                modifier = Modifier.weight(1f),
            )
            if (attempt.overtime == 1) {
                TechPill("超时", tone = PillTone.AMBER)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${trimDouble(attempt.score ?: 0.0)} / ${trimDouble(attempt.totalScore)} 分",
                style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold),
                color = Tech.colors.green,
                modifier = Modifier.weight(1f),
            )
            Text(
                "用时 ${formatAttemptElapsed(attempt.elapsedSeconds ?: 0)}",
                style = TechTypography.mono.copy(fontSize = 11.sp),
                color = Tech.colors.muted,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "查看答题快照 ›",
            style = TechTypography.eyebrow,
            color = Tech.colors.green,
        )
    }
}

private val attemptTimeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault())

private fun formatAttemptTime(raw: String): String =
    runCatching { attemptTimeFormatter.format(Instant.parse(raw)) }.getOrElse {
        raw.take(16).replace('T', ' ')
    }

private fun formatAttemptElapsed(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return if (m > 0) "${m} 分 ${s} 秒" else "${s} 秒"
}
