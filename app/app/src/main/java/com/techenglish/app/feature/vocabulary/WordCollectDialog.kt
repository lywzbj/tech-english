package com.techenglish.app.feature.vocabulary

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.techenglish.app.core.db.PracticeQuestion
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.Eyebrow
import com.techenglish.app.core.ui.TechCard
import com.techenglish.app.feature.exams.ExamGrader
import java.util.Locale

/** 题目里可收入生词本的单个英文单词及所在语境句。 */
data class CollectedWord(val word: String, val context: String)

private val WORD_PATTERN = Regex("[A-Za-z][A-Za-z'-]*")

/**
 * 从一道题的题干 / 材料 / 选项 / 小题中提取不重复的英文单词（保持出现顺序），
 * 并附上该词所在的语境句，对应 PC 端做题页「选中单词 → 加入生词本」。
 */
fun extractQuestionWords(question: PracticeQuestion): List<CollectedWord> {
    val texts = ArrayList<String>()
    if (question.prompt.isNotBlank()) texts.add(question.prompt)
    if (!question.material.isNullOrBlank()) texts.add(question.material)
    val subQuestions = ExamGrader.parseSubQuestions(question.subQuestionsJson)
    subQuestions.forEach { sub ->
        if (sub.stem.isNotBlank()) texts.add(sub.stem)
        sub.options.filter { it.isNotBlank() }.forEach { texts.add(it) }
    }
    ExamGrader.parseOptions(question.wordBankJson)
        .filter { it.isNotBlank() }
        .forEach { texts.add(it) }
    ExamGrader.parseOptions(question.optionsJson)
        .filter { it.isNotBlank() }
        .forEach { texts.add(it) }
    return extractEnglishWords(texts)
}

internal fun extractEnglishWords(texts: List<String>): List<CollectedWord> {
    val seen = HashSet<String>()
    val result = ArrayList<CollectedWord>()
    for (text in texts) {
        for (match in WORD_PATTERN.findAll(text)) {
            val word = match.value.trim('\'', '-')
            if (word.length < 2) continue
            val key = word.lowercase(Locale.ROOT)
            if (!seen.add(key)) continue
            result.add(CollectedWord(word, sentenceAround(text, word)))
        }
    }
    return result
}

/** 取包含该词的句子（限制长度），没有标点时截取前后片段。 */
internal fun sentenceAround(text: String, word: String): String {
    val normalized = text.replace(Regex("\\s+"), " ").trim()
    if (normalized.isEmpty()) return ""
    val index = normalized.indexOf(word, ignoreCase = true)
    if (index < 0) return normalized.take(160)
    var start = index
    while (start > 0 && normalized[start - 1] !in charArrayOf('.', '!', '?', '；', '。') &&
        index - start < 140
    ) {
        start--
    }
    var end = index + word.length
    while (end < normalized.length && normalized[end] !in charArrayOf('.', '!', '?') && end - index < 200) {
        end++
    }
    if (end < normalized.length) end++
    return normalized.substring(start, end).trim().take(220)
}

/**
 * 做题页「收词」弹窗：未登录时提示登录；登录后点选题目中的英文单词加入生词本。
 * 只收词不展示释义（与 PC 端做题页一致，避免打断答题）。
 */
@Composable
fun WordCollectDialog(
    words: List<CollectedWord>,
    authenticated: Boolean,
    addingWord: String?,
    message: String?,
    messageIsError: Boolean,
    onDismiss: () -> Unit,
    onAdd: (CollectedWord) -> Unit,
    onLogin: () -> Unit,
) {
    Dialog(
        onDismissRequest = { if (addingWord == null) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
        ) {
            TechCard(Modifier.fillMaxWidth()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Eyebrow("WORD COLLECT · 做题收词")
                    if (!authenticated) {
                        Text(
                            "登录后才能加入生词本",
                            style = TechTypography.pageTitle.copy(fontSize = 22.sp, lineHeight = 28.sp),
                            color = Tech.colors.ink,
                        )
                        Text(
                            "生词本属于你的个人学习数据。登录后可以把题目里的生词一键收入，按记忆程度安排复习。",
                            style = TechTypography.body,
                            color = Tech.colors.muted,
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            VocabActionButton(
                                text = "取消",
                                primary = false,
                                modifier = Modifier.weight(1f),
                                onClick = onDismiss,
                            )
                            VocabActionButton(
                                text = "去登录",
                                primary = true,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onDismiss()
                                    onLogin()
                                },
                            )
                        }
                    } else {
                        Text(
                            "选择要收入的单词",
                            style = TechTypography.pageTitle.copy(fontSize = 22.sp, lineHeight = 28.sp),
                            color = Tech.colors.ink,
                        )
                        Text(
                            "点选题目中的英文单词加入生词本，释义可在生词本/背单词时查看。",
                            style = TechTypography.body.copy(fontSize = 13.sp),
                            color = Tech.colors.muted,
                        )
                        if (message != null) {
                            Text(
                                message,
                                style = TechTypography.body.copy(fontSize = 13.sp),
                                color = if (messageIsError) Tech.colors.rose else Tech.colors.green,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (messageIsError) Tech.colors.roseSoft else Tech.colors.greenSoft,
                                        TechShapes.sm,
                                    )
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                            )
                        }
                        if (words.isEmpty()) {
                            Text(
                                "当前题目没有可收集的英文单词。",
                                style = TechTypography.body.copy(fontSize = 13.sp),
                                color = Tech.colors.muted,
                            )
                        } else {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 360.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                words.forEach { item ->
                                    val isAdding = addingWord == item.word
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .background(Tech.colors.surface2, TechShapes.sm)
                                            .then(
                                                if (addingWord == null) {
                                                    Modifier.clickable { onAdd(item) }
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                item.word,
                                                style = TechTypography.wordHead.copy(
                                                    fontSize = 19.sp,
                                                    lineHeight = 25.sp,
                                                    letterSpacing = 0.sp,
                                                ),
                                                color = Tech.colors.ink,
                                            )
                                            if (item.context.isNotBlank()) {
                                                Text(
                                                    item.context,
                                                    style = TechTypography.body.copy(fontSize = 12.sp),
                                                    color = Tech.colors.muted,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        if (isAdding) {
                                            CircularProgressIndicator(
                                                color = Tech.colors.green,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        } else {
                                            Text(
                                                "＋ 收入",
                                                style = TechTypography.body.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 13.sp,
                                                ),
                                                color = if (addingWord == null) {
                                                    Tech.colors.green
                                                } else {
                                                    Tech.colors.faint
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            VocabActionButton(
                                text = "完成",
                                primary = true,
                                enabled = addingWord == null,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = onDismiss,
                            )
                        }
                    }
                }
            }
        }
    }
}
