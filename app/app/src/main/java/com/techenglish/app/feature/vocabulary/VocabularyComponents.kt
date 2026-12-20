package com.techenglish.app.feature.vocabulary

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.techenglish.app.core.network.DictPhraseDto
import com.techenglish.app.core.network.DictSenseDto
import com.techenglish.app.core.network.DictSynonymDto
import com.techenglish.app.core.network.DictWordFormDto
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.TechPill
import com.techenglish.app.core.ui.PillTone
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** 义项词性拆分：`n. 苹果` → ("n.", "苹果")，与单词详情页/PC 端一致。 */
private val SENSE_POS = Regex(
    "^([a-zA-Z]+\\.(?:\\s*[&/,]\\s*[a-zA-Z]+\\.)*)\\s+(.+)$",
    RegexOption.DOT_MATCHES_ALL,
)

data class ParsedSense(val index: Int, val pos: String, val body: String)

fun parseSenses(senses: List<DictSenseDto>): List<ParsedSense> = senses.mapIndexed { i, sense ->
    val text = sense.text.trim()
    val match = SENSE_POS.matchEntire(text)
    if (match != null) {
        ParsedSense(sense.index, match.groupValues[1].trim(), match.groupValues[2])
    } else {
        ParsedSense(sense.index.takeIf { it > 0 } ?: i, "", text)
    }
}

fun statusLabel(status: String): String = when (status) {
    "NEW" -> "新词"
    "LEARNING" -> "学习中"
    "REVIEW" -> "复习中"
    "MASTERED" -> "已掌握"
    "SUSPENDED" -> "暂停"
    else -> status
}

fun statusTone(status: String): PillTone = when (status) {
    "NEW" -> PillTone.BLUE
    "LEARNING" -> PillTone.AMBER
    "REVIEW", "MASTERED" -> PillTone.GREEN
    else -> PillTone.PLAIN
}

/** 与 PC 端 nextReviewLabel 一致的复习时间文案。 */
fun nextReviewLabel(value: String?): String {
    if (value.isNullOrBlank()) return "待安排"
    val date = runCatching {
        Instant.parse(value).atZone(ZoneId.systemDefault()).toLocalDate()
    }.getOrNull() ?: return "待安排"
    val days = ChronoUnit.DAYS.between(LocalDate.now(), date)
    return when {
        days <= 0 -> "今天到期"
        days == 1L -> "明天复习"
        else -> "${date.monthValue}月${date.dayOfMonth}日 复习"
    }
}

/** 释义列表：优先展示词典完整义项，无义项时回退词条释义。 */
@Composable
fun SensesBlock(
    senses: List<DictSenseDto>,
    definitionZh: String?,
    definitionEn: String?,
    modifier: Modifier = Modifier,
) {
    val parsed = remember(senses) { parseSenses(senses) }
    if (parsed.isNotEmpty()) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            parsed.forEach { sense ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "${sense.index + 1}",
                        style = TechTypography.mono.copy(fontSize = 12.sp),
                        color = Tech.colors.green,
                        modifier = Modifier
                            .background(Tech.colors.greenSoft, TechShapes.sm)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                    if (sense.pos.isNotBlank()) {
                        Text(
                            sense.pos,
                            style = TechTypography.body,
                            fontWeight = FontWeight.SemiBold,
                            color = Tech.colors.green,
                        )
                    }
                    Text(
                        sense.body,
                        style = TechTypography.body.copy(lineHeight = 24.sp),
                        color = Tech.colors.inkSoft,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    } else {
        val zh = definitionZh?.trim().orEmpty()
        val en = definitionEn?.trim().orEmpty()
        Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (zh.isNotEmpty()) {
                Text(
                    zh,
                    style = TechTypography.body.copy(fontSize = 17.sp, lineHeight = 26.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = Tech.colors.ink,
                )
            }
            if (en.isNotEmpty()) {
                Text(en, style = TechTypography.body, color = Tech.colors.muted)
            }
            if (zh.isEmpty() && en.isEmpty()) {
                Text("暂无释义", style = TechTypography.body, color = Tech.colors.muted)
            }
        }
    }
}

/** 词典扩展信息：考试范围 / 词形变化 / 常用短语 / 同义词；复习卡片可折叠。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VocabDictionaryExtras(
    examTypes: List<String>,
    wordForms: List<DictWordFormDto>,
    phrases: List<DictPhraseDto>,
    synonyms: List<DictSynonymDto>,
    collapsible: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val hasAny = examTypes.isNotEmpty() || wordForms.isNotEmpty() ||
        phrases.isNotEmpty() || synonyms.isNotEmpty()
    if (!hasAny) return
    var expandedSections by remember {
        mutableStateOf(emptySet<String>())
    }
    fun toggle(id: String) {
        expandedSections = if (id in expandedSections) expandedSections - id else expandedSections + id
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (examTypes.isNotEmpty()) {
            ExtrasSection(
                title = "考试范围",
                countLabel = "${examTypes.size} 项",
                collapsible = collapsible,
                expanded = "exams" in expandedSections,
                onToggle = { toggle("exams") },
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    examTypes.forEach { exam -> TechPill(exam, tone = PillTone.PLAIN) }
                }
            }
        }
        if (wordForms.isNotEmpty()) {
            ExtrasSection(
                title = "词形变化",
                countLabel = "${wordForms.size} 项",
                collapsible = collapsible,
                expanded = "forms" in expandedSections,
                onToggle = { toggle("forms") },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    wordForms.forEach { form ->
                        Row {
                            Text(
                                form.name,
                                style = TechTypography.body.copy(fontSize = 13.sp),
                                color = Tech.colors.muted,
                                modifier = Modifier.width(96.dp),
                            )
                            Text(
                                form.value,
                                style = TechTypography.body.copy(fontSize = 13.sp),
                                color = Tech.colors.inkSoft,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
        if (phrases.isNotEmpty()) {
            ExtrasSection(
                title = "常用短语",
                countLabel = "${phrases.size} 条",
                collapsible = collapsible,
                expanded = "phrases" in expandedSections,
                onToggle = { toggle("phrases") },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    phrases.forEach { phrase ->
                        Column {
                            Text(
                                phrase.phrase,
                                style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold),
                                color = Tech.colors.ink,
                            )
                            Text(
                                phrase.translations.joinToString("；"),
                                style = TechTypography.body.copy(fontSize = 13.sp),
                                color = Tech.colors.muted,
                            )
                        }
                    }
                }
            }
        }
        if (synonyms.isNotEmpty()) {
            ExtrasSection(
                title = "同义词",
                countLabel = "${synonyms.size} 组",
                collapsible = collapsible,
                expanded = "synonyms" in expandedSections,
                onToggle = { toggle("synonyms") },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    synonyms.forEach { group ->
                        Column {
                            Text(
                                listOf(group.pos, group.translation)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · "),
                                style = TechTypography.body.copy(fontSize = 13.sp),
                                color = Tech.colors.ink,
                            )
                            Text(
                                group.words.joinToString(", "),
                                style = TechTypography.body.copy(fontSize = 13.sp),
                                color = Tech.colors.muted,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtrasSection(
    title: String,
    countLabel: String,
    collapsible: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val showContent = !collapsible || expanded
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (collapsible) Modifier.clickable { onToggle() } else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (collapsible) {
                Text(
                    if (expanded) "▾" else "▸",
                    style = TechTypography.mono,
                    color = Tech.colors.green,
                    modifier = Modifier.width(18.dp),
                )
            }
            Text(
                title,
                style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                color = Tech.colors.inkSoft,
                modifier = Modifier.weight(1f),
            )
            Text(
                countLabel,
                style = TechTypography.mono.copy(fontSize = 10.sp),
                color = Tech.colors.faint,
            )
        }
        if (showContent) content()
    }
}

/** 背单词卡片里的例句块。 */
@Composable
fun ExampleBlock(label: String, en: String, zh: String? = null) {
    if (en.isBlank()) return
    Column {
        Text(
            label,
            style = TechTypography.eyebrow,
            color = Tech.colors.faint,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            en,
            style = TechTypography.body.copy(
                fontFamily = TechTypography.fontReading,
                fontStyle = FontStyle.Italic,
                fontSize = 16.sp,
                lineHeight = 24.sp,
            ),
            color = Tech.colors.ink,
        )
        if (!zh.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(zh, style = TechTypography.body.copy(fontSize = 13.sp), color = Tech.colors.muted)
        }
    }
}

