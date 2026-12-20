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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.techenglish.app.core.ui.PillTone
import com.techenglish.app.core.ui.TechCard
import com.techenglish.app.core.ui.TechPill
import com.techenglish.app.feature.vocabulary.WordCollectDialog
import com.techenglish.app.feature.vocabulary.extractQuestionWords
import kotlinx.coroutines.delay

/**
 * 做题页（复刻 ExamPracticeView）：
 * - 练习模式：不限时、自动保存进度、可恢复续做、可标记「不会做」，交卷前需答完或标记完所有题；
 * - 考试模式：服务器式 deadline 倒计时，归零自动交卷；中途退出不留记录；
 * - 单题聚焦 + 答题卡方点网格 + 题型/分值/收词 + 成绩回顾。
 */
@Composable
fun ExamPracticeScreen(
    vm: ExamsViewModel,
    authenticated: Boolean,
    onLogin: () -> Unit,
) {
    val state by vm.state.collectAsState()
    val session = state.session ?: return
    val isPractice = session.isPractice
    val isExam = session.isExam

    val nowMillis = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(session.paperId, session.mode) {
        if (!session.isExam) return@LaunchedEffect
        val deadline = session.deadlineEpochMillis ?: return@LaunchedEffect
        while (true) {
            nowMillis.longValue = System.currentTimeMillis()
            if (nowMillis.longValue >= deadline) {
                vm.submit(overtime = true)
                break
            }
            delay(1000)
        }
    }
    val deadline = session.deadlineEpochMillis
    val remainingMillis = if (isExam && deadline != null) {
        (deadline - nowMillis.longValue).coerceAtLeast(0)
    } else {
        0L
    }
    val remaining = formatMillis(remainingMillis)
    val urgent = isExam && remainingMillis <= 60_000
    val warn = isExam && remainingMillis <= 300_000 && !urgent

    val answeredCount = session.questions.count { question ->
        question.questionId !in session.skipped &&
            ExamGrader.isResolved(
                question.type,
                question.subQuestionsJson,
                session.answers[question.questionId],
                skipped = false,
            )
    }
    val skippedCount = session.questions.count { it.questionId in session.skipped }
    val resolvedCount = answeredCount + skippedCount
    val unresolvedCount = (session.questions.size - resolvedCount).coerceAtLeast(0)
    val allResolved = unresolvedCount == 0

    val saveLabel = when (state.practiceSave) {
        PracticeSaveState.SAVING -> "正在保存进度…"
        PracticeSaveState.ERROR -> "进度保存失败，请留在本页重试"
        PracticeSaveState.SAVED -> if (session.resumed) "已恢复上次练习进度" else "进度已保存"
        PracticeSaveState.IDLE -> "自动保存进度"
    }
    val saveColor = when (state.practiceSave) {
        PracticeSaveState.ERROR -> Tech.colors.rose
        PracticeSaveState.SAVED -> Tech.colors.green
        else -> Tech.colors.faint
    }

    val question = session.questions[session.focusIndex]
    val currentSkipped = question.questionId in session.skipped
    val questionScroll = rememberScrollState()
    LaunchedEffect(session.focusIndex, session.paperId) {
        questionScroll.scrollTo(0)
    }

    BackHandler { vm.exitPractice() }

    Column(
        Modifier
            .fillMaxSize()
            .background(if (urgent) Tech.colors.roseSoft else Tech.colors.bg),
    ) {
        // 顶栏：退出 + 试卷名 + 模式 + 倒计时/不限时。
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
                color = if (state.submitting) Tech.colors.faint else Tech.colors.green,
                style = TechTypography.body,
                modifier = Modifier.then(
                    if (state.submitting) Modifier else Modifier.clickable { vm.exitPractice() }
                ),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    session.paperName,
                    style = TechTypography.body,
                    fontWeight = FontWeight.SemiBold,
                    color = Tech.colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TechPill(
                        if (isPractice) "练习模式" else "考试模式",
                        tone = if (isPractice) PillTone.GREEN else PillTone.AMBER,
                    )
                    Text(
                        buildString {
                            append("已答 $answeredCount/${session.questions.size}")
                            if (isPractice && skippedCount > 0) append(" · 不会做 $skippedCount")
                        },
                        style = TechTypography.mono.copy(fontSize = 10.sp),
                        color = Tech.colors.muted,
                    )
                }
                if (isPractice) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        saveLabel,
                        style = TechTypography.mono.copy(fontSize = 10.sp),
                        color = saveColor,
                    )
                }
            }
            if (isPractice) {
                Text(
                    "不限时",
                    style = TechTypography.mono.copy(fontSize = 13.sp),
                    color = Tech.colors.green,
                    modifier = Modifier
                        .background(Tech.colors.greenSoft, TechShapes.sm)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                )
            } else {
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
        }

        // 答题卡（横向滚动方点：已答绿、不会做琥珀、当前题描边）。
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        ) {
            items(session.questions.size) { index ->
                val q = session.questions[index]
                val skipped = q.questionId in session.skipped
                val answered = !skipped && ExamGrader.isResolved(
                    q.type, q.subQuestionsJson, session.answers[q.questionId], skipped = false,
                )
                val isCurrent = index == session.focusIndex
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(
                            when {
                                skipped -> Tech.colors.amberSoft
                                answered -> Tech.colors.greenSolid
                                else -> Tech.colors.surface
                            },
                            TechShapes.sm,
                        )
                        .border(
                            width = if (isCurrent) 2.dp else 1.dp,
                            color = when {
                                isCurrent -> Tech.colors.green
                                skipped -> Tech.colors.amberLine
                                else -> Tech.colors.line
                            },
                            shape = TechShapes.sm,
                        )
                        .clickable { vm.focus(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "${index + 1}",
                        style = TechTypography.mono.copy(fontSize = 12.sp),
                        color = when {
                            skipped -> Tech.colors.amberText
                            answered -> Color.White
                            else -> Tech.colors.muted
                        },
                    )
                }
            }
        }

        // 当前题卡 + 上一题/下一题。
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(questionScroll)
                .padding(horizontal = 20.dp),
        ) {
            QuestionCard(
                index = session.focusIndex,
                question = question,
                answer = session.answers[question.questionId].orEmpty(),
                skipped = isPractice && currentSkipped,
                onAnswer = { vm.updateAnswer(question.questionId, it) },
                onCollect = { vm.openWordCollect(question.questionId) },
            )
            if (isPractice) {
                Spacer(Modifier.height(10.dp))
                SkipRow(
                    skipped = currentSkipped,
                    onToggle = { vm.toggleSkip(question.questionId) },
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SecondaryButton(
                    text = "上一题",
                    enabled = session.focusIndex > 0,
                    modifier = Modifier.weight(1f),
                ) { vm.focus(session.focusIndex - 1) }
                Text(
                    "第 ${session.focusIndex + 1} 题 · 共 ${session.questions.size} 题",
                    style = TechTypography.mono.copy(fontSize = 10.sp),
                    color = Tech.colors.muted,
                )
                SecondaryButton(
                    text = "下一题",
                    enabled = session.focusIndex < session.questions.lastIndex,
                    modifier = Modifier.weight(1f),
                ) { vm.focus(session.focusIndex + 1) }
            }
            Spacer(Modifier.height(26.dp))
        }

        // 底部固定交卷栏：未完成时点击提示；考试倒计时归零会自动交卷。
        Column(
            Modifier
                .fillMaxWidth()
                .background(Tech.colors.surface)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (allResolved) "可以交卷了" else "还有 $unresolvedCount 题未作答",
                        style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                        color = if (allResolved) Tech.colors.green else Tech.colors.amberText,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (isPractice) {
                            "不会做的题可标记「不会做」跳过，交卷时按错题计；不限时，退出自动保存进度。"
                        } else {
                            "倒计时归零会自动交卷；写作题将在联网同步后由 AI 评分。"
                        },
                        style = TechTypography.body.copy(fontSize = 11.sp, lineHeight = 16.sp),
                        color = Tech.colors.muted,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .height(46.dp)
                        .background(
                            if (state.submitting) Tech.colors.surface3 else Tech.colors.greenSolid,
                            TechShapes.sm,
                        )
                        .then(
                            if (state.submitting) Modifier
                            else Modifier.clickable { vm.submit() }
                        )
                        .padding(horizontal = 22.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (state.submitting) "交卷中…" else "交卷",
                        color = if (state.submitting) Tech.colors.muted else Color.White,
                        style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            }
            state.submitMessage?.let { message ->
                Spacer(Modifier.height(6.dp))
                Text(
                    message,
                    style = TechTypography.body.copy(fontSize = 12.sp),
                    color = Tech.colors.rose,
                )
            }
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
    skipped: Boolean,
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
                if (skipped) {
                    Spacer(Modifier.width(8.dp))
                    TechPill("不会做", tone = PillTone.AMBER)
                }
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

            // 复合题：共享材料块 + 逐小题作答（含题干）。
            if (ExamGrader.isComposite(question.type)) {
                Text(question.prompt, style = TechTypography.question, color = Tech.colors.ink)
                if (!question.material.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    TechCard(background = Tech.colors.surface2) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                question.material.orEmpty(),
                                style = TechTypography.question.copy(lineHeight = 24.sp),
                                color = Tech.colors.inkSoft,
                            )
                        }
                    }
                }
                val bank = ExamGrader.parseOptions(question.wordBankJson)
                if (bank.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    TechCard(background = Tech.colors.greenSoft) {
                        Column(Modifier.padding(14.dp)) {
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
                Spacer(Modifier.height(12.dp))
                CompositeSubs(question, answer, disabled = skipped, onAnswer = onAnswer)
            } else if (ExamGrader.isChoice(question.type)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(question.prompt, style = TechTypography.question, color = Tech.colors.ink)
                    ExamGrader.parseOptions(question.optionsJson).forEach { option ->
                        OptionRow(
                            option = option,
                            selected = !skipped && answer == option,
                            enabled = !skipped,
                            onClick = { onAnswer(if (answer == option) "" else option) },
                        )
                    }
                }
            } else {
                // 填空/写作/改写/翻译/造句：多行输入。
                Text(question.prompt, style = TechTypography.question, color = Tech.colors.ink)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = answer,
                    onValueChange = onAnswer,
                    enabled = !skipped,
                    placeholder = {
                        Text(
                            when (question.type) {
                                "WRITING" -> "写下你的作文（英文）…"
                                "FILL_BLANK" -> "填入空格的内容…"
                                else -> "用英语写出你的答案…"
                            },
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
private fun CompositeSubs(
    question: PracticeQuestion,
    answer: String,
    disabled: Boolean,
    onAnswer: (String) -> Unit,
) {
    val subs = ExamGrader.parseSubQuestions(question.subQuestionsJson)
    val bank = ExamGrader.parseOptions(question.wordBankJson)
    val current = ExamGrader.decodeCompositeAnswers(answer, subs.size)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        subs.forEachIndexed { subIndex, sub ->
            val mode = ExamGrader.resolveMode(question.type, sub, bank)
            fun set(value: String) {
                val updated = current.toMutableList()
                updated[subIndex] = value
                onAnswer(ExamGrader.encodeCompositeAnswers(updated))
            }
            TechCard(background = Tech.colors.surface2) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        sub.stem.ifBlank { "第 ${subIndex + 1} 小题" },
                        style = TechTypography.question,
                        color = Tech.colors.ink,
                    )
                    if (mode == "CHOICE") {
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            sub.options.forEach { option ->
                                OptionRow(
                                    option = option,
                                    selected = current[subIndex] == option,
                                    enabled = !disabled,
                                    onClick = { set(if (current[subIndex] == option) "" else option) },
                                )
                            }
                        }
                    } else if (mode == "BANK_CHOICE") {
                        Spacer(Modifier.height(8.dp))
                        BankChoiceField(
                            value = current[subIndex],
                            bank = bank,
                            enabled = !disabled,
                            onSelect = { set(it) },
                        )
                    } else {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = current[subIndex],
                            onValueChange = { set(it) },
                            enabled = !disabled,
                            singleLine = mode != "OPEN",
                            minLines = if (mode == "OPEN") 2 else 1,
                            placeholder = {
                                Text(
                                    if (mode == "OPEN") "用完整句子回答问题…" else "填入空格的内容…",
                                    color = Tech.colors.faint,
                                )
                            },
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

@Composable
private fun BankChoiceField(
    value: String,
    bank: List<String>,
    enabled: Boolean,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Tech.colors.surface, TechShapes.sm)
                .border(1.dp, if (value.isBlank()) Tech.colors.line else Tech.colors.green, TechShapes.sm)
                .then(if (enabled) Modifier.clickable { expanded = true } else Modifier)
                .padding(horizontal = 14.dp, vertical = 11.dp),
        ) {
            Text(
                value.ifBlank { "从方框中选择…" },
                style = TechTypography.question,
                color = if (value.isBlank()) Tech.colors.faint else Tech.colors.ink,
                modifier = Modifier.weight(1f),
            )
            Text("▾", color = Tech.colors.muted)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            bank.forEachIndexed { index, entry ->
                DropdownMenuItem(
                    text = { Text("${String.format("%c", 'A'.code + index)}. $entry") },
                    onClick = {
                        expanded = false
                        onSelect(entry)
                    },
                )
            }
        }
    }
}

@Composable
private fun SkipRow(skipped: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (skipped) "取消标记不会做" else "标记不会做",
            style = TechTypography.body.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            color = if (skipped) Tech.colors.amberText else Tech.colors.inkSoft,
            modifier = Modifier
                .background(
                    if (skipped) Tech.colors.amberSoft else Tech.colors.surface,
                    TechShapes.sm,
                )
                .border(
                    1.dp,
                    if (skipped) Tech.colors.amberLine else Tech.colors.line,
                    TechShapes.sm,
                )
                .clickable { onToggle() }
                .padding(horizontal = 14.dp, vertical = 9.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            if (skipped) "已标记不会做，交卷时本题按错题计"
            else "不会做的题可标记跳过，交卷时按错题计",
            style = TechTypography.body.copy(fontSize = 11.sp, lineHeight = 16.sp),
            color = Tech.colors.muted,
            modifier = Modifier.weight(1f),
        )
    }
}

/** 整行选项卡（前端 QuestionChoice 样式：选中绿边、38px 高、surface-2 底）。 */
@Composable
private fun OptionRow(
    option: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (enabled) Tech.colors.surface2 else Tech.colors.surface3,
                TechShapes.sm,
            )
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) Tech.colors.green else Tech.colors.line,
                shape = TechShapes.sm,
            )
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            option,
            style = TechTypography.question,
            color = if (enabled) Tech.colors.ink else Tech.colors.muted,
        )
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
    "DIALOGUE" -> "补全对话"
    "WORD_FORM" -> "方框选词"
    "TRANSFORM" -> "改写"
    "TRANSLATE" -> "翻译"
    "PRODUCE" -> "造句"
    "SHORT_ANSWER" -> "简答"
    "HEADING" -> "段落匹配"
    else -> type
}
