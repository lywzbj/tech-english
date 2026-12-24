package com.techenglish.app.feature.exams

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.Eyebrow
import com.techenglish.app.core.ui.TechCard
import com.techenglish.app.core.ui.TechPill
import com.techenglish.app.core.ui.PillTone
import com.techenglish.app.core.markdown.MarkdownContent

/**
 * 成绩页（复刻 ExamResultPanel）：总分卡 + 逐题回顾
 * （正确项绿底、错误玫红底、参考答案、解析、复合题逐小题明细）。
 */
@Composable
fun ExamResultScreen(
    result: ExamsViewModel.ResultView,
    onClose: () -> Unit,
    onRetry: () -> Unit,
) {
    BackHandler { onClose() }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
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
                "‹ 返回",
                color = Tech.colors.green,
                style = TechTypography.body,
                modifier = Modifier.clickable { onClose() },
            )
            Spacer(Modifier.weight(1f))
            Text("成绩回顾", style = TechTypography.body, color = Tech.colors.ink)
        }
        // 总分卡。
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TechCard(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(vertical = 30.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Eyebrow("SCORE · 成绩")
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            trimDouble(result.score),
                            style = TechTypography.wordHead.copy(fontSize = 42.sp),
                            color = Tech.colors.green,
                        )
                        Text(
                            " / ${trimDouble(result.totalScore)}",
                            style = TechTypography.body,
                            color = Tech.colors.muted,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(result.paperName, style = TechTypography.body, color = Tech.colors.muted)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (result.mode == EXAM_MODE_PRACTICE) {
                            TechPill("练习模式 · 不限时", tone = PillTone.GREEN)
                        } else {
                            TechPill("用时 ${formatElapsed(result.elapsedSeconds ?: 0)}", tone = PillTone.PLAIN)
                        }
                        if (result.overtime) TechPill("超时", tone = PillTone.AMBER)
                        if (result.results.any { it.graded.pending }) {
                            TechPill("开放题待联网评分", tone = PillTone.AMBER)
                        }
                        TechPill("${result.results.size} 题", tone = PillTone.PLAIN)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (result.results.any { it.graded.pending }) {
                            "当前仅计入已判分小题；联网同步后由 AI 回填开放题与最终总分"
                        } else {
                            "成绩已保存在本机；登录并同步后并入账号历史"
                        },
                        style = TechTypography.mono.copy(fontSize = 10.sp),
                        color = Tech.colors.faint,
                    )
                }
            }
        }

        // 逐题回顾。
        Column(
            Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            result.results.forEachIndexed { index, item ->
                ResultQuestionCard(index, item)
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(52.dp)
                        .background(Tech.colors.surface, TechShapes.sm)
                        .border(1.dp, Tech.colors.line, TechShapes.sm)
                        .clickable { onClose() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("返回试卷", color = Tech.colors.inkSoft)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .height(52.dp)
                        .background(Tech.colors.greenSolid, TechShapes.sm)
                        .clickable { onRetry() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (result.mode == EXAM_MODE_PRACTICE) "再练一次" else "再考一次",
                        color = Color.White,
                    )
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun ResultQuestionCard(index: Int, item: ExamsViewModel.ResultView.ResultItem) {
    val question = item.question
    val graded = item.graded
    val correct = graded.correct

    TechCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(
                            when {
                                correct == true -> Tech.colors.greenSoft
                                correct == false -> Tech.colors.roseSoft
                                else -> Tech.colors.surface3
                            },
                            TechShapes.sm,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        when {
                            correct == true -> "✓"
                            correct == false -> "✗"
                            else -> "—"
                        },
                        style = TechTypography.mono,
                        color = when {
                            correct == true -> Tech.colors.correct
                            correct == false -> Tech.colors.wrong
                            else -> Tech.colors.muted
                        },
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "${index + 1}.",
                    style = TechTypography.mono,
                    color = Tech.colors.muted,
                )
                Spacer(Modifier.width(8.dp))
                TechPill(
                    "${trimDouble(graded.score)}/${trimDouble(graded.maxScore)} 分",
                    tone = when (correct) {
                        true -> PillTone.GREEN
                        false -> PillTone.ROSE
                        else -> PillTone.PLAIN
                    },
                )
                Spacer(Modifier.width(8.dp))
                TechPill(typeLabel(question.type), tone = PillTone.PLAIN)
                if (item.skipped) {
                    Spacer(Modifier.width(8.dp))
                    TechPill("不会做", tone = PillTone.AMBER)
                }
                if (graded.pending) {
                    Spacer(Modifier.width(8.dp))
                    TechPill("待评分", tone = PillTone.AMBER)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(question.prompt, style = TechTypography.question, color = Tech.colors.ink)

            // 作答/正确答案对照。
            if (ExamGrader.isComposite(question.type)) {
                Spacer(Modifier.height(10.dp))
                TechCard(background = Tech.colors.surface2) {
                    Column(Modifier.padding(12.dp)) {
                        Text("材料", style = TechTypography.eyebrow, color = Tech.colors.green)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            question.material.orEmpty(),
                            style = TechTypography.question.copy(lineHeight = 22.sp),
                            color = Tech.colors.inkSoft,
                        )
                    }
                }
                val bank = ExamGrader.parseOptions(question.wordBankJson)
                if (bank.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    TechCard(background = Tech.colors.greenSoft) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                if (question.type == "DIALOGUE") "备选句子" else "方框",
                                style = TechTypography.eyebrow,
                                color = Tech.colors.green,
                            )
                            Spacer(Modifier.height(6.dp))
                            bank.forEachIndexed { bankIndex, entry ->
                                Text(
                                    if (question.type == "DIALOGUE") {
                                        "${String.format("%c", 'A'.code + bankIndex)}. $entry"
                                    } else {
                                        entry
                                    },
                                    style = TechTypography.question.copy(lineHeight = 22.sp),
                                    color = Tech.colors.ink,
                                )
                            }
                        }
                    }
                }
                graded.subResults.forEachIndexed { subIndex, sub ->
                    Spacer(Modifier.height(8.dp))
                    SubResultRow(subIndex, sub)
                }
            } else {
                Spacer(Modifier.height(10.dp))
                if (ExamGrader.isChoice(question.type)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ExamGrader.parseOptions(question.optionsJson).forEach { option ->
                            val isCorrect = option == question.answer
                            val isYours = option == item.yourAnswer
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(
                                        when {
                                            isCorrect -> Tech.colors.greenSoft
                                            isYours && !isCorrect -> Tech.colors.roseSoft
                                            else -> Tech.colors.surface2
                                        },
                                        TechShapes.sm,
                                    )
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                            ) {
                                Text(
                                    option,
                                    style = TechTypography.question,
                                    color = when {
                                        isCorrect -> Tech.colors.correct
                                        isYours && !isCorrect -> Tech.colors.wrong
                                        else -> Tech.colors.inkSoft
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                if (isYours) Text("你的选择", style = TechTypography.mono.copy(fontSize = 9.sp), color = Tech.colors.muted)
                            }
                        }
                    }
                } else {
                    Text("你的作答", style = TechTypography.eyebrow, color = Tech.colors.green)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        item.yourAnswer.ifBlank { "（未作答）" },
                        style = TechTypography.question,
                        color = Tech.colors.inkSoft,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("参考答案", style = TechTypography.eyebrow, color = Tech.colors.green)
                    Spacer(Modifier.height(4.dp))
                    Text(question.answer.orEmpty(), style = TechTypography.question, color = Tech.colors.correct)
                }
            }

            graded.feedback.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = TechTypography.body, color = Tech.colors.muted)
            }
            question.explanation?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(8.dp))
                TechCard(background = Tech.colors.surface2) {
                    Column(Modifier.padding(12.dp)) {
                        Text("解析", style = TechTypography.eyebrow, color = Tech.colors.green)
                        Spacer(Modifier.height(4.dp))
                        MarkdownContent(markdown = it)
                    }
                }
            }
        }
    }
}

@Composable
private fun SubResultRow(index: Int, sub: ExamGrader.SubResult) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Tech.colors.surface2, TechShapes.sm)
            .padding(12.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            Text(
                "${index + 1}. ${sub.stem}",
                style = TechTypography.question,
                modifier = Modifier.weight(1f),
                color = Tech.colors.ink,
            )
            Text(
                when {
                    sub.pending -> "待评分"
                    sub.correct -> "✓ ${trimDouble(sub.score)}"
                    else -> "✗ 0"
                },
                style = TechTypography.mono.copy(fontSize = 12.sp),
                color = when {
                    sub.pending -> Tech.colors.amberText
                    sub.correct -> Tech.colors.correct
                    else -> Tech.colors.wrong
                },
            )
        }
        if (sub.yourAnswer.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text("你的作答：${sub.yourAnswer}", style = TechTypography.body, color = Tech.colors.inkSoft)
        }
        if (!sub.pending) {
            Spacer(Modifier.height(4.dp))
            Text("参考答案：${sub.correctAnswer.orEmpty()}", style = TechTypography.body, color = Tech.colors.correct)
        }
        sub.feedback?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, style = TechTypography.body.copy(fontSize = 11.sp), color = Tech.colors.muted)
        }
    }
}

private fun formatElapsed(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return if (m > 0) "${m} 分 ${s} 秒" else "${s} 秒"
}
