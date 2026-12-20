package com.techenglish.app.feature.vocabulary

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.techenglish.app.core.network.VocabCardDto
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.Eyebrow
import com.techenglish.app.core.ui.TechCard
import com.techenglish.app.core.ui.TechPill

private data class RatingOption(
    val rating: Int,
    val label: String,
    val hint: String,
)

private val ratingOptions = listOf(
    RatingOption(0, "忘记", "1"),
    RatingOption(1, "模糊", "2"),
    RatingOption(2, "认识", "3"),
    RatingOption(3, "简单", "4"),
)

/**
 * 背单词（复习）页面：先回忆 → 显示答案 → 四档评分（忘记/模糊/认识/简单）。
 * 与 PC 端复习模式一致，评分提交到服务端后由 SM-2 计算下一次复习时间。
 */
@Composable
fun VocabularyReviewScreen(
    review: VocabularyViewModel.ReviewState,
    onReveal: () -> Unit,
    onRate: (Int) -> Unit,
    onReload: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler { onClose() }
    Column(
        modifier = Modifier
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
                "‹ 生词本",
                color = Tech.colors.green,
                style = TechTypography.body,
                modifier = Modifier.clickable { onClose() },
            )
            Spacer(Modifier.weight(1f))
            Text("背单词", style = TechTypography.body, color = Tech.colors.ink)
        }

        when {
            review.loading && review.cards.isEmpty() -> {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            color = Tech.colors.green,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(28.dp),
                        )
                        Text("正在加载复习队列…", style = TechTypography.body, color = Tech.colors.muted)
                    }
                }
            }

            review.error != null && review.cards.isEmpty() -> {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TechCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                review.error,
                                style = TechTypography.body,
                                color = Tech.colors.rose,
                            )
                            VocabActionButton(
                                text = "重试",
                                primary = true,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = onReload,
                            )
                            VocabActionButton(
                                text = "返回生词本",
                                primary = false,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = onClose,
                            )
                        }
                    }
                }
            }

            else -> {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, bottom = 30.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    ReviewProgressCard(review)
                    if (review.finished) {
                        ReviewFinishCard(
                            review = review,
                            onReload = onReload,
                            onClose = onClose,
                        )
                    } else {
                        review.current?.let { card ->
                            ReviewCard(
                                card = card,
                                state = review,
                                onReveal = onReveal,
                            )
                            if (review.revealed) {
                                RatingPanel(
                                    review = review,
                                    onRate = onRate,
                                )
                            } else {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        "评分选项",
                                        style = TechTypography.mono.copy(fontSize = 10.sp),
                                        color = Tech.colors.faint,
                                    )
                                    Text(
                                        "忘记 · 模糊 · 认识 · 简单",
                                        style = TechTypography.mono.copy(fontSize = 10.sp),
                                        color = Tech.colors.faint,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewProgressCard(review: VocabularyViewModel.ReviewState) {
    val progress = when {
        review.finished && review.cards.isNotEmpty() -> 1f
        review.cards.isEmpty() -> 0f
        else -> (review.completed.toFloat() / review.cards.size).coerceIn(0f, 1f)
    }
    TechCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (review.finished) "本次完成" else "第 ${review.index + 1} 张",
                    style = TechTypography.body.copy(fontSize = 13.sp),
                    color = Tech.colors.muted,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "${review.completed} / ${review.cards.size}",
                    style = TechTypography.mono.copy(fontSize = 12.sp),
                    color = Tech.colors.green,
                )
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(TechShapes.pill),
                color = Tech.colors.green,
                trackColor = Tech.colors.greenSoft,
            )
            Spacer(Modifier.height(7.dp))
            Text(
                "先回忆，再看答案。评分只决定下一次复习时间。",
                style = TechTypography.mono.copy(fontSize = 10.sp),
                color = Tech.colors.faint,
            )
        }
    }
}

@Composable
private fun ReviewCard(
    card: VocabCardDto,
    state: VocabularyViewModel.ReviewState,
    onReveal: () -> Unit,
) {
    TechCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TechPill(statusLabel(card.status), tone = statusTone(card.status))
                Spacer(Modifier.weight(1f))
                Text(
                    if (card.intervalDays == 0) "新词" else "间隔 ${card.intervalDays} 天",
                    style = TechTypography.mono.copy(fontSize = 10.sp),
                    color = Tech.colors.faint,
                )
            }

            Spacer(Modifier.height(26.dp))
            Text(
                card.lemma,
                style = TechTypography.wordHead.copy(
                    fontSize = 42.sp,
                    lineHeight = 50.sp,
                    letterSpacing = (-1).sp,
                ),
                color = Tech.colors.ink,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val phonetic = card.phonetic?.trim().orEmpty()
                if (phonetic.isNotEmpty()) {
                    Text(
                        phonetic,
                        style = TechTypography.phonetic.copy(fontSize = 14.sp),
                        color = Tech.colors.muted,
                    )
                }
                val pos = card.pos?.trim().orEmpty()
                if (pos.isNotEmpty()) {
                    Text(
                        pos,
                        style = TechTypography.mono.copy(fontSize = 10.sp),
                        color = Tech.colors.muted,
                        modifier = Modifier
                            .background(Tech.colors.surface3, TechShapes.sm)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            val context = card.contextSentence?.trim().orEmpty()
            if (context.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Tech.colors.surface2, TechShapes.sm)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Text(
                        "FROM YOUR PRACTICE · 语境",
                        style = TechTypography.eyebrow.copy(fontSize = 9.sp),
                        color = Tech.colors.faint,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        context,
                        style = TechTypography.question.copy(fontSize = 16.sp, lineHeight = 24.sp),
                        color = Tech.colors.inkSoft,
                    )
                }
            }

            if (!state.revealed) {
                Spacer(Modifier.height(26.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Tech.colors.line),
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "先回忆它的意思，再翻开。",
                        style = TechTypography.body.copy(fontSize = 13.sp),
                        color = Tech.colors.faint,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier
                            .height(48.dp)
                            .background(Tech.colors.greenSolid, TechShapes.sm)
                            .clickable { onReveal() }
                            .padding(horizontal = 22.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "显示答案",
                            style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                        )
                    }
                }
            } else {
                Spacer(Modifier.height(22.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Tech.colors.line),
                )
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "MEANING · 释义",
                        style = TechTypography.eyebrow.copy(fontSize = 9.sp),
                        color = Tech.colors.faint,
                    )
                    Spacer(Modifier.weight(1f))
                    val count = state.detail?.senses?.size ?: 0
                    if (count > 0) {
                        Text(
                            "$count 个义项",
                            style = TechTypography.mono.copy(fontSize = 10.sp),
                            color = Tech.colors.faint,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (state.detailLoading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            color = Tech.colors.green,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            "正在加载词典释义…",
                            style = TechTypography.body.copy(fontSize = 12.sp),
                            color = Tech.colors.faint,
                        )
                    }
                }
                val detail = state.detail
                SensesBlock(
                    senses = detail?.senses ?: emptyList(),
                    definitionZh = detail?.definitionZh?.ifBlank { null } ?: card.definitionZh,
                    definitionEn = detail?.definitionEn?.ifBlank { null } ?: card.definitionEn,
                )
                val exampleEn = card.exampleEn?.trim().orEmpty()
                if (exampleEn.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    ExampleBlock("EXAMPLE", exampleEn, card.exampleZh)
                }
                if (detail != null) {
                    val hasExtras = detail.examTypes.isNotEmpty() || detail.wordForms.isNotEmpty() ||
                        detail.phrases.isNotEmpty() || detail.synonyms.isNotEmpty()
                    if (hasExtras) {
                        Spacer(Modifier.height(18.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Tech.colors.line),
                        )
                        Spacer(Modifier.height(14.dp))
                        VocabDictionaryExtras(
                            examTypes = detail.examTypes,
                            wordForms = detail.wordForms,
                            phrases = detail.phrases,
                            synonyms = detail.synonyms,
                            collapsible = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RatingPanel(
    review: VocabularyViewModel.ReviewState,
    onRate: (Int) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "这张卡片对你来说有多熟？",
            style = TechTypography.body.copy(fontSize = 13.sp),
            color = Tech.colors.muted,
        )
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ratingOptions.chunked(2).forEach { rowOptions ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowOptions.forEach { option ->
                        RatingButton(
                            option = option,
                            enabled = !review.reviewing,
                            modifier = Modifier.weight(1f),
                            onClick = { onRate(option.rating) },
                        )
                    }
                }
            }
        }
        review.actionError?.let { error ->
            Spacer(Modifier.height(10.dp))
            Text(
                error,
                style = TechTypography.body.copy(fontSize = 13.sp),
                color = Tech.colors.rose,
                textAlign = TextAlign.Center,
            )
        }
        if (review.reviewing) {
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(
                    color = Tech.colors.green,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    "正在保存复习结果…",
                    style = TechTypography.body.copy(fontSize = 12.sp),
                    color = Tech.colors.muted,
                )
            }
        } else {
            Spacer(Modifier.height(10.dp))
            Text(
                "忘记 = 明天再来 · 模糊/认识/简单 = 逐步拉长间隔",
                style = TechTypography.mono.copy(fontSize = 10.sp),
                color = Tech.colors.faint,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun RatingButton(
    option: RatingOption,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val (bg, fg) = when (option.rating) {
        0 -> Tech.colors.roseSoft to Tech.colors.rose
        1 -> Tech.colors.amberSoft to Tech.colors.amberText
        2 -> Tech.colors.greenSoft to Tech.colors.green
        else -> Tech.colors.blueSoft to Tech.colors.blue
    }
    Row(
        modifier = modifier
            .height(50.dp)
            .background(bg, TechShapes.sm)
            .border(1.dp, Tech.colors.line, TechShapes.sm)
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            option.hint,
            style = TechTypography.mono.copy(fontSize = 10.sp),
            color = if (enabled) fg else Tech.colors.faint,
            modifier = Modifier
                .background(Tech.colors.surface, TechShapes.sm)
                .padding(horizontal = 5.dp, vertical = 1.dp),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            option.label,
            style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold),
            color = if (enabled) fg else Tech.colors.muted,
        )
    }
}

@Composable
private fun ReviewFinishCard(
    review: VocabularyViewModel.ReviewState,
    onReload: () -> Unit,
    onClose: () -> Unit,
) {
    val hasCards = review.cards.isNotEmpty()
    val remaining = (review.initialDue - review.completed).coerceAtLeast(0)
    TechCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(54.dp)
                    .background(Tech.colors.green3, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "✓",
                    style = TechTypography.wordHead.copy(fontSize = 24.sp, lineHeight = 28.sp),
                    color = Tech.colors.green,
                )
            }
            Spacer(Modifier.height(14.dp))
            Eyebrow("QUEUE CLEAR")
            Spacer(Modifier.height(6.dp))
            Text(
                if (hasCards) "这一组复习完成了。" else "今天没有到期卡片。",
                style = TechTypography.pageTitle.copy(fontSize = 26.sp, lineHeight = 34.sp),
                color = Tech.colors.ink,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (hasCards) {
                    "你完成了 ${review.completed} 张卡片。下一批到期时间已经按你的评分重新排好。"
                } else {
                    "可以去做题收词，或者继续积累新词。"
                },
                style = TechTypography.body,
                color = Tech.colors.muted,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VocabActionButton(
                    text = "再来一组",
                    primary = true,
                    modifier = Modifier.weight(1f),
                    onClick = onReload,
                )
                VocabActionButton(
                    text = "返回生词本",
                    primary = false,
                    modifier = Modifier.weight(1f),
                    onClick = onClose,
                )
            }
            if (hasCards && remaining > 0) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "下一组还有 $remaining 个到期词。",
                    style = TechTypography.mono.copy(fontSize = 10.sp),
                    color = Tech.colors.faint,
                )
            }
        }
    }
}
