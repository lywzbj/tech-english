package com.techenglish.app.feature.concepts

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.techenglish.app.core.network.ConceptExerciseQuestion
import com.techenglish.app.core.network.ConceptExerciseSetDetail
import com.techenglish.app.core.network.ConceptExerciseSetSummary
import com.techenglish.app.core.network.ConceptResultItem
import com.techenglish.app.core.network.ConceptSubmitResponse
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.Eyebrow
import com.techenglish.app.core.ui.PillTone
import com.techenglish.app.core.ui.TechCard
import com.techenglish.app.core.ui.TechEmpty
import com.techenglish.app.core.ui.TechPill

/** 概念随堂速练全屏页面：设置 → 生成 → 作答 → 结果。 */
@Composable
fun ConceptPracticeScreen(vm: ConceptPracticeViewModel, state: ConceptPracticeState) {
    when (state) {
        ConceptPracticeState.Closed -> Unit
        is ConceptPracticeState.Setup -> PracticeSetupScreen(vm, state)
        is ConceptPracticeState.Generating -> PracticeGeneratingScreen(vm, state)
        is ConceptPracticeState.Answering -> PracticeAnsweringScreen(vm, state)
        is ConceptPracticeState.Result -> PracticeResultScreen(vm, state)
    }
}

@Composable
private fun PracticeTopBar(
    title: String,
    backLabel: String,
    onBack: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            backLabel,
            color = Tech.colors.green,
            style = TechTypography.body,
            modifier = Modifier.clickable { onBack() },
        )
        Spacer(Modifier.weight(1f))
        Text(
            title,
            style = TechTypography.eyebrow,
            color = Tech.colors.muted,
        )
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

@Composable
private fun PrimaryAction(
    text: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(
                if (enabled) Tech.colors.greenSolid else Tech.colors.surface3,
                TechShapes.sm,
            )
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (enabled) Color.White else Tech.colors.faint,
            style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold),
        )
    }
}

@Composable
private fun SecondaryAction(
    text: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(Tech.colors.greenSoft, TechShapes.sm)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (enabled) Tech.colors.green else Tech.colors.faint,
            style = TechTypography.body,
        )
    }
}

@Composable
private fun ErrorBanner(message: String, modifier: Modifier = Modifier) {
    TechCard(modifier = modifier.fillMaxWidth(), background = Tech.colors.roseSoft) {
        Text(
            message,
            style = TechTypography.body,
            color = Tech.colors.rose,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun PracticeSetupScreen(
    vm: ConceptPracticeViewModel,
    state: ConceptPracticeState.Setup,
) {
    BackHandler { vm.close() }
    val scroll = rememberScrollState()
    val aiConfigured = vm.aiConfigured
    Column(Modifier.fillMaxSize().background(Tech.colors.bg).statusBarsPadding()) {
        PracticeTopBar(
            title = "课后速练",
            backLabel = "‹ 讲义",
            onBack = { vm.close() },
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(scroll)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TechCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Eyebrow("QUICK PRACTICE · 随堂速练")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        state.nodeName,
                        style = TechTypography.pageTitle.copy(fontSize = 26.sp, lineHeight = 34.sp),
                        color = Tech.colors.ink,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "AI 根据这篇讲义生成选择/判断题，帮助你在读完后快速巩固记忆。",
                        style = TechTypography.body,
                        color = Tech.colors.muted,
                    )
                }
            }

            if (state.loading) {
                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(
                            color = Tech.colors.green,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(Modifier.height(10.dp))
                        Text("正在加载练习配置…", style = TechTypography.body, color = Tech.colors.muted)
                    }
                }
                return@Column
            }

            val setup = state.setup
            if (state.error != null) {
                ErrorBanner(state.error)
            }
            if (setup == null) {
                TechEmpty(
                    "暂时无法加载练习配置",
                    hint = "请检查网络和登录状态后重试",
                )
                PrimaryAction("重试加载", onClick = { vm.retryLoadSetup() })
                return@Column
            }

            if (!aiConfigured) {
                TechCard(Modifier.fillMaxWidth(), background = Tech.colors.amberSoft) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            "当前安装包未配置 AI 密钥",
                            style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold),
                            color = Tech.colors.amberText,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "请在打包前于 app/ai.properties 配置 AI_API_KEY（可参考 app/ai.properties.example），重新打包安装后即可生成题目。",
                            style = TechTypography.body,
                            color = Tech.colors.amberText,
                        )
                    }
                }
            }

            TechCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Text("出题数量", style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold), color = Tech.colors.ink)
                    Spacer(Modifier.height(4.dp))
                    Text("默认 10 道，题目会保存到当前账号。", style = TechTypography.body, color = Tech.colors.muted)
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ConceptPracticeViewModel.COUNT_OPTIONS.forEach { count ->
                            val selected = state.selectedCount == count
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .background(
                                        if (selected) Tech.colors.greenSolid else Tech.colors.surface2,
                                        TechShapes.sm,
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) Tech.colors.greenSolid else Tech.colors.line,
                                        TechShapes.sm,
                                    )
                                    .clickable(enabled = state.loadingSetId == null) {
                                        vm.selectCount(count)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "$count 道",
                                    style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (selected) Color.White else Tech.colors.inkSoft,
                                )
                            }
                        }
                    }
                }
            }

            PrimaryAction(
                text = when {
                    state.loadingSetId != null -> "正在加载练习…"
                    !aiConfigured -> "当前无法生成"
                    else -> "生成 ${state.selectedCount} 道题"
                },
                enabled = aiConfigured && state.loadingSetId == null,
                onClick = { vm.generate() },
            )
            Text(
                "生成时需要联网：后端生成提示词，App 使用打包时内置的 AI 配置直接请求模型厂商，通常需要 10–60 秒。",
                style = TechTypography.body.copy(fontSize = 13.sp, lineHeight = 20.sp),
                color = Tech.colors.faint,
            )

            val quickSets = setup.sets.filter { it.mode == "QUICK" }.take(5)
            Spacer(Modifier.height(4.dp))
            Eyebrow("最近速练")
            if (quickSets.isEmpty()) {
                TechEmpty("还没有速练记录", hint = "选择数量生成第一套，之后可以在这里继续练习。")
            } else {
                quickSets.forEach { set ->
                    QuickSetRow(
                        set = set,
                        loading = state.loadingSetId == set.id,
                        enabled = state.loadingSetId == null,
                        onClick = { vm.openSet(set.id) },
                    )
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun QuickSetRow(
    set: ConceptExerciseSetSummary,
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    TechCard(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onClick() },
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TechPill("${set.totalQuestions} 题", tone = PillTone.GREEN)
                    if (set.bestScore != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "最高 ${set.bestScore}/${set.maxScore}",
                            style = TechTypography.body.copy(fontSize = 13.sp),
                            color = Tech.colors.muted,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                val date = set.createdAt?.take(10).orEmpty()
                val attempts = if (set.attemptCount > 0) "已练 ${set.attemptCount} 次" else "还没作答"
                Text(
                    (if (date.isNotBlank()) "$date · " else "") + attempts,
                    style = TechTypography.mono.copy(fontSize = 11.sp, letterSpacing = 0.sp),
                    color = Tech.colors.faint,
                )
            }
            Text(
                if (loading) "加载中…" else "继续练习 ›",
                style = TechTypography.body,
                color = if (enabled) Tech.colors.green else Tech.colors.faint,
            )
        }
    }
}

@Composable
private fun PracticeGeneratingScreen(
    vm: ConceptPracticeViewModel,
    state: ConceptPracticeState.Generating,
) {
    BackHandler { vm.cancelGeneration() }
    Column(Modifier.fillMaxSize().background(Tech.colors.bg).statusBarsPadding()) {
        PracticeTopBar(
            title = "生成速练",
            backLabel = "‹ 返回",
            onBack = { vm.cancelGeneration() },
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TechCard(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 34.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Eyebrow("AI GENERATING")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        state.nodeName,
                        style = TechTypography.pageTitle.copy(fontSize = 24.sp, lineHeight = 32.sp),
                        color = Tech.colors.ink,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(18.dp))
                    if (state.error == null) {
                        CircularProgressIndicator(
                            color = Tech.colors.green,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(26.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    Text(
                        state.phase,
                        style = TechTypography.body,
                        color = if (state.error == null) Tech.colors.inkSoft else Tech.colors.rose,
                        textAlign = TextAlign.Center,
                    )
                    if (state.error == null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "正在为《${state.nodeName}》生成 ${state.questionCount} 道题，请稍候。",
                            style = TechTypography.body.copy(fontSize = 13.sp),
                            color = Tech.colors.muted,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            if (state.error != null) {
                ErrorBanner(state.error)
                if (state.retrySave) {
                    PrimaryAction("重试保存（不重新调用 AI）", onClick = { vm.retrySave() })
                    SecondaryAction("重新出题", onClick = { vm.retryGeneration() })
                } else {
                    PrimaryAction("重试出题", onClick = { vm.retryGeneration() })
                }
                SecondaryAction("取消", onClick = { vm.cancelGeneration() })
            } else {
                SecondaryAction("取消生成", onClick = { vm.cancelGeneration() })
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun PracticeAnsweringScreen(
    vm: ConceptPracticeViewModel,
    state: ConceptPracticeState.Answering,
) {
    var confirmSubmit by remember { mutableStateOf(false) }
    var confirmExit by remember { mutableStateOf(false) }
    val detail = state.detail
    val question = detail.questions.getOrNull(state.current) ?: return
    val unanswered = detail.questions.count { state.answers[it.index].isNullOrBlank() }
    val selected = state.answers[question.index]

    BackHandler(enabled = !state.submitting) { confirmExit = true }

    Column(Modifier.fillMaxSize().background(Tech.colors.bg).statusBarsPadding()) {
        PracticeTopBar(
            title = "${state.current + 1} / ${detail.totalQuestions}",
            backLabel = "‹ 设置",
            onBack = { if (!state.submitting) confirmExit = true },
            trailing = {
                Text(
                    if (state.submitting) "交卷中…" else "交卷",
                    style = TechTypography.body,
                    color = if (state.submitting) Tech.colors.faint else Tech.colors.green,
                    modifier = Modifier.clickable(enabled = !state.submitting) {
                        if (unanswered > 0) confirmSubmit = true else vm.submit()
                    },
                )
            },
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (state.error != null) {
                ErrorBanner(state.error)
            }
            TechCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TechPill(questionLabel(question.type), tone = PillTone.GREEN)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "第 ${state.current + 1} 题",
                            style = TechTypography.mono.copy(fontSize = 11.sp, letterSpacing = 0.sp),
                            color = Tech.colors.faint,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        question.prompt,
                        style = TechTypography.question.copy(fontSize = 17.sp, lineHeight = 27.sp),
                        color = Tech.colors.ink,
                    )
                    Spacer(Modifier.height(16.dp))
                    question.options.forEachIndexed { index, option ->
                        val isSelected = selected == option
                        val label = if (question.type == "TRUE_FALSE") {
                            if (index == 0) "对" else "错"
                        } else {
                            "ABCD".getOrNull(index)?.toString() ?: (index + 1).toString()
                        }
                        ConceptOptionRow(
                            label = label,
                            text = if (question.type == "TRUE_FALSE") {
                                if (option == "TRUE") "正确 (TRUE)" else "错误 (FALSE)"
                            } else {
                                option
                            },
                            selected = isSelected,
                            enabled = !state.submitting,
                            onClick = { vm.selectAnswer(question.index, option) },
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryAction(
                    text = "上一题",
                    enabled = state.current > 0 && !state.submitting,
                    modifier = Modifier.weight(1f),
                    onClick = { vm.previous() },
                )
                if (state.current < detail.questions.lastIndex) {
                    PrimaryAction(
                        text = "下一题",
                        enabled = !state.submitting,
                        modifier = Modifier.weight(1f),
                        onClick = { vm.next() },
                    )
                } else {
                    PrimaryAction(
                        text = if (state.submitting) "交卷中…" else "交卷",
                        enabled = !state.submitting,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (unanswered > 0) confirmSubmit = true else vm.submit()
                        },
                    )
                }
            }
            if (unanswered > 0) {
                Text(
                    "还有 $unanswered 题未作答",
                    style = TechTypography.body.copy(fontSize = 13.sp),
                    color = Tech.colors.amberText,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(30.dp))
        }
    }

    if (confirmSubmit) {
        AlertDialog(
            onDismissRequest = { confirmSubmit = false },
            title = { Text("确认交卷") },
            text = {
                Text(
                    if (unanswered > 0) "还有 $unanswered 题未作答，未答的题会按错误计分。确定交卷吗？"
                    else "确定提交本次练习吗？",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmSubmit = false
                    vm.submit()
                }) { Text("交卷") }
            },
            dismissButton = {
                TextButton(onClick = { confirmSubmit = false }) { Text("继续作答") }
            },
        )
    }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("退出本次练习？") },
            text = { Text("本次未交卷的作答不会保存。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmExit = false
                    vm.backToSetup()
                }) { Text("退出") }
            },
            dismissButton = {
                TextButton(onClick = { confirmExit = false }) { Text("继续作答") }
            },
        )
    }
}

@Composable
private fun ConceptOptionRow(
    label: String,
    text: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(
                if (selected) Tech.colors.greenSoft else Tech.colors.surface2,
                TechShapes.sm,
            )
            .border(
                1.dp,
                if (selected) Tech.colors.green else Tech.colors.line,
                TechShapes.sm,
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(26.dp)
                .background(
                    if (selected) Tech.colors.greenSolid else Tech.colors.surface,
                    TechShapes.pill,
                )
                .border(1.dp, if (selected) Tech.colors.greenSolid else Tech.colors.line, TechShapes.pill),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                style = TechTypography.mono.copy(fontSize = 11.sp, letterSpacing = 0.sp),
                color = if (selected) Color.White else Tech.colors.muted,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            style = TechTypography.body,
            color = Tech.colors.ink,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PracticeResultScreen(
    vm: ConceptPracticeViewModel,
    state: ConceptPracticeState.Result,
) {
    BackHandler { vm.close() }
    val detail = state.detail
    val result = state.result
    Column(Modifier.fillMaxSize().background(Tech.colors.bg).statusBarsPadding()) {
        PracticeTopBar(
            title = "练习结果",
            backLabel = "‹ 讲义",
            onBack = { vm.close() },
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TechCard(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Eyebrow("RESULT · 速练完成")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${result.percent}%",
                        style = TechTypography.pageTitle.copy(fontSize = 48.sp, lineHeight = 56.sp),
                        color = Tech.colors.green,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "得分 ${result.score} / ${result.maxScore} · 答对 ${result.correctQuestions} / ${result.totalQuestions} 题",
                        style = TechTypography.body,
                        color = Tech.colors.inkSoft,
                        textAlign = TextAlign.Center,
                    )
                    if (!result.warning.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            result.warning,
                            style = TechTypography.body.copy(fontSize = 13.sp),
                            color = Tech.colors.amberText,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            Eyebrow("逐题回顾")
            result.results.forEach { item ->
                ResultItemCard(item)
            }

            Spacer(Modifier.height(6.dp))
            PrimaryAction(
                "再练 ${detail.totalQuestions} 题",
                onClick = { vm.practiceAgain() },
            )
            SecondaryAction("返回讲义", onClick = { vm.close() })
            SecondaryAction("返回练习设置", onClick = { vm.backToSetup() })
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun ResultItemCard(item: ConceptResultItem) {
    TechCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "第 ${item.index + 1} 题",
                    style = TechTypography.mono.copy(fontSize = 11.sp, letterSpacing = 0.sp),
                    color = Tech.colors.faint,
                )
                Spacer(Modifier.width(8.dp))
                TechPill(
                    if (item.correct) "正确" else "错误",
                    tone = if (item.correct) PillTone.GREEN else PillTone.ROSE,
                )
                if (!item.subPoint.isNullOrBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        item.subPoint,
                        style = TechTypography.body.copy(fontSize = 12.sp),
                        color = Tech.colors.muted,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                item.prompt,
                style = TechTypography.question,
                color = Tech.colors.ink,
            )
            Spacer(Modifier.height(8.dp))
            AnswerLine("你的答案", item.yourAnswer.orEmpty().ifBlank { "未作答" }, if (item.correct) Tech.colors.correct else Tech.colors.wrong)
            AnswerLine("正确答案", item.correctAnswer.orEmpty(), Tech.colors.green)
            if (!item.explanation.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    item.explanation,
                    style = TechTypography.body.copy(fontSize = 13.sp, lineHeight = 20.sp),
                    color = Tech.colors.muted,
                )
            }
        }
    }
}

@Composable
private fun AnswerLine(label: String, value: String, valueColor: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            "$label：",
            style = TechTypography.body.copy(fontSize = 13.sp),
            color = Tech.colors.muted,
        )
        Text(
            value,
            style = TechTypography.body.copy(fontSize = 13.sp),
            color = valueColor,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun questionLabel(type: String): String = when (type) {
    "MCQ" -> "选择题"
    "TRUE_FALSE" -> "判断题"
    else -> type
}
