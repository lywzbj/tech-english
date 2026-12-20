package com.techenglish.app.feature.reading

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.techenglish.app.core.db.ReadingNoteEntity
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.Eyebrow
import com.techenglish.app.core.ui.PillTone
import com.techenglish.app.core.ui.TechCard
import com.techenglish.app.core.ui.TechEmpty
import com.techenglish.app.core.ui.TechPill

/** 本篇阅读笔记列表：展开查看备注与服务端 AI 解析，支持离线删除与同步状态提示。 */
@Composable
fun ReadingNotesScreen(
    vm: ReadingViewModel,
    state: ReadingViewModel.DetailState,
) {
    val article = state.article ?: return
    var expandedId by remember(article.id) { mutableStateOf<Long?>(null) }
    var deleteTarget by remember { mutableStateOf<ReadingNoteEntity?>(null) }

    BackHandler(enabled = !state.noteEditor.open) { vm.closeNotes() }

    Column(
        Modifier
            .fillMaxSize()
            .background(Tech.colors.bg)
            .statusBarsPadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "‹ 返回文章",
                color = Tech.colors.green,
                style = TechTypography.body,
                modifier = Modifier.clickable { vm.closeNotes() },
            )
            Spacer(Modifier.weight(1f))
            Text("阅读笔记", style = TechTypography.body, color = Tech.colors.ink)
            Spacer(Modifier.weight(1f))
            Text(
                "＋ 记笔记",
                color = Tech.colors.green,
                style = TechTypography.body,
                modifier = Modifier.clickable { vm.openNoteEditor() },
            )
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Eyebrow("READING NOTES · 阅读笔记")
                Text(
                    article.title,
                    style = TechTypography.body.copy(
                        fontFamily = TechTypography.fontReading,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Tech.colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TechPill("${state.notes.size} 条")
        }

        Spacer(Modifier.height(10.dp))
        if (state.notes.isEmpty()) {
            TechEmpty(
                "还没有笔记",
                hint = "阅读时点「记笔记」，摘录原文并写下想法；离线保存，登录同步后服务端 AI 解析也会显示在这里",
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        } else {
            LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp, end = 16.dp, bottom = 30.dp, top = 4.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(state.notes, key = { it.id }) { note ->
                    ReadingNoteCard(
                        note = note,
                        expanded = expandedId == note.id,
                        onToggle = {
                            expandedId = if (expandedId == note.id) null else note.id
                        },
                        onDelete = { deleteTarget = note },
                    )
                }
            }
        }
    }

    deleteTarget?.let { target ->
        ConfirmDeleteDialog(
            note = target,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                vm.deleteNote(target)
                deleteTarget = null
            },
        )
    }

    if (state.noteEditor.open) {
        ReadingNoteEditorDialog(vm = vm, state = state)
    }
}

@Composable
private fun ReadingNoteCard(
    note: ReadingNoteEntity,
    expanded: Boolean,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    val tone = when (note.noteType) {
        "PHRASE" -> PillTone.GREEN
        "COLLOCATION" -> PillTone.BLUE
        "GRAMMAR" -> PillTone.ROSE
        else -> PillTone.AMBER
    }
    val ai = remember(note.aiJson) { parseReadingNoteAi(note.aiJson) }
    TechCard(
        Modifier.fillMaxWidth(),
        background = if (expanded) Tech.colors.surface else Tech.colors.surface,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable { onToggle() },
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TechPill(ReadingViewModel.noteTypeLabel(note.noteType), tone = tone)
                Text(
                    note.selectedText,
                    style = TechTypography.body.copy(
                        fontFamily = TechTypography.fontReading,
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                    ),
                    color = Tech.colors.ink,
                    maxLines = if (expanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (note.dirty == 1) {
                    TechPill("待同步", tone = PillTone.AMBER)
                }
            }

            if (expanded) {
                Spacer(Modifier.height(10.dp))
                if (!note.memo.isNullOrBlank()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(Tech.colors.surface2, TechShapes.sm)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            "NOTE · 我的笔记",
                            style = TechTypography.eyebrow.copy(fontSize = 9.sp),
                            color = Tech.colors.faint,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            note.memo,
                            style = TechTypography.body.copy(fontSize = 14.sp, lineHeight = 22.sp),
                            color = Tech.colors.inkSoft,
                        )
                    }
                }
                if (ai != null) {
                    Spacer(Modifier.height(6.dp))
                    NoteAiDetail(ai)
                } else {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "暂无 AI 解析（本地笔记已保存；登录同步不丢失，可在网页端重新生成）",
                        style = TechTypography.body.copy(fontSize = 12.sp, lineHeight = 18.sp),
                        color = Tech.colors.faint,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (note.dirty == 1) "等待同步" else "已同步",
                        style = TechTypography.mono.copy(fontSize = 10.sp),
                        color = if (note.dirty == 1) Tech.colors.amberText else Tech.colors.faint,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "删除",
                        style = TechTypography.body.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                        color = Tech.colors.rose,
                        modifier = Modifier
                            .clickable { onDelete() }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun NoteAiDetail(ai: ReadingNoteAi) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        ai.translation?.let { AiTextBlock("TRANSLATION · 翻译", it, reading = true) }
        ai.meaning?.let { AiTextBlock("MEANING · 释义", it) }
        ai.structure?.let { AiTextBlock("STRUCTURE · 结构", it) }
        if (!ai.grammarPoint.isNullOrBlank()) {
            AiSection("GRAMMAR · 语法") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        ai.grammarPoint,
                        style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                        color = Tech.colors.ink,
                    )
                    if (!ai.grammarLevel.isNullOrBlank()) {
                        TechPill(ai.grammarLevel, tone = PillTone.PLAIN)
                    }
                }
                if (!ai.grammarSummary.isNullOrBlank()) {
                    Text(
                        ai.grammarSummary,
                        style = TechTypography.body.copy(fontSize = 13.sp, lineHeight = 20.sp),
                        color = Tech.colors.muted,
                    )
                }
                if (!ai.grammarExplanation.isNullOrBlank()) {
                    Text(
                        ai.grammarExplanation,
                        style = TechTypography.body.copy(fontSize = 13.sp, lineHeight = 20.sp),
                        color = Tech.colors.muted,
                    )
                }
            }
        }
        if (ai.grammarPoints.isNotEmpty()) {
            AiSection("GRAMMAR POINTS · 语法点") {
                ai.grammarPoints.forEach { AiPartCard(it) }
            }
        }
        if (ai.commonMistakes.isNotEmpty()) {
            AiSection("COMMON MISTAKES · 易错点") {
                ai.commonMistakes.forEach { mistake ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(Tech.colors.surface2, TechShapes.sm)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (!mistake.wrong.isNullOrBlank()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("✗", color = Tech.colors.rose, style = TechTypography.mono)
                                Text(
                                    mistake.wrong,
                                    style = TechTypography.body.copy(
                                        fontFamily = TechTypography.fontReading,
                                        fontSize = 14.sp,
                                        textDecoration = TextDecoration.LineThrough,
                                    ),
                                    color = Tech.colors.rose,
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("✓", color = Tech.colors.green, style = TechTypography.mono)
                            Text(
                                mistake.right,
                                style = TechTypography.body.copy(
                                    fontFamily = TechTypography.fontReading,
                                    fontSize = 14.sp,
                                ),
                                color = Tech.colors.green,
                            )
                        }
                        if (!mistake.explanation.isNullOrBlank()) {
                            Text(
                                mistake.explanation,
                                style = TechTypography.body.copy(fontSize = 12.sp, lineHeight = 18.sp),
                                color = Tech.colors.muted,
                            )
                        }
                    }
                }
            }
        }
        if (ai.collocations.isNotEmpty()) {
            AiSection("COLLOCATIONS · 固定搭配") {
                ai.collocations.forEach { AiPartCard(it) }
            }
        }
        if (ai.phrases.isNotEmpty()) {
            AiSection("PHRASES · 短语") {
                ai.phrases.forEach { AiPartCard(it) }
            }
        }
    }
}

@Composable
private fun AiTextBlock(label: String, text: String, reading: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Text(
            label,
            style = TechTypography.eyebrow.copy(fontSize = 9.sp),
            color = Tech.colors.faint,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text,
            style = if (reading) {
                TechTypography.body.copy(
                    fontFamily = TechTypography.fontReading,
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                )
            } else {
                TechTypography.body.copy(fontSize = 13.sp, lineHeight = 20.sp)
            },
            color = if (reading) Tech.colors.ink else Tech.colors.muted,
        )
    }
}

@Composable
private fun AiSection(label: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Tech.colors.line))
        Spacer(Modifier.height(8.dp))
        Text(
            label,
            style = TechTypography.eyebrow.copy(fontSize = 9.sp),
            color = Tech.colors.faint,
        )
        Spacer(Modifier.height(6.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}

@Composable
private fun AiPartCard(part: ReadingAiPart) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Tech.colors.surface2, TechShapes.sm)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                part.name,
                style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                color = Tech.colors.ink,
            )
            if (!part.cefrLevel.isNullOrBlank()) {
                TechPill(part.cefrLevel, tone = PillTone.PLAIN)
            }
        }
        if (!part.explanation.isNullOrBlank()) {
            Text(
                part.explanation,
                style = TechTypography.body.copy(fontSize = 12.5.sp, lineHeight = 19.sp),
                color = Tech.colors.muted,
            )
        }
        if (!part.example.isNullOrBlank()) {
            Text(
                part.example,
                style = TechTypography.body.copy(
                    fontFamily = TechTypography.fontReading,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                ),
                color = Tech.colors.inkSoft,
            )
        }
    }
}

/** 新建笔记弹窗：离线可用，服务端同步只负责落库/去重，不要求在线。 */
@Composable
internal fun ReadingNoteEditorDialog(
    vm: ReadingViewModel,
    state: ReadingViewModel.DetailState,
) {
    val editor = state.noteEditor
    Dialog(
        onDismissRequest = { vm.closeNoteEditor() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            TechCard(Modifier.fillMaxWidth()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 620.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                ) {
                    Eyebrow("READING NOTE · 记笔记")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "记一条阅读笔记",
                        style = TechTypography.pageTitle.copy(fontSize = 22.sp, lineHeight = 28.sp),
                        color = Tech.colors.ink,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "笔记类型",
                        style = TechTypography.body.copy(fontSize = 13.sp),
                        color = Tech.colors.muted,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ReadingViewModel.NOTE_TYPES.forEach { type ->
                            val selected = editor.noteType == type
                            Text(
                                ReadingViewModel.noteTypeLabel(type),
                                style = TechTypography.body.copy(
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = if (selected) Tech.colors.green else Tech.colors.muted,
                                modifier = Modifier
                                    .background(
                                        if (selected) Tech.colors.greenSoft else Tech.colors.surface2,
                                        TechShapes.sm,
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) Tech.colors.greenLine else Tech.colors.line,
                                        TechShapes.sm,
                                    )
                                    .clickable { vm.updateNoteType(type) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "原文摘录 *",
                            style = TechTypography.body.copy(fontSize = 13.sp),
                            color = Tech.colors.muted,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${editor.selectedText.length}/800",
                            style = TechTypography.mono.copy(fontSize = 10.sp),
                            color = Tech.colors.faint,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = editor.selectedText,
                        onValueChange = vm::updateNoteText,
                        placeholder = {
                            Text("可先长按正文选中复制，再粘贴到这里", color = Tech.colors.faint)
                        },
                        minLines = 2,
                        maxLines = 5,
                        shape = TechShapes.sm,
                        colors = readingFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "我的笔记",
                            style = TechTypography.body.copy(fontSize = 13.sp),
                            color = Tech.colors.muted,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${editor.memo.length}/1000",
                            style = TechTypography.mono.copy(fontSize = 10.sp),
                            color = Tech.colors.faint,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = editor.memo,
                        onValueChange = vm::updateNoteMemo,
                        placeholder = {
                            Text("写下你的理解、翻译或疑问", color = Tech.colors.faint)
                        },
                        minLines = 3,
                        maxLines = 6,
                        shape = TechShapes.sm,
                        colors = readingFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (editor.error != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            editor.error,
                            style = TechTypography.body.copy(fontSize = 13.sp),
                            color = Tech.colors.rose,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DialogButton(
                            label = "取消",
                            primary = false,
                            modifier = Modifier.weight(1f),
                            onClick = { vm.closeNoteEditor() },
                        )
                        DialogButton(
                            label = "保存笔记",
                            primary = true,
                            modifier = Modifier.weight(1f),
                            onClick = { vm.saveNote() },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "笔记离线保存在本机，登录同步后会与服务端账号笔记合并。",
                        style = TechTypography.mono.copy(fontSize = 10.sp, lineHeight = 15.sp),
                        color = Tech.colors.faint,
                    )
                }
            }
        }
    }
}

@Composable
private fun readingFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Tech.colors.greenLine,
    unfocusedBorderColor = Tech.colors.line,
    focusedTextColor = Tech.colors.ink,
    unfocusedTextColor = Tech.colors.ink,
    cursorColor = Tech.colors.green,
    focusedPlaceholderColor = Tech.colors.faint,
    unfocusedPlaceholderColor = Tech.colors.faint,
)

@Composable
private fun DialogButton(
    label: String,
    primary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .background(
                if (primary) Tech.colors.greenSolid else Tech.colors.greenSoft,
                TechShapes.sm,
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
            color = if (primary) Color.White else Tech.colors.green,
        )
    }
}

@Composable
private fun ConfirmDeleteDialog(
    note: ReadingNoteEntity,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            TechCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Eyebrow("DELETE NOTE · 删除笔记")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "删除这条「${ReadingViewModel.noteTypeLabel(note.noteType)}」笔记？",
                        style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold),
                        color = Tech.colors.ink,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        note.selectedText,
                        style = TechTypography.body.copy(fontSize = 13.sp, lineHeight = 19.sp),
                        color = Tech.colors.muted,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DialogButton(
                            label = "取消",
                            primary = false,
                            modifier = Modifier.weight(1f),
                            onClick = onDismiss,
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .background(Tech.colors.rose, TechShapes.sm)
                                .clickable { onConfirm() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "删除",
                                style = TechTypography.body.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                ),
                                color = Color.White,
                            )
                        }
                    }
                }
            }
        }
    }
}
