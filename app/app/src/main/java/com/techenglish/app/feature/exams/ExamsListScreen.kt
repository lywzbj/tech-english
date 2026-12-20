package com.techenglish.app.feature.exams

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.techenglish.app.core.db.PaperWithStats
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.Eyebrow
import com.techenglish.app.core.ui.TechCard
import com.techenglish.app.core.ui.TechEmpty
import com.techenglish.app.core.ui.TechPill
import com.techenglish.app.core.ui.PillTone

/** 试卷 Tab：列表 → 详情 → 做题 → 成绩。 */
@Composable
fun ExamsRoute(
    authenticated: Boolean = false,
    onLogin: () -> Unit = {},
    onOpenSync: () -> Unit = {},
) {
    val vm: ExamsViewModel = viewModel()
    val papers by vm.papers.collectAsState()
    val state by vm.state.collectAsState()

    when {
        state.result != null -> {
            val result = state.result!!
            ExamResultScreen(
                result = result,
                onClose = { vm.closeResult() },
                onRetry = { vm.restartSitting(result.paperId, result.mode) },
            )
        }
        state.session != null -> {
            ExamPracticeScreen(
                vm = vm,
                authenticated = authenticated,
                onLogin = onLogin,
            )
        }
        state.detailPaperId != null -> {
            ExamDetailScreen(
                vm = vm,
                paperId = state.detailPaperId!!,
                authenticated = authenticated,
                onLogin = onLogin,
                onBack = { vm.closeDetail() },
            )
        }
        else -> {
            if (papers.isEmpty()) {
                Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    Spacer(Modifier.height(30.dp))
                    TechEmpty(
                        "试卷还没有同步到本地",
                        hint = "首次进入会自动从服务器同步概念知识与试卷；若失败，请检查服务器 IP 与端口",
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Spacer(Modifier.height(14.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .height(48.dp)
                            .background(Tech.colors.greenSolid, TechShapes.sm)
                            .clickable { onOpenSync() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("去同步设置", color = androidx.compose.ui.graphics.Color.White)
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Eyebrow("LEARN · 试卷专练")
                            Text("试卷", style = TechTypography.pageTitle, color = Tech.colors.ink)
                        }
                        TechPill("${papers.size} 份")
                    }
                    LazyColumn(
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 20.dp, end = 20.dp, bottom = 30.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(papers, key = { it.id }) { paper ->
                            PaperRow(
                                paper = paper,
                                onClick = { vm.openDetail(paper.id) },
                                onStart = { mode -> vm.startSitting(paper.id, mode) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaperRow(paper: PaperWithStats, onClick: () -> Unit, onStart: (String) -> Unit) {
    TechCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .clickable { onClick() }
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    paper.name,
                    style = TechTypography.body.copy(
                        fontFamily = TechTypography.fontReading,
                        fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    ),
                    color = Tech.colors.ink,
                    modifier = Modifier.weight(1f),
                )
                TechPill(tagLabel(paper.tag), tone = PillTone.BLUE)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Meta("${paper.questionCount} 题")
                Meta("总分 ${trimDouble(paper.totalScore)}")
                Meta("${paper.durationMinutes} 分钟")
                if (paper.attemptCount > 0) {
                    Meta("做过 ${paper.attemptCount} 次")
                    paper.bestScore?.let { Meta("最佳 ${trimDouble(it)}") }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PaperActionButton(
                    text = "练习",
                    filled = false,
                    enabled = paper.questionCount > 0,
                    modifier = Modifier.weight(1f),
                ) { onStart(EXAM_MODE_PRACTICE) }
                PaperActionButton(
                    text = "考试",
                    filled = true,
                    enabled = paper.questionCount > 0,
                    modifier = Modifier.weight(1f),
                ) { onStart(EXAM_MODE_EXAM) }
            }
        }
    }
}

@Composable
private fun PaperActionButton(
    text: String,
    filled: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(40.dp)
            .background(
                when {
                    !enabled -> Tech.colors.surface3
                    filled -> Tech.colors.greenSolid
                    else -> Tech.colors.greenSoft
                },
                TechShapes.sm,
            )
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = TechTypography.body.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            color = when {
                !enabled -> Tech.colors.muted
                filled -> Color.White
                else -> Tech.colors.green
            },
        )
    }
}

@Composable
private fun Meta(text: String) {
    Text(
        text,
        style = TechTypography.mono.copy(fontSize = 11.sp),
        color = Tech.colors.muted,
    )
}

internal fun tagLabel(tag: String): String = when (tag) {
    "REAL_EXAM" -> "真题"
    "MOCK" -> "模拟"
    "UNIT" -> "单元"
    "STAGE" -> "阶段"
    "DAILY" -> "每日"
    else -> tag
}

internal fun trimDouble(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()
