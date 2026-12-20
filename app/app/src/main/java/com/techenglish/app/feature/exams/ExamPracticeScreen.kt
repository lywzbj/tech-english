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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.techenglish.app.core.db.PracticeQuestion
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.TechCard
import com.techenglish.app.core.ui.TechPill
import com.techenglish.app.core.ui.PillTone
import com.techenglish.app.feature.vocabulary.WordCollectDialog
import com.techenglish.app.feature.vocabulary.extractQuestionWords
import kotlinx.coroutines.delay

/**
 * 做题页（复刻 ExamPracticeView）：单题聚焦 + 答题卡方点网格 + 服务器 deadline 式倒计时，
 * 归零自动交卷；≤5min 琥珀、≤1min 玫红。
 */
@Composable
fun ExamPracticeScreen(
    vm: ExamsViewModel,
    authenticated: Boolean,
    onLogin: () -> Unit,
) {
    val state by vm.state.collectAsState()
    val session = state.session ?: return

    val nowMillis = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(session) {
        while (true) {
            nowMillis.longValue = System.currentTimeMillis()
            if (nowMillis.longValue >= session.deadlineEpochMillis) {
                vm.submit(overtime = true)
                break
            }
            delay(1000)
        }
    }
    val remainingMillis = (session.deadlineEpochMillis - nowMillis.longValue).coerceAtLeast(0)
    val remaining = formatMillis(remainingMillis)
    val urgent = remainingMillis <= 60_000
    val warn = remainingMillis <= 300_000 && !urgent

    val question = session.questions[session.focusIndex]
    BackHandler { vm.exitPractice() }

    Column(
        Modifier
            .fillMaxSize()
            .background(if (urgent) Tech.colors.roseSoft else Tech.colors.bg),
    ) {
        // 顶栏：退出 + 试卷名 + 倒计时。
        Row(
            Modifier
                .fillMaxWidth()
                .background(Tech.colors.surface)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "‹ 退出",
                color = Tech.colors.green,
                style = TechTypography.body,
                modifier = Modifier.clickable { vm.exitPractice() },
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(session.paperName, style = TechTypography.body, fontWeight = FontWeight.SemiBold,
                    color = Tech.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "已答 ${session.answers.size}/${session.questions.size}",
                    style = TechTypography.mono.copy(fontSize = 11.sp),
                    color = Tech.colors.muted,
                )
            }
            Text(
                remaining,
                style = TechTypography.mono.copy(fontSize = 22.sp),
                color = when {
                    urgent -> Tech.colors.rose
                    warn -> Tech.colors.amber
                    else -> Tech.colors.green
                },
                modifier = Modifier
                    .background(
                        when {
                            urgent -> Tech.colors.roseSoft
                            warn -> Tech.colors.amberSoft
                            else -> Tech.colors.greenSoft
                        }, TechShapes.sm,
                    )
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }

        // 答题卡（横向滚动方点）。
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        ) {
            items(session.questions.size) { index ->
                val answered = session.questions[index].questionId in session.answers
                val isCurrent = index == session.focusIndex
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(
                            if (answered) Tech.colors.greenSolid else Tech.colors.surface,
                            TechShapes.sm,
                        )
                        .border(
                            width = if (isCurrent) 2.dp else 1.dp,
                            color = if (isCurrent) Tech.colors.green else Tech.colors.line,
                            shape = TechShapes.sm,
                        )
                        .clickable { vm.focus(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "${index + 1}",
                        style = TechTypography.mono.copy(fontSize = 12.sp),
                        color = if (answered) Color.White else Tech.colors.muted,
                    )
                }
            }
        }

        // 当前题卡。
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            QuestionCard(
                index = session.focusIndex,
                question = question,
                answer = session.answers[question.questionId].orEmpty(),
                onAnswer = { vm.updateAnswer(question.questionId, it) },
                onCollect = { vm.openWordCollect(question.questionId) },
            )
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SecondaryButton(
                    text = "上一题",
                    enabled = session.focusIndex > 0,
                    modifier = Modifier.weight(1f),
                ) { vm.focus(session.focusIndex - 1) }
                SecondaryButton(
                    text = if (session.focusIndex == session.questions.lastIndex) "交卷" else "下一题",
                    modifier = Modifier.weight(1f),
                ) {
                    if (session.focusIndex == session.questions.lastIndex) {
                        vm.submit()
                    } else {
                        vm.focus(session.focusIndex + 1)
                    }
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }

    val collect = state.wordCollect
    if (collect.open) {
        val collectQuestion = session.questions.firstOrNull { it.questionId == collect.questionId }
            ?: question
        val collectedWords = remember(collectQuestion) { extractQuestionWords(collectQuestion) }
        WordCollectDialog(
            words = collectedWords,
            authenticated = authenticated,
            addingWord = collect.addingWord,
            message = collect.message,
            messageIsError = collect.error,
            onDismiss = vm::closeWordCollect,
            onAdd = { vm.collectWord(it.word, it.context) },
            onLogin = onLogin,
        )
    }
}

/** 题卡：题号方块 + 题型/分值 pill + 题干 + 作答区（选项/填空/复合题）。 */
@Composable
private fun QuestionCard(
    index: Int,
    question: PracticeQuestion,
    answer: String,
    onAnswer: (String) -> Unit,
    onCollect: () -> Unit,
) {
    TechCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(Tech.colors.surface3, TechShapes.sm),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("${index + 1}", style = TechTypography.mono.copy(fontSize = 18.sp), color = Tech.colors.green)
                }
                Spacer(Modifier.width(10.dp))
                TechPill(typeLabel(question.type), tone = PillTone.PLAIN)
                Spacer(Modifier.width(8.dp))
                TechPill("${trimDouble(question.score)} 分", tone = PillTone.GREEN)
                Spacer(Modifier.weight(1f))
                Text(
                    "＋ 收词",
                    style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                    color = Tech.colors.green,
                    modifier = Modifier
                        .background(Tech.colors.greenSoft, TechShapes.sm)
                        .clickable { onCollect() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            Spacer(Modifier.height(12.dp))

            // 复合题：共享材料块 + 逐小题作答。
            if (ExamGrader.isComposite(question.type)) {
                TechCard(background = Tech.colors.surface2) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            question.material.orEmpty(),
                            style = TechTypography.question.copy(lineHeight = 24.sp),
                            color = Tech.colors.inkSoft,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                CompositeSubs(question, answer, onAnswer)
            } else if (ExamGrader.isChoice(question.type)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(question.prompt, style = TechTypography.question, color = Tech.colors.ink)
                    ExamGrader.parseOptions(question.optionsJson).forEach { option ->
                        OptionRow(
                            option = option,
                            selected = answer == option,
                            onClick = { onAnswer(if (answer == option) "" else option) },
                        )
                    }
                }
            } else {
                // 填空/写作：多行输入。
                Text(question.prompt, style = TechTypography.question, color = Tech.colors.ink)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = answer,
                    onValueChange = onAnswer,
                    placeholder = {
                        Text(
                            if (question.type == "WRITING") "写下你的回答…" else "填入答案",
                            color = Tech.colors.faint,
                        )
                    },
                    minLines = if (question.type == "WRITING") 6 else 2,
                    shape = TechShapes.sm,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Tech.colors.greenLine,
                        unfocusedBorderColor = Tech.colors.line,
                        cursorColor = Tech.colors.green,
                        focusedTextColor = Tech.colors.ink,
                        unfocusedTextColor = Tech.colors.ink,
                    ),
                    textStyle = TechTypography.question,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (question.type == "FILL_BLANK") {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "多个可接受答案已内置，作答一个即可",
                        style = TechTypography.mono.copy(fontSize = 10.sp),
                        color = Tech.colors.faint,
                    )
                }
            }
        }
    }
}

@Composable
private fun CompositeSubs(question: PracticeQuestion, answer: String, onAnswer: (String) -> Unit) {
    val subs = ExamGrader.parseSubQuestions(question.subQuestionsJson)
    val current = ExamGrader.decodeCompositeAnswers(answer, subs.size)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        subs.forEachIndexed { subIndex, sub ->
            TechCard(background = Tech.colors.surface2) {
                Column(Modifier.padding(14.dp)) {
                    Text(sub.stem, style = TechTypography.question, color = Tech.colors.ink)
                    if (sub.options.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            sub.options.forEach { option ->
                                OptionRow(
                                    option = option,
                                    selected = current[subIndex] == option,
                                    onClick = {
                                        val updated = current.toMutableList()
                                        updated[subIndex] = if (updated[subIndex] == option) "" else option
                                        onAnswer(ExamGrader.encodeCompositeAnswers(updated))
                                    },
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = current[subIndex],
                            onValueChange = {
                                val updated = current.toMutableList()
                                updated[subIndex] = it
                                onAnswer(ExamGrader.encodeCompositeAnswers(updated))
                            },
                            singleLine = true,
                            placeholder = { Text("小题答案", color = Tech.colors.faint) },
                            shape = TechShapes.sm,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Tech.colors.greenLine,
                                unfocusedBorderColor = Tech.colors.line,
                                cursorColor = Tech.colors.green,
                                focusedTextColor = Tech.colors.ink,
                                unfocusedTextColor = Tech.colors.ink,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

/** 整行选项卡（前端 QuestionChoice 样式：选中绿边、38px 高、surface-2 底）。 */
@Composable
private fun OptionRow(option: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Tech.colors.surface2, TechShapes.sm)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) Tech.colors.green else Tech.colors.line,
                shape = TechShapes.sm,
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(option, style = TechTypography.question, color = Tech.colors.ink)
    }
}

@Composable
private fun SecondaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .background(
                if (enabled) Tech.colors.greenSolid else Tech.colors.surface3,
                TechShapes.sm,
            )
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (enabled) Color.White else Tech.colors.muted)
    }
}

private fun formatMillis(millis: Long): String {
    val totalSeconds = millis / 1000
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

internal fun typeLabel(type: String): String = when (type) {
    "MCQ" -> "单选"
    "TRUE_FALSE" -> "判断"
    "FILL_BLANK" -> "填空"
    "WRITING" -> "写作"
    "CLOZE" -> "完形"
    "READING" -> "阅读"
    else -> type
}
