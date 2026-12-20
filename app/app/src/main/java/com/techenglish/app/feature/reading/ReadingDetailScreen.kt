package com.techenglish.app.feature.reading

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.techenglish.app.core.markdown.MarkdownContent
import com.techenglish.app.core.markdown.TocEntry
import com.techenglish.app.core.markdown.extractToc
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.Eyebrow
import com.techenglish.app.core.ui.PillTone
import com.techenglish.app.core.ui.TechCard
import com.techenglish.app.core.ui.TechPill
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

/**
 * 文章阅读页：Markdown 正文 + 字号调节 + 目录 + 滚动进度续读 + 完成阅读 + 笔记。
 * 点按正文中的英文单词会弹出查词并自动加入生词本；长按仍可选中复制到笔记摘录。
 */
@OptIn(FlowPreview::class)
@Composable
fun ReadingDetailScreen(
    vm: ReadingViewModel,
    state: ReadingViewModel.DetailState,
    authenticated: Boolean = false,
    onLogin: () -> Unit = {},
) {
    val article = state.article ?: return
    val scrollState = rememberScrollState()
    val baseDensity = androidx.compose.ui.platform.LocalDensity.current
    var tocOpen by remember { mutableStateOf(false) }
    var focusAnchor by remember(article.id) { mutableStateOf<String?>(null) }
    var focusTick by remember(article.id) { mutableIntStateOf(0) }
    val toc = remember(article.contentMd) { extractToc(article.contentMd) }
    var restored by remember(article.id) { mutableStateOf(false) }
    val progressEnabled = rememberUpdatedState(state.completed.not())

    fun currentPercent(): Int {
        val max = scrollState.maxValue
        if (max <= 0) return 0
        return ((scrollState.value.toFloat() / max) * 100).roundToInt().coerceIn(0, 100)
    }

    fun saveNow() {
        if (progressEnabled.value && restored) {
            vm.saveProgress(article.id, currentPercent())
        }
    }

    fun closeArticle() {
        saveNow()
        vm.closeArticle()
    }

    BackHandler(enabled = !state.noteEditor.open && !state.wordLookup.open) { closeArticle() }

    LaunchedEffect(authenticated) {
        if (authenticated) vm.retryAddLookupToVocab()
    }

    DisposableEffect(article.id) {
        onDispose {
            // 切换底部 Tab / 进入笔记页时也保留当前滚动位置。
            if (progressEnabled.value && restored) {
                val max = scrollState.maxValue
                if (max > 0) {
                    val percent = ((scrollState.value.toFloat() / max) * 100)
                        .roundToInt().coerceIn(0, 100)
                    vm.saveProgress(article.id, percent)
                }
            }
        }
    }

    LaunchedEffect(article.id, state.savedScrollPercent, state.article?.id) {
        if (restored || state.article == null) return@LaunchedEffect
        val target = state.savedScrollPercent
        // 100 也要滚到底部，否则停在顶部会被误记成 0% 并覆盖服务端已读进度。
        if (target in 2..100) {
            val max = kotlinx.coroutines.withTimeoutOrNull(1_000) {
                snapshotFlow { scrollState.maxValue }.filter { it > 0 }.first()
            }
            if (max != null && max > 0) {
                scrollState.scrollTo((target / 100f * max).roundToInt().coerceIn(0, max))
            }
        }
        restored = true
    }

    LaunchedEffect(article.id, restored, state.completed) {
        if (!restored || state.completed) return@LaunchedEffect
        snapshotFlow {
            val max = scrollState.maxValue
            if (max <= 0) 0 else {
                ((scrollState.value.toFloat() / max) * 100).roundToInt().coerceIn(0, 100)
            }
        }
            .distinctUntilChanged()
            .debounce(500)
            .collect { percent -> vm.saveProgress(article.id, percent) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Tech.colors.bg)
            .statusBarsPadding(),
    ) {
        // 顶栏：返回 + 字号。
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "‹ 阅读实验室",
                color = Tech.colors.green,
                style = TechTypography.body,
                modifier = Modifier.clickable { closeArticle() },
            )
            Spacer(Modifier.weight(1f))
            FontControlButton("A-") { vm.adjustFontScale(-0.1f) }
            Text(
                "${(state.fontScale * 100).roundToInt()}%",
                style = TechTypography.mono.copy(fontSize = 11.sp),
                color = Tech.colors.muted,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            FontControlButton("A+") { vm.adjustFontScale(0.1f) }
        }

        // 操作栏：目录 / 笔记列表 / 记笔记。
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ReaderActionChip("目录", Modifier.weight(1f)) { tocOpen = true }
            ReaderActionChip("笔记 ${state.notes.size}", Modifier.weight(1f)) { vm.openNotes() }
            ReaderActionChip("＋ 记笔记", Modifier.weight(1f), filled = true) {
                vm.openNoteEditor()
            }
        }
        Text(
            "点按正文英文单词可查词并自动加入生词本 · 长按可选中复制",
            style = TechTypography.mono.copy(fontSize = 10.sp),
            color = Tech.colors.faint,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(4.dp))

            // 文章头信息。
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TechPill(
                    state.tagName,
                    tone = when (article.sourceType) {
                        "IELTS" -> PillTone.BLUE
                        "TECH" -> PillTone.GREEN
                        else -> PillTone.AMBER
                    },
                )
                TechPill(article.cefrLevel.ifBlank { "CUSTOM" }, tone = PillTone.PLAIN)
                TechPill("${article.wordCount} words", tone = PillTone.PLAIN)
                if (state.read || state.completed) {
                    TechPill("已读", tone = PillTone.GREEN)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                article.title,
                style = TechTypography.pageTitle.copy(fontSize = 27.sp, lineHeight = 35.sp),
                color = Tech.colors.ink,
            )
            if (!article.subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    article.subtitle!!,
                    style = TechTypography.body.copy(
                        fontFamily = TechTypography.fontReading,
                        fontSize = 16.sp,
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
                )
            }

            Spacer(Modifier.height(14.dp))
            TechCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 20.dp)) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.ui.platform.LocalDensity provides Density(
                            baseDensity.density,
                            baseDensity.fontScale * state.fontScale,
                        )
                    ) {
                        SelectionContainer {
                            MarkdownContent(
                                markdown = article.contentMd,
                                highlightAnchor = focusAnchor,
                                highlightTick = focusTick,
                                onWordClick = { word, context ->
                                    vm.lookupWord(word, context, article.title, authenticated)
                                },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "END OF ARTICLE",
                    style = TechTypography.mono.copy(fontSize = 10.sp, letterSpacing = 1.5.sp),
                    color = Tech.colors.faint,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "${state.notes.size} 条笔记",
                    style = TechTypography.mono.copy(fontSize = 10.sp),
                    color = Tech.colors.faint,
                )
            }
            Spacer(Modifier.height(12.dp))

            ReadingEndCard(
                state = state,
                onComplete = { vm.completeReading() },
                onBack = { closeArticle() },
                onNotes = { vm.openNotes() },
            )
            Spacer(Modifier.height(32.dp))
        }
    }

    if (tocOpen) {
        TocDialog(
            entries = toc,
            onPick = { anchor ->
                focusAnchor = anchor
                focusTick++
                tocOpen = false
            },
            onDismiss = { tocOpen = false },
        )
    }

    if (state.noteEditor.open) {
        ReadingNoteEditorDialog(vm = vm, state = state)
    }

    if (state.wordLookup.open) {
        ReadingWordLookupDialog(
            state = state.wordLookup,
            authenticated = authenticated,
            onDismiss = vm::closeWordLookup,
            onLogin = onLogin,
            onRetryAdd = vm::retryAddLookupToVocab,
        )
    }
}

@Composable
private fun FontControlButton(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
        color = Tech.colors.green,
        modifier = Modifier
            .background(Tech.colors.greenSoft, TechShapes.sm)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
private fun ReaderActionChip(
    label: String,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(38.dp)
            .background(
                if (filled) Tech.colors.greenSoft else Tech.colors.surface,
                TechShapes.sm,
            )
            .border(1.dp, if (filled) Tech.colors.greenLine else Tech.colors.line, TechShapes.sm)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = TechTypography.body.copy(
                fontSize = 13.sp,
                fontWeight = if (filled) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (filled) Tech.colors.green else Tech.colors.inkSoft,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TocDialog(
    entries: List<TocEntry>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            TechCard(Modifier.fillMaxWidth()) {
                Column(
                    Modifier
                        .padding(18.dp)
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Eyebrow("ON THIS PAGE · 文章目录")
                        Spacer(Modifier.weight(1f))
                        Text(
                            "收起",
                            style = TechTypography.eyebrow,
                            color = Tech.colors.muted,
                            modifier = Modifier.clickable { onDismiss() },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    if (entries.isEmpty()) {
                        Text(
                            "这篇文章没有分节标题。",
                            style = TechTypography.body,
                            color = Tech.colors.muted,
                        )
                    }
                    entries.forEach { entry ->
                        Text(
                            entry.text,
                            style = TechTypography.body.copy(fontSize = 14.sp),
                            color = Tech.colors.inkSoft,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(entry.anchor) }
                                .padding(
                                    start = 12.dp * (entry.level - 1).coerceIn(0, 3),
                                    top = 8.dp,
                                    bottom = 8.dp,
                                ),
                        )
                    }
                }
            }
        }
    }
}

/** 文末卡片：记录“已读完”和阅读时长。 */
@Composable
private fun ReadingEndCard(
    state: ReadingViewModel.DetailState,
    onComplete: () -> Unit,
    onBack: () -> Unit,
    onNotes: () -> Unit,
) {
    val done = state.completed || state.read
    TechCard(
        Modifier.fillMaxWidth(),
        background = if (done) Tech.colors.greenSoft else Tech.colors.surface,
    ) {
        Column(Modifier.padding(18.dp)) {
            Eyebrow(if (done) "READING COMPLETE · 阅读完成" else "COMPLETE READING · 完成阅读")
            Spacer(Modifier.height(8.dp))
            if (done) {
                Text(
                    "这篇文章已读完。",
                    style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
                    color = Tech.colors.ink,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "可以在文章库看到已读标记，也可以继续整理阅读笔记。",
                    style = TechTypography.body.copy(fontSize = 13.sp, lineHeight = 20.sp),
                    color = Tech.colors.muted,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EndAction("查看笔记", Modifier.weight(1f), filled = false, onClick = onNotes)
                    EndAction("返回文章库", Modifier.weight(1f), filled = true, onClick = onBack)
                }
            } else {
                Text(
                    "读到这里了？",
                    style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
                    color = Tech.colors.ink,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "标记读完会记录本次阅读时长并标记文章为已读。",
                    style = TechTypography.body.copy(fontSize = 13.sp, lineHeight = 20.sp),
                    color = Tech.colors.muted,
                )
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .background(
                            if (state.completing) Tech.colors.surface3 else Tech.colors.greenSolid,
                            TechShapes.sm,
                        )
                        .then(
                            if (state.completing) Modifier
                            else Modifier.clickable { onComplete() }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (state.completing) {
                            CircularProgressIndicator(
                                color = Tech.colors.muted,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            if (state.completing) "记录中…" else "完成阅读",
                            style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold),
                            color = if (state.completing) Tech.colors.muted else Color.White,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "完成记录与阅读进度会在登录同步后与账号合并。",
                style = TechTypography.mono.copy(fontSize = 10.sp, lineHeight = 15.sp),
                color = Tech.colors.faint,
            )
        }
    }
}

@Composable
private fun EndAction(
    label: String,
    modifier: Modifier = Modifier,
    filled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(42.dp)
            .background(
                if (filled) Tech.colors.greenSolid else Tech.colors.surface,
                TechShapes.sm,
            )
            .border(
                1.dp,
                if (filled) Tech.colors.greenSolid else Tech.colors.greenLine,
                TechShapes.sm,
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = TechTypography.body.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            color = if (filled) Color.White else Tech.colors.green,
        )
    }
}
