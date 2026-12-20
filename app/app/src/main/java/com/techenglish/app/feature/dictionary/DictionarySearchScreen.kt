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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.Eyebrow
import com.techenglish.app.core.ui.TechCard
import com.techenglish.app.core.ui.TechEmpty
import com.techenglish.app.core.ui.TechPill

private val HOT_WORDS = listOf("database", "algorithm", "deploy", "cache", "compile", "framework", "token", "render")

/**
 * 查词页（复刻 DictionarySearchView hero：衬线大标题 + 搜索壳 + 热词 pill + facts）。
 */
@Composable
fun DictionarySearchRoute(
    onOpenWord: (Long) -> Unit = {},
    authenticated: Boolean = false,
    onLogin: () -> Unit = {},
) {
    val vm: DictionaryViewModel = viewModel()
    val state by vm.state.collectAsState()

    if (state.entry != null) {
        WordDetailScreen(
            entry = state.entry!!,
            authenticated = authenticated,
            onLogin = onLogin,
            wordbookBusy = state.wordbookBusy,
            wordbookMessage = state.wordbookMessage,
            wordbookError = state.wordbookError,
            onAddToWordbook = vm::addCurrentToWordbook,
            onBack = { vm.clearEntry() },
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Tech.colors.washA, Tech.colors.bg))
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(44.dp))
            Text("查一个词", style = TechTypography.hero, color = Tech.colors.ink)
            Text(
                ".",
                style = TechTypography.hero,
                color = Tech.colors.green,
                modifier = Modifier.align(Alignment.Start),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "有道在线词典 · 联网查询并缓存到本地",
                style = TechTypography.body,
                color = Tech.colors.muted,
            )
            Spacer(Modifier.height(26.dp))

            SearchShell(
                query = state.query,
                onQueryChange = vm::onQueryChange,
                onSearch = { vm.lookupExact() },
            )
            if (state.loading) {
                Spacer(Modifier.height(14.dp))
                androidx.compose.material3.CircularProgressIndicator(
                    color = Tech.colors.green,
                    strokeWidth = 2.dp,
                    modifier = Modifier.width(24.dp).height(24.dp),
                )
            }
            state.error?.let { message ->
                Spacer(Modifier.height(10.dp))
                Text(
                    message,
                    style = TechTypography.body,
                    color = Tech.colors.rose,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            if (state.notFound && !state.loading) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "没有找到这个词，检查拼写后再试试",
                    style = TechTypography.body,
                    color = Tech.colors.rose,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            if (state.query.isNotBlank() && state.suggestions.isEmpty() &&
                !state.loading && state.error == null && !state.notFound
            ) {
                Text(
                    "没有联想结果，按键盘的搜索精确查询试试",
                    style = TechTypography.body,
                    color = Tech.colors.faint,
                    modifier = Modifier.padding(vertical = 10.dp),
                )
            }
            if (state.suggestions.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                SuggestionList(
                    suggestions = state.suggestions,
                    onPick = { vm.openSuggestion(it) },
                )
            }
            Spacer(Modifier.height(24.dp))
            HotWordsRow(onPick = { vm.lookupWord(it) })
        }
    }
}

@Composable
private fun SearchShell(query: String, onQueryChange: (String) -> Unit, onSearch: () -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text("输入英文或中文", color = Tech.colors.faint) },
        singleLine = true,
        shape = TechShapes.md,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Tech.colors.greenLine,
            unfocusedBorderColor = Tech.colors.line,
            focusedContainerColor = Tech.colors.surface,
            unfocusedContainerColor = Tech.colors.surface,
            cursorColor = Tech.colors.green,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp),
    )
}

@Composable
private fun SuggestionList(suggestions: List<YoudaoRepository.Suggestion>, onPick: (String) -> Unit) {
    TechCard {
        Column {
            suggestions.forEach { suggestion ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(suggestion.word) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            suggestion.word,
                            style = TechTypography.wordHead.copy(fontSize = 19.sp, lineHeight = 26.sp),
                            color = Tech.colors.ink,
                        )
                        if (suggestion.brief.isNotBlank()) {
                            Text(
                                suggestion.brief,
                                style = TechTypography.body,
                                color = Tech.colors.muted,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HotWordsRow(onPick: (String) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        HOT_WORDS.take(4).forEach { word ->
            TechPill(
                text = word,
                tone = com.techenglish.app.core.ui.PillTone.PLAIN,
                modifier = Modifier.clickable { onPick(word) },
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        HOT_WORDS.drop(4).forEach { word ->
            TechPill(
                text = word,
                tone = com.techenglish.app.core.ui.PillTone.PLAIN,
                modifier = Modifier.clickable { onPick(word) },
            )
        }
    }
}
