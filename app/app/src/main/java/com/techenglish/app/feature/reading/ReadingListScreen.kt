package com.techenglish.app.feature.reading

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.techenglish.app.core.db.ReadingTagEntity
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.Eyebrow
import com.techenglish.app.core.ui.PillTone
import com.techenglish.app.core.ui.TechCard
import com.techenglish.app.core.ui.TechEmpty
import com.techenglish.app.core.ui.TechPill

/** 阅读实验室路由：文章库 → 阅读详情 / 笔记列表。 */
@Composable
fun ReadingRoute(
    authenticated: Boolean = false,
    onLogin: () -> Unit = {},
    onOpenSync: () -> Unit = {},
) {
    val vm: ReadingViewModel = viewModel()
    val detail by vm.detail.collectAsState()

    if (detail.articleId != null) {
        when {
            detail.loading || detail.article == null -> ReadingDetailLoading()
            detail.notesOpen -> ReadingNotesScreen(vm = vm, state = detail)
            else -> ReadingDetailScreen(
                vm = vm,
                state = detail,
                authenticated = authenticated,
                onLogin = onLogin,
            )
        }
    } else {
        val cards by vm.articleCards.collectAsState()
        val tags by vm.readingTags.collectAsState()
        ReadingListScreen(
            cards = cards,
            tags = tags,
            onOpenArticle = { vm.openArticle(it) },
            onOpenSync = onOpenSync,
        )
    }
}

@Composable
private fun ReadingDetailLoading() {
    Box(
        Modifier.fillMaxSize().background(Tech.colors.bg).statusBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Text("正在打开文章…", style = TechTypography.body, color = Tech.colors.muted)
    }
}

private sealed interface TagFilter {
    data object All : TagFilter
    data object None : TagFilter
    data class Tag(val id: Long) : TagFilter
}

@Composable
private fun ReadingListScreen(
    cards: List<ReadingArticleCard>,
    tags: List<ReadingTagEntity>,
    onOpenArticle: (Long) -> Unit,
    onOpenSync: () -> Unit,
) {
    var filter by remember { mutableStateOf<TagFilter>(TagFilter.All) }

    if (cards.isEmpty()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Eyebrow("READING LAB · 阅读实验室")
                    Text("阅读实验室", style = TechTypography.pageTitle, color = Tech.colors.ink)
                }
            }
            Spacer(Modifier.height(16.dp))
            TechEmpty(
                "阅读文章还没有同步到本地",
                hint = "首次进入会自动从服务器拉取阅读文章；若失败，请检查服务器 IP 与端口后重试",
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
                Text("去同步设置", color = Color.White)
            }
        }
        return
    }

    val usedTagIds = cards.mapNotNull { it.article.tagId }.toSet()
    val hasUntagged = cards.any { it.article.tagId == null }
    val options = buildList {
        add(TagFilter.All to "全部")
        tags.forEach { tag ->
            val selected = filter == TagFilter.Tag(tag.id)
            if (tag.id in usedTagIds || selected) {
                add(TagFilter.Tag(tag.id) to if (tag.enabled) tag.name else "${tag.name}·停用")
            }
        }
        if (hasUntagged) add(TagFilter.None to "未分类")
    }
    if (filter is TagFilter.Tag && options.none { it.first == filter }) {
        filter = TagFilter.All
    }
    val filtered = when (val active = filter) {
        TagFilter.All -> cards
        TagFilter.None -> cards.filter { it.article.tagId == null }
        is TagFilter.Tag -> cards.filter { it.article.tagId == active.id }
    }
    val readCount = cards.count { it.read }
    val activeTagName = options.firstOrNull { it.first == filter }?.second

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Eyebrow("READING LAB · 阅读实验室")
                Text("阅读实验室", style = TechTypography.pageTitle, color = Tech.colors.ink)
            }
            TechPill("$readCount / ${cards.size} 读完")
        }

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (option, label) ->
                val active = option == filter
                FilterChip(label = label, active = active) { filter = option }
            }
        }

        Spacer(Modifier.height(10.dp))
        if (filtered.isEmpty()) {
            TechEmpty(
                if (filter == TagFilter.None) "没有未分类的文章" else "这个分类还没有文章",
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        } else {
            LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 20.dp, end = 20.dp, bottom = 30.dp, top = 4.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "count") {
                    Text(
                        "${filtered.size} 篇 · ${activeTagName.orEmpty()}",
                        style = TechTypography.mono.copy(fontSize = 11.sp),
                        color = Tech.colors.faint,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
                items(filtered, key = { it.article.id }) { card ->
                    ReadingArticleRow(card = card, onClick = { onOpenArticle(card.article.id) })
                }
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, active: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = TechTypography.body.copy(
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        ),
        color = if (active) Tech.colors.green else Tech.colors.muted,
        modifier = Modifier
            .background(
                if (active) Tech.colors.surface else Color.Transparent,
                TechShapes.pill,
            )
            .then(
                if (active) Modifier
                    .background(Tech.colors.line, TechShapes.pill)
                    .padding(1.dp)
                    .background(Tech.colors.surface, TechShapes.pill)
                else Modifier
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}

@Composable
private fun ReadingArticleRow(card: ReadingArticleCard, onClick: () -> Unit) {
    val article = card.article
    val progress = if (card.read) 100 else card.scrollPercent.coerceIn(0, 100)
    val progressLabel = when {
        card.read -> "已读完"
        progress >= 100 -> "待完成"
        else -> "$progress%"
    }
    val progressColor = if (card.read) Tech.colors.green else Tech.colors.amber
    val tagTone = when (article.sourceType) {
        "IELTS" -> PillTone.BLUE
        "TECH" -> PillTone.GREEN
        else -> PillTone.AMBER
    }
    TechCard(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        background = if (card.read) Tech.colors.surface2 else Tech.colors.surface,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TechPill(card.tagName, tone = tagTone)
                Spacer(Modifier.weight(1f))
                Text(
                    progressLabel,
                    style = TechTypography.mono.copy(fontSize = 11.sp),
                    color = if (card.read) Tech.colors.green2 else Tech.colors.amberText,
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Tech.colors.surface3, TechShapes.pill),
            ) {
                if (progress > 0) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress / 100f)
                            .height(3.dp)
                            .background(progressColor, TechShapes.pill),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                article.title,
                style = TechTypography.body.copy(
                    fontFamily = TechTypography.fontReading,
                    fontSize = 20.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = Tech.colors.ink,
            )
            if (!article.subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    article.subtitle!!,
                    style = TechTypography.body.copy(
                        fontFamily = TechTypography.fontReading,
                        fontSize = 13.sp,
                        fontStyle = FontStyle.Italic,
                    ),
                    color = Tech.colors.muted,
                )
            }
            if (!article.summary.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    article.summary!!,
                    style = TechTypography.body.copy(fontSize = 13.sp, lineHeight = 21.sp),
                    color = Tech.colors.muted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MetaText(article.cefrLevel.ifBlank { "CUSTOM" })
                MetaText("${article.wordCount} words")
                MetaText("${article.estimatedMinutes} min")
                Spacer(Modifier.weight(1f))
                if (card.read) TechPill("已读", tone = PillTone.GREEN, modifier = Modifier)
            }
        }
    }
}

@Composable
private fun MetaText(text: String) {
    Text(
        text,
        style = TechTypography.mono.copy(fontSize = 10.sp),
        color = Tech.colors.faint,
    )
}
