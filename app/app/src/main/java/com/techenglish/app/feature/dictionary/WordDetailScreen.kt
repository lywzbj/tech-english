package com.techenglish.app.feature.dictionary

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.Eyebrow
import com.techenglish.app.core.ui.TechCard
import com.techenglish.app.core.ui.TechPill

/** 义项词性拆分：`n. 苹果` → ("n.", "苹果")（前端正则的简化版）。 */
private val SENSE_POS = Regex("^([a-zA-Z]+\\.(?:\\s*[&/,]\\s*[a-zA-Z]+\\.)*)\\s+(.+)$", RegexOption.DOT_MATCHES_ALL)

/**
 * 词条详情：在线查询返回的词头、音标、释义、考试范围、词形变化、短语与同义词。
 */
@Composable
fun WordDetailScreen(
    entry: YoudaoRepository.Entry,
    authenticated: Boolean = false,
    onLogin: () -> Unit = {},
    wordbookBusy: Boolean = false,
    wordbookMessage: String? = null,
    wordbookError: Boolean = false,
    onAddToWordbook: () -> Unit = {},
    onBack: () -> Unit,
) {
    val c = Tech.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .background(Tech.colors.bg),
    ) {
        // hero 卡：wash 渐变。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(c.washA, c.washB))),
        ) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 26.dp)) {
                Text("‹ 返回", color = c.green, style = TechTypography.body,
                    modifier = Modifier.clickable { onBack() })
                Spacer(Modifier.height(14.dp))
                Eyebrow(
                    when (entry.direction) {
                        "en2ch" -> "英汉 · EN → ZH"
                        "en2en" -> "英英 · EN → EN"
                        else -> "词典 · ${entry.direction}"
                    }
                )
                Spacer(Modifier.height(8.dp))
                Text(entry.word, style = TechTypography.wordHead, color = c.ink)
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TechPill("${entry.senses.size} 条释义")
                    if (authenticated) {
                        Row(
                            modifier = Modifier
                                .background(Tech.colors.greenSolid, TechShapes.sm)
                                .then(
                                    if (wordbookBusy) Modifier else Modifier.clickable { onAddToWordbook() },
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (wordbookBusy) {
                                androidx.compose.material3.CircularProgressIndicator(
                                    color = androidx.compose.ui.graphics.Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                            Text(
                                if (wordbookBusy) "加入中…" else "加入生词本",
                                style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                                color = androidx.compose.ui.graphics.Color.White,
                            )
                        }
                    } else {
                        Text(
                            "登录后加入生词本",
                            style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                            color = Tech.colors.green,
                            modifier = Modifier
                                .background(Tech.colors.surface, TechShapes.sm)
                                .clickable { onLogin() }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
                if (wordbookMessage != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        wordbookMessage,
                        style = TechTypography.body.copy(fontSize = 13.sp),
                        color = if (wordbookError) Tech.colors.rose else Tech.colors.green,
                    )
                }
            }
        }

        Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
            // 音标分卡。
            val phoneticRows = when (entry.direction) {
                "en2en" -> listOfNotNull(
                    "音标" to entry.phoneticUk.ifBlank { entry.phonetics.firstOrNull().orEmpty() },
                )
                else -> listOfNotNull(
                    "英音" to entry.phoneticUk,
                    "美音" to entry.phoneticUs,
                )
            }.filter { it.second.isNotBlank() }
            if (phoneticRows.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    phoneticRows.forEach { (label, value) ->
                        TechCard(modifier = Modifier.weight(1f)) {
                            Column(Modifier.padding(14.dp)) {
                                Eyebrow(label)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    value,
                                    style = TechTypography.phonetic,
                                    color = c.green,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
            }

            // 释义列表。
            TechCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (entry.senses.isEmpty()) {
                        Text("暂无释义", style = TechTypography.body, color = c.muted)
                    }
                    entry.senses.forEachIndexed { index, sense ->
                        val match = SENSE_POS.matchEntire(sense.text)
                        val posBadge = match?.groupValues?.get(1)?.trim()
                        val body = match?.groupValues?.get(2) ?: sense.text
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "${index + 1}",
                                style = TechTypography.mono,
                                color = c.green,
                                modifier = Modifier.background(c.greenSoft, TechShapes.sm)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                            if (posBadge != null) {
                                Text(
                                    posBadge,
                                    style = TechTypography.body,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.green,
                                )
                            }
                            Text(
                                body,
                                style = TechTypography.body.copy(lineHeight = 26.sp),
                                color = c.inkSoft,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            if (entry.examTypes.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                TechCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp)) {
                        Eyebrow("考试范围")
                        Spacer(Modifier.height(8.dp))
                        Text(
                            entry.examTypes.joinToString(" · "),
                            style = TechTypography.body,
                            color = c.inkSoft,
                        )
                    }
                }
            }

            if (entry.wordForms.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                TechCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Eyebrow("词形变化")
                        entry.wordForms.forEach { form ->
                            InfoRow(form.name, form.value)
                        }
                    }
                }
            }

            if (entry.phrases.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                TechCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Eyebrow("常用短语")
                        entry.phrases.forEach { phrase ->
                            Column {
                                Text(
                                    phrase.phrase,
                                    style = TechTypography.body,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.ink,
                                )
                                Text(
                                    phrase.translations.joinToString("；"),
                                    style = TechTypography.body,
                                    color = c.muted,
                                )
                            }
                        }
                    }
                }
            }

            if (entry.synonyms.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                TechCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Eyebrow("同义词")
                        entry.synonyms.forEach { synonym ->
                            Column {
                                Text(
                                    listOf(synonym.pos, synonym.translation)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" "),
                                    style = TechTypography.body,
                                    color = c.ink,
                                )
                                Text(
                                    synonym.words.joinToString(", "),
                                    style = TechTypography.body,
                                    color = c.muted,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            InfoCard(entry)
        }
    }
}

@Composable
private fun InfoCard(entry: YoudaoRepository.Entry) {
    TechCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Eyebrow("词条信息")
            InfoRow(
                "方向",
                when (entry.direction) {
                    "en2ch" -> "英 → 中"
                    "en2en" -> "英 → 英"
                    else -> entry.direction
                },
            )
            InfoRow("语言", entry.language)
            InfoRow("释义条数", "${entry.senses.size}")
            if (entry.phonetics.isNotEmpty()) InfoRow("音标数", "${entry.phonetics.size}")
            InfoRow(
                "数据来源",
                if (entry.provider == YoudaoRepository.PROVIDER_NAME) "有道在线词典" else entry.provider,
            )
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row {
        Text(label, style = TechTypography.body, color = Tech.colors.muted, modifier = Modifier.padding(end = 16.dp))
        Text(value, style = TechTypography.body, color = Tech.colors.ink)
    }
}
