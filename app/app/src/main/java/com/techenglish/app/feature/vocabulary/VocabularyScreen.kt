package com.techenglish.app.feature.vocabulary

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.techenglish.app.core.network.VocabCardDto
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.Eyebrow
import com.techenglish.app.core.ui.PillTone
import com.techenglish.app.core.ui.TechCard
import com.techenglish.app.core.ui.TechEmpty
import com.techenglish.app.core.ui.TechPill
import com.techenglish.app.feature.auth.PrimaryButton
import kotlinx.coroutines.delay
import java.util.Locale

private val filters = listOf(
    "ALL" to "全部",
    "NEW" to "新词",
    "LEARNING" to "学习中",
    "REVIEW" to "复习中",
    "MASTERED" to "已掌握",
)

/**
 * 生词本路由：未登录时显示登录门禁；登录后展示生词列表 / 添加单词 / 背单词。
 */
@Composable
fun VocabularyRoute(
    authenticated: Boolean,
    userId: Long?,
    onLogin: () -> Unit,
) {
    val vm: VocabularyViewModel = viewModel()
    val state by vm.state.collectAsState()

    LaunchedEffect(authenticated, userId) {
        vm.reset()
        if (authenticated) vm.load()
    }

    if (!authenticated) {
        VocabularyLoginGate(onLogin = onLogin)
        return
    }

    val review = state.review
    if (review != null) {
        VocabularyReviewScreen(
            review = review,
            onReveal = vm::reveal,
            onRate = vm::rate,
            onReload = vm::reloadReview,
            onClose = vm::closeReview,
        )
        return
    }

    VocabularyListScreen(
        state = state,
        onRefresh = { vm.load() },
        onStartReview = vm::startReview,
        onOpenAdd = vm::openAdd,
        onCloseAdd = vm::closeAdd,
        onLookupWordChange = vm::updateLookupWord,
        onLookup = vm::lookup,
        onAdd = vm::addFromLookup,
        onClearNotice = vm::clearNotice,
    )
}

@Composable
private fun VocabularyLoginGate(onLogin: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Tech.colors.bg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Eyebrow("YOUR NEW WORDS")
        Text(
            "生词本",
            style = TechTypography.pageTitle,
            color = Tech.colors.ink,
        )
        TechCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "登录后才能使用生词本",
                    style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
                    color = Tech.colors.ink,
                )
                Text(
                    "生词本是你的个人学习数据。做题时遇到不认识的单词可以随时收入，之后在 App 或电脑端按记忆程度安排复习。",
                    style = TechTypography.body,
                    color = Tech.colors.muted,
                )
                Spacer(Modifier.height(6.dp))
                PrimaryButton(text = "去登录 / 注册", onClick = onLogin)
            }
        }
    }
}

@Composable
private fun VocabularyListScreen(
    state: VocabularyViewModel.State,
    onRefresh: () -> Unit,
    onStartReview: () -> Unit,
    onOpenAdd: () -> Unit,
    onCloseAdd: () -> Unit,
    onLookupWordChange: (String) -> Unit,
    onLookup: () -> Unit,
    onAdd: () -> Unit,
    onClearNotice: () -> Unit,
) {
    var keyword by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("ALL") }

    LaunchedEffect(state.notice) {
        if (state.notice != null) {
            delay(4000)
            onClearNotice()
        }
    }

    val counts = remember(state.words) {
        mapOf(
            "ALL" to state.words.size,
            "NEW" to state.words.count { it.status == "NEW" },
            "LEARNING" to state.words.count { it.status == "LEARNING" },
            "REVIEW" to state.words.count { it.status == "REVIEW" },
            "MASTERED" to state.words.count { it.status == "MASTERED" },
        )
    }
    val filtered = remember(state.words, keyword, filter) {
        val text = keyword.trim().lowercase(Locale.ROOT)
        state.words.filter { word ->
            val statusOk = filter == "ALL" || word.status == filter
            val textOk = text.isEmpty() ||
                word.lemma.lowercase(Locale.ROOT).contains(text) ||
                word.definitionZh.orEmpty().lowercase(Locale.ROOT).contains(text) ||
                word.definitionEn.orEmpty().lowercase(Locale.ROOT).contains(text)
            statusOk && textOk
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Tech.colors.bg)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Eyebrow("YOUR NEW WORDS")
                Text(
                    "生词本，只收你亲手标记的词",
                    style = TechTypography.pageTitle.copy(fontSize = 28.sp, lineHeight = 36.sp),
                    color = Tech.colors.ink,
                )
                Text(
                    "做题时遇到不认识的单词加入。这里会记下语境、释义和下一次复习时间。",
                    style = TechTypography.body,
                    color = Tech.colors.muted,
                )
            }
        }

        item {
            WordStats(
                total = counts["ALL"] ?: 0,
                dueCount = state.dueCount,
                mastered = counts["MASTERED"] ?: 0,
                learning = (counts["LEARNING"] ?: 0) + (counts["REVIEW"] ?: 0),
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                VocabActionButton(
                    text = if (state.dueCount > 0) "开始背单词（${state.dueCount}）" else "开始背单词",
                    primary = true,
                    modifier = Modifier.weight(1.3f),
                    onClick = onStartReview,
                )
                VocabActionButton(
                    text = "添加单词",
                    primary = false,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenAdd,
                )
            }
        }

        state.notice?.let { notice ->
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            if (notice.error) Tech.colors.roseSoft else Tech.colors.greenSoft,
                            TechShapes.sm,
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        notice.text,
                        style = TechTypography.body,
                        color = if (notice.error) Tech.colors.rose else Tech.colors.green,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = keyword,
                    onValueChange = { keyword = it },
                    placeholder = { Text("搜索单词或中文释义", color = Tech.colors.faint) },
                    singleLine = true,
                    shape = TechShapes.sm,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Tech.colors.greenLine,
                        unfocusedBorderColor = Tech.colors.line,
                        focusedContainerColor = Tech.colors.surface,
                        unfocusedContainerColor = Tech.colors.surface,
                        cursorColor = Tech.colors.green,
                        focusedTextColor = Tech.colors.ink,
                        unfocusedTextColor = Tech.colors.ink,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    filters.forEach { (value, label) ->
                        val active = filter == value
                        Row(
                            modifier = Modifier
                                .background(
                                    if (active) Tech.colors.green3 else Color.Transparent,
                                    TechShapes.sm,
                                )
                                .clickable { filter = value }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                label,
                                style = TechTypography.body.copy(
                                    fontSize = 13.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = if (active) Tech.colors.green else Tech.colors.muted,
                            )
                            if (value == "ALL") {
                                Text(
                                    "${counts["ALL"] ?: 0}",
                                    style = TechTypography.mono.copy(fontSize = 11.sp),
                                    color = Tech.colors.faint,
                                )
                            }
                        }
                    }
                }
            }
        }

        when {
            state.loading && state.words.isEmpty() -> item {
                TechCard(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            color = Tech.colors.green,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp),
                        )
                        Text("正在加载生词本…", style = TechTypography.body, color = Tech.colors.muted)
                    }
                }
            }

            state.error != null && state.words.isEmpty() -> item {
                TechCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(state.error, style = TechTypography.body, color = Tech.colors.rose)
                        VocabActionButton(
                            text = "重试",
                            primary = true,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = onRefresh,
                        )
                    }
                }
            }

            state.words.isEmpty() -> item {
                TechEmpty(
                    "生词本还是空的",
                    hint = "做题时点「收词」选中不认识的单词加入，或点「添加单词」查询后加入。",
                )
            }

            filtered.isEmpty() -> item {
                TechEmpty(
                    "没有匹配的单词",
                    hint = "试试别的关键词或筛选条件。",
                )
            }

            else -> items(filtered, key = { it.userVocabId }) { word ->
                VocabWordCard(word)
            }
        }
    }

    if (state.addOpen) {
        AddWordDialog(
            state = state,
            onDismiss = onCloseAdd,
            onWordChange = onLookupWordChange,
            onLookup = onLookup,
            onAdd = onAdd,
        )
    }
}

@Composable
private fun WordStats(total: Int, dueCount: Int, mastered: Int, learning: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard(
                label = "总词数",
                value = total.toString(),
                hint = "当前生词本",
                modifier = Modifier.weight(1f),
            )
            StatCard(
                label = "今天到期",
                value = dueCount.toString(),
                hint = "建议先清队列",
                accent = true,
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard(
                label = "已掌握",
                value = mastered.toString(),
                hint = "间隔 ≥ 30 天",
                modifier = Modifier.weight(1f),
            )
            StatCard(
                label = "学习中",
                value = learning.toString(),
                hint = "正在形成长期记忆",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    hint: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
) {
    TechCard(
        modifier = modifier,
        background = if (accent) Tech.colors.greenSoft else Tech.colors.surface,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                label,
                style = TechTypography.eyebrow.copy(fontSize = 10.sp),
                color = Tech.colors.muted,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                value,
                style = TechTypography.pageTitle.copy(fontSize = 28.sp, lineHeight = 32.sp),
                color = if (accent) Tech.colors.green else Tech.colors.ink,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                hint,
                style = TechTypography.mono.copy(fontSize = 10.sp),
                color = Tech.colors.faint,
            )
        }
    }
}

@Composable
internal fun VocabActionButton(
    text: String,
    primary: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .background(
                when {
                    !enabled -> Tech.colors.surface3
                    primary -> Tech.colors.greenSolid
                    else -> Tech.colors.greenSoft
                },
                TechShapes.sm,
            )
            .then(
                if (enabled && !busy) Modifier.clickable { onClick() } else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (busy) {
                CircularProgressIndicator(
                    color = if (primary) Color.White else Tech.colors.green,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text,
                style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold),
                color = when {
                    !enabled -> Tech.colors.muted
                    primary -> Color.White
                    else -> Tech.colors.green
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun VocabWordCard(word: VocabCardDto) {
    TechCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            word.lemma,
                            style = TechTypography.wordHead.copy(
                                fontSize = 24.sp,
                                lineHeight = 30.sp,
                                letterSpacing = 0.sp,
                            ),
                            color = Tech.colors.ink,
                        )
                        val pos = word.pos?.trim().orEmpty()
                        if (pos.isNotEmpty()) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                pos,
                                style = TechTypography.mono.copy(fontSize = 10.sp),
                                color = Tech.colors.faint,
                            )
                        }
                    }
                    val phonetic = word.phonetic?.trim().orEmpty()
                    if (phonetic.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            phonetic,
                            style = TechTypography.mono.copy(fontSize = 11.sp),
                            color = Tech.colors.faint,
                        )
                    }
                }
                TechPill(statusLabel(word.status), tone = statusTone(word.status))
            }
            Spacer(Modifier.height(10.dp))
            Text(
                word.definitionZh?.trim().orEmpty().ifBlank { "暂无释义" },
                style = TechTypography.body,
                color = Tech.colors.ink,
            )
            val en = word.definitionEn?.trim().orEmpty()
            if (en.isNotEmpty()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    en,
                    style = TechTypography.body.copy(fontSize = 13.sp),
                    color = Tech.colors.muted,
                )
            }
            val example = word.exampleEn?.trim().orEmpty()
            if (example.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    example,
                    style = TechTypography.question.copy(fontSize = 14.sp),
                    color = Tech.colors.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    nextReviewLabel(word.nextReviewAt),
                    style = TechTypography.mono.copy(fontSize = 10.sp),
                    color = Tech.colors.faint,
                )
                Text(
                    if (word.intervalDays > 0) "间隔 ${word.intervalDays} 天" else "新加入",
                    style = TechTypography.mono.copy(fontSize = 10.sp),
                    color = Tech.colors.faint,
                )
            }
        }
    }
}

@Composable
private fun AddWordDialog(
    state: VocabularyViewModel.State,
    onDismiss: () -> Unit,
    onWordChange: (String) -> Unit,
    onLookup: () -> Unit,
    onAdd: () -> Unit,
) {
    Dialog(
        onDismissRequest = { if (!state.adding) onDismiss() },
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
                        .heightIn(max = 580.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Eyebrow("ADD WORD · 添加单词")
                    Text(
                        "添加一个词",
                        style = TechTypography.pageTitle.copy(fontSize = 24.sp, lineHeight = 30.sp),
                        color = Tech.colors.ink,
                    )
                    Text(
                        "输入英文单词，查询词库后加入生词本。",
                        style = TechTypography.body.copy(fontSize = 13.sp),
                        color = Tech.colors.muted,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = state.lookupWord,
                            onValueChange = onWordChange,
                            placeholder = { Text("例如 deployment", color = Tech.colors.faint) },
                            singleLine = true,
                            shape = TechShapes.sm,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onLookup() }),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Tech.colors.greenLine,
                                unfocusedBorderColor = Tech.colors.line,
                                cursorColor = Tech.colors.green,
                                focusedTextColor = Tech.colors.ink,
                                unfocusedTextColor = Tech.colors.ink,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            Modifier
                                .width(74.dp)
                                .height(54.dp)
                                .background(
                                    if (state.lookupWord.isNotBlank() && !state.lookupLoading) {
                                        Tech.colors.greenSolid
                                    } else {
                                        Tech.colors.surface3
                                    },
                                    TechShapes.sm,
                                )
                                .then(
                                    if (state.lookupWord.isNotBlank() && !state.lookupLoading) {
                                        Modifier.clickable { onLookup() }
                                    } else {
                                        Modifier
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (state.lookupLoading) {
                                CircularProgressIndicator(
                                    color = Tech.colors.green,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp),
                                )
                            } else {
                                Text(
                                    "查询",
                                    style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (state.lookupWord.isNotBlank()) Color.White else Tech.colors.muted,
                                )
                            }
                        }
                    }

                    state.lookupError?.let { message ->
                        Text(
                            message,
                            style = TechTypography.body.copy(fontSize = 13.sp),
                            color = Tech.colors.rose,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Tech.colors.roseSoft, TechShapes.sm)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                        )
                    }

                    state.lookupResult?.let { result ->
                        TechCard(
                            modifier = Modifier.fillMaxWidth(),
                            background = Tech.colors.surface2,
                        ) {
                            Column(
                                Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        result.lemma,
                                        style = TechTypography.wordHead.copy(
                                            fontSize = 28.sp,
                                            lineHeight = 34.sp,
                                            letterSpacing = 0.sp,
                                        ),
                                        color = Tech.colors.ink,
                                    )
                                    result.pos?.trim()?.ifBlank { null }?.let {
                                        TechPill(it, tone = PillTone.PLAIN)
                                    }
                                    result.domain?.trim()?.ifBlank { null }?.let {
                                        TechPill(it, tone = PillTone.AMBER)
                                    }
                                }
                                result.phonetic?.trim()?.ifBlank { null }?.let {
                                    Text(
                                        it,
                                        style = TechTypography.phonetic.copy(fontSize = 13.sp),
                                        color = Tech.colors.muted,
                                    )
                                }
                                SensesBlock(
                                    senses = result.senses,
                                    definitionZh = result.definitionZh,
                                    definitionEn = result.definitionEn,
                                )
                                result.exampleEn?.trim()?.ifBlank { null }?.let {
                                    ExampleBlock("EXAMPLE", it, result.exampleZh)
                                }
                                VocabDictionaryExtras(
                                    examTypes = result.examTypes,
                                    wordForms = result.wordForms,
                                    phrases = result.phrases,
                                    synonyms = result.synonyms,
                                    collapsible = false,
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        VocabActionButton(
                            text = "取消",
                            primary = false,
                            enabled = !state.adding,
                            modifier = Modifier.weight(1f),
                            onClick = onDismiss,
                        )
                        VocabActionButton(
                            text = "加入生词本",
                            primary = true,
                            enabled = state.lookupResult != null &&
                                state.lookupResult?.inDeck != true &&
                                !state.adding,
                            busy = state.adding,
                            modifier = Modifier.weight(1.4f),
                            onClick = onAdd,
                        )
                    }
                }
            }
        }
    }
}
