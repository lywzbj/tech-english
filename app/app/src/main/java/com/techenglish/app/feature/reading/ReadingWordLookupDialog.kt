package com.techenglish.app.feature.reading

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.Eyebrow
import com.techenglish.app.core.ui.TechCard
import com.techenglish.app.feature.vocabulary.ExampleBlock
import com.techenglish.app.feature.vocabulary.SensesBlock
import com.techenglish.app.feature.vocabulary.VocabDictionaryExtras

/**
 * 阅读正文点选单词后的查词弹层：展示释义，并显示自动加入生词本的状态。
 * 未登录时保留查词结果并引导登录；登录成功后自动补加入。
 */
@Composable
fun ReadingWordLookupDialog(
    state: WordLookupState,
    authenticated: Boolean,
    onDismiss: () -> Unit,
    onLogin: () -> Unit,
    onRetryAdd: () -> Unit,
) {
    val definition = state.definition
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            TechCard(Modifier.fillMaxWidth()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 640.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Eyebrow("LOOKUP · 查词")
                        Spacer(Modifier.weight(1f))
                        Text(
                            "收起",
                            style = TechTypography.eyebrow,
                            color = Tech.colors.muted,
                            modifier = Modifier
                                .clickable { onDismiss() }
                                .padding(4.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            definition?.word ?: state.word,
                            style = TechTypography.wordHead.copy(
                                fontSize = 30.sp,
                                lineHeight = 36.sp,
                                letterSpacing = 0.sp,
                            ),
                            color = Tech.colors.ink,
                        )
                    }
                    val phonetic = definition?.phonetic.orEmpty()
                    if (phonetic.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            phonetic,
                            style = TechTypography.phonetic.copy(fontSize = 13.sp),
                            color = Tech.colors.muted,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    WordAddBanner(
                        state = state,
                        authenticated = authenticated,
                        onLogin = onLogin,
                        onRetryAdd = onRetryAdd,
                    )
                    Spacer(Modifier.height(14.dp))

                    when {
                        state.loading -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(
                                color = Tech.colors.green,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                "正在查词…",
                                style = TechTypography.body,
                                color = Tech.colors.muted,
                            )
                        }
                        definition != null -> {
                            SensesBlock(
                                senses = definition.senses,
                                definitionZh = definition.definitionZh,
                                definitionEn = definition.definitionEn,
                            )
                            if (!definition.exampleEn.isNullOrBlank()) {
                                Spacer(Modifier.height(12.dp))
                                ExampleBlock(
                                    label = "EXAMPLE · 例句",
                                    en = definition.exampleEn,
                                    zh = definition.exampleZh,
                                )
                            }
                            val hasExtras = definition.examTypes.isNotEmpty() ||
                                definition.wordForms.isNotEmpty() ||
                                definition.phrases.isNotEmpty() ||
                                definition.synonyms.isNotEmpty()
                            if (hasExtras) {
                                Spacer(Modifier.height(12.dp))
                                VocabDictionaryExtras(
                                    examTypes = definition.examTypes,
                                    wordForms = definition.wordForms,
                                    phrases = definition.phrases,
                                    synonyms = definition.synonyms,
                                    collapsible = false,
                                )
                            }
                            if (definition.provider == "youdao-online") {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    "释义来自有道在线词典，已缓存到本地。",
                                    style = TechTypography.mono.copy(fontSize = 10.sp),
                                    color = Tech.colors.faint,
                                )
                            }
                        }
                        state.lookupError != null -> Text(
                            state.lookupError,
                            style = TechTypography.body.copy(fontSize = 13.sp, lineHeight = 20.sp),
                            color = Tech.colors.rose,
                        )
                        else -> Text(
                            "词典暂未收录这个词的释义。",
                            style = TechTypography.body.copy(fontSize = 13.sp),
                            color = Tech.colors.muted,
                        )
                    }

                    if (state.context.isNotBlank()) {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "原文语境",
                            style = TechTypography.eyebrow.copy(fontSize = 9.sp),
                            color = Tech.colors.faint,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            state.context,
                            style = TechTypography.body.copy(
                                fontFamily = TechTypography.fontReading,
                                fontSize = 14.sp,
                                lineHeight = 21.sp,
                                fontStyle = FontStyle.Italic,
                            ),
                            color = Tech.colors.inkSoft,
                        )
                    }

                    Spacer(Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .background(Tech.colors.greenSolid, TechShapes.sm)
                            .clickable { onDismiss() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "继续阅读",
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

@Composable
private fun WordAddBanner(
    state: WordLookupState,
    authenticated: Boolean,
    onLogin: () -> Unit,
    onRetryAdd: () -> Unit,
) {
    when (state.addStatus) {
        WordAddStatus.NEEDS_LOGIN -> Column(
            Modifier
                .fillMaxWidth()
                .background(Tech.colors.amberSoft, TechShapes.sm)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "登录后自动加入生词本",
                style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                color = Tech.colors.amberText,
            )
            Text(
                "生词本属于个人学习数据，当前查词不受影响。",
                style = TechTypography.body.copy(fontSize = 12.sp),
                color = Tech.colors.inkSoft,
            )
            Text(
                "去登录",
                style = TechTypography.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                color = Color.White,
                modifier = Modifier
                    .background(Tech.colors.greenSolid, TechShapes.sm)
                    .clickable { onLogin() }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
        WordAddStatus.ADDING -> Row(
            Modifier
                .fillMaxWidth()
                .background(Tech.colors.surface2, TechShapes.sm)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(
                color = Tech.colors.green,
                strokeWidth = 2.dp,
                modifier = Modifier.size(14.dp),
            )
            Text(
                "正在加入生词本…",
                style = TechTypography.body.copy(fontSize = 13.sp),
                color = Tech.colors.muted,
            )
        }
        WordAddStatus.ADDED, WordAddStatus.ALREADY -> Row(
            Modifier
                .fillMaxWidth()
                .background(Tech.colors.greenSoft, TechShapes.sm)
                .border(1.dp, Tech.colors.greenLine, TechShapes.sm)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("✓", color = Tech.colors.green, style = TechTypography.mono)
            Text(
                state.addMessage ?: if (state.addStatus == WordAddStatus.ADDED) {
                    "已加入生词本"
                } else {
                    "这个词已经在生词本里了"
                },
                style = TechTypography.body.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                ),
                color = Tech.colors.green,
            )
        }
        WordAddStatus.ERROR -> Column(
            Modifier
                .fillMaxWidth()
                .background(Tech.colors.roseSoft, TechShapes.sm)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                state.addMessage ?: "加入生词本失败",
                style = TechTypography.body.copy(fontSize = 13.sp),
                color = Tech.colors.rose,
            )
            if (authenticated) {
                Text(
                    "重试加入",
                    style = TechTypography.body.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                    ),
                    color = Tech.colors.green,
                    modifier = Modifier
                        .clickable { onRetryAdd() }
                        .padding(vertical = 2.dp),
                )
            }
        }
        WordAddStatus.IDLE -> Unit
    }
}
