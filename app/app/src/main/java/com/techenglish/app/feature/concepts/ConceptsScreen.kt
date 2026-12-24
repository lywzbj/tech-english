package com.techenglish.app.feature.concepts

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.techenglish.app.core.db.ConceptNodeEntity
import com.techenglish.app.core.markdown.MarkdownContent
import com.techenglish.app.core.markdown.TocEntry
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import com.techenglish.app.core.ui.Eyebrow
import com.techenglish.app.core.ui.PillTone
import com.techenglish.app.core.ui.TechCard
import com.techenglish.app.core.ui.TechEmpty
import com.techenglish.app.core.ui.TechPill

/**
 * 概念知识页：树列表（点目录展开、点知识节点整行进讲义）+ 讲义阅读（TOC 底部弹层）。
 */
@Composable
fun ConceptsRoute(
    authenticated: Boolean = false,
    onLogin: () -> Unit = {},
    onOpenSync: () -> Unit = {},
) {
    val vm: ConceptsViewModel = viewModel()
    val practiceVm: ConceptPracticeViewModel = viewModel()
    val nodes by vm.nodes.collectAsState()
    val study by vm.study.collectAsState()
    val practice by practiceVm.state.collectAsState()

    // 展开状态与滚动位置放在路由层：进讲义/练习再返回时仍停留在原来的位置。
    var expandedIds by remember { mutableStateOf(setOf<Long>()) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val studyScroll = rememberScrollState()

    LaunchedEffect(study.node?.id) {
        if (study.node != null) studyScroll.scrollTo(0)
    }

    if (practice !is ConceptPracticeState.Closed) {
        ConceptPracticeScreen(practiceVm, practice)
        return
    }

    if (study.node != null) {
        StudyScreen(
            node = study.node!!,
            toc = study.toc,
            focusAnchor = study.focusAnchor,
            focusTick = study.focusTick,
            scrollState = studyScroll,
            onBack = { vm.closeStudy() },
            onTocPick = { vm.focusHeading(it) },
            onPractice = {
                if (!authenticated) {
                    onLogin()
                } else {
                    practiceVm.open(study.node!!.id, study.node!!.name)
                }
            },
        )
        return
    }

    if (nodes.isEmpty()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Spacer(Modifier.height(30.dp))
            TechEmpty(
                "概念知识还没有同步到本地",
                hint = "首次进入会自动从服务器拉取；若失败，请检查服务器 IP 与端口后重试",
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
                Text("去同步设置", color = androidx.compose.ui.graphics.Color.White)
            }
        }
        return
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Eyebrow("LEARN · 概念知识树")
                Text("概念知识", style = TechTypography.pageTitle, color = Tech.colors.ink)
            }
            TechPill("${nodes.size} 个节点")
        }
        TreeList(
            nodes = nodes,
            listState = listState,
            expandedState = expandedIds,
            onToggle = { id ->
                expandedIds = if (id in expandedIds) expandedIds - id else expandedIds + id
            },
            onOpenStudy = { vm.openStudy(it) },
        )
    }
}

@Composable
private fun TreeList(
    nodes: List<ConceptNodeEntity>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    expandedState: Set<Long>,
    onToggle: (Long) -> Unit,
    onOpenStudy: (Long) -> Unit,
) {
    LazyColumn(
        state = listState,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 20.dp, end = 20.dp, bottom = 30.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 顶层节点 = parentId 为空或指向根行。
        val top = nodes.filter { it.parentId == null || it.depth == 1 }
        items(top, key = { it.id }) { node ->
            TreeNodeRow(
                node = node,
                allNodes = nodes,
                expandedState = expandedState,
                onToggle = onToggle,
                onOpenStudy = onOpenStudy,
            )
        }
    }
}

@Composable
private fun TreeNodeRow(
    node: ConceptNodeEntity,
    allNodes: List<ConceptNodeEntity>,
    expandedState: Set<Long>,
    onToggle: (Long) -> Unit,
    onOpenStudy: (Long) -> Unit,
) {
    val children = allNodes.filter { it.parentId == node.id }
    val hasChildren = children.isNotEmpty()
    val expanded = node.id in expandedState
    val isKnowledge = node.nodeType == "KNOWLEDGE"
    val hasLecture = !node.contentMd.isNullOrBlank()

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Tech.colors.surface, TechShapes.sm)
                .clickable {
                    // 知识节点整行直接进讲义；目录节点整行展开/收起。
                    if (isKnowledge) onOpenStudy(node.id)
                    else if (hasChildren) onToggle(node.id)
                }
                .padding(start = 14.dp, end = if (hasChildren) 4.dp else 14.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isKnowledge) Icons.Filled.MenuBook else Icons.Filled.Folder,
                contentDescription = node.nodeType,
                tint = if (isKnowledge) Tech.colors.green else Tech.colors.muted,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                node.name,
                style = TechTypography.body.copy(
                    fontFamily = if (isKnowledge) TechTypography.fontReading else TechTypography.fontUi,
                    fontSize = 16.sp,
                ),
                color = if (isKnowledge) Tech.colors.ink else Tech.colors.inkSoft,
                modifier = Modifier.weight(1f),
            )
            if (isKnowledge) {
                TechPill(
                    if (hasLecture) "讲义" else "待补充",
                    tone = if (hasLecture) PillTone.GREEN else PillTone.PLAIN,
                )
                if (hasChildren) Spacer(Modifier.width(4.dp))
            }
            if (hasChildren) {
                // 独立展开/收起按钮：知识节点带子章节时也能进入它自己的讲义。
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clickable { onToggle(node.id) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (expanded) "收起" else "展开",
                        tint = Tech.colors.faint,
                    )
                }
            }
        }
        if (expanded) {
            children.sortedBy { it.sortOrder }.forEachIndexed { index, child ->
                Box(Modifier.padding(start = 16.dp, top = if (index == 0) 8.dp else 0.dp)) {
                    TreeNodeRow(child, allNodes, expandedState, onToggle, onOpenStudy)
                }
            }
        }
    }
}

/**
 * 讲义阅读页（复刻 ConceptStudyView：衬线大标题 + mono meta + .prose 正文 + TOC 底部弹层）。
 */
@Composable
fun StudyScreen(
    node: ConceptNodeEntity,
    toc: List<TocEntry>,
    focusAnchor: String?,
    focusTick: Int,
    scrollState: ScrollState = rememberScrollState(),
    onBack: () -> Unit,
    onTocPick: (String) -> Unit,
    onPractice: (() -> Unit)? = null,
) {
    var tocOpen by remember { mutableStateOf(false) }
    val hasLecture = !node.contentMd.isNullOrBlank()

    BackHandler {
        if (tocOpen) tocOpen = false else onBack()
    }

    Box(Modifier.fillMaxSize().background(Tech.colors.bg)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            // 顶部返回/目录栏固定，长讲义滚动时也能随时返回或跳转。
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "‹ 概念知识",
                    color = Tech.colors.green,
                    style = TechTypography.body,
                    modifier = Modifier.clickable { onBack() },
                )
                Spacer(Modifier.weight(1f))
                if (hasLecture && onPractice != null) {
                    Text(
                        "练习",
                        color = Tech.colors.green,
                        style = TechTypography.body,
                        modifier = Modifier.clickable { onPractice() },
                    )
                }
                if (hasLecture && onPractice != null && toc.isNotEmpty()) {
                    Spacer(Modifier.width(14.dp))
                }
                if (toc.isNotEmpty()) {
                    Text(
                        "目录",
                        color = Tech.colors.green,
                        style = TechTypography.body,
                        modifier = Modifier.clickable { tocOpen = !tocOpen },
                    )
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(scrollState),
            ) {
                TechCard(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 20.dp)) {
                        Eyebrow("KNOWLEDGE · 讲义")
                        Text(
                            node.name,
                            style = TechTypography.pageTitle.copy(fontSize = 28.sp, lineHeight = 38.sp),
                            color = Tech.colors.ink,
                        )
                        if (hasLecture) {
                            Spacer(Modifier.height(6.dp))
                            val updated = node.updatedAt.take(10)
                            Text(
                                (if (updated.isNotBlank()) "更新 $updated · " else "") +
                                    "${node.contentMd.orEmpty().length} 字符",
                                style = TechTypography.mono.copy(fontSize = 10.sp),
                                color = Tech.colors.faint,
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        if (hasLecture) {
                            MarkdownContent(
                                markdown = node.contentMd.orEmpty(),
                                highlightAnchor = focusAnchor,
                                highlightTick = focusTick,
                            )
                        } else {
                            Text(
                                "该知识点暂时还没有讲义内容。",
                                style = TechTypography.body,
                                color = Tech.colors.muted,
                            )
                            if (!node.summary.isNullOrBlank()) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    node.summary,
                                    style = TechTypography.body,
                                    color = Tech.colors.inkSoft,
                                )
                            }
                        }
                    }
                }
                if (hasLecture && onPractice != null) {
                    Spacer(Modifier.height(14.dp))
                    TechCard(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clickable { onPractice() },
                    ) {
                        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                            Eyebrow("QUICK PRACTICE · 随堂速练")
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "读完这一节，练几道题",
                                style = TechTypography.body.copy(
                                    fontFamily = TechTypography.fontReading,
                                    fontSize = 17.sp,
                                ),
                                color = Tech.colors.ink,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "AI 根据本讲义出 5–20 道选择/判断题，帮助巩固记忆 ›",
                                style = TechTypography.body.copy(fontSize = 13.sp),
                                color = Tech.colors.muted,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(40.dp))
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = tocOpen,
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            TechCard(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                shape = TechShapes.lg,
            ) {
                Column(
                    Modifier
                        .padding(20.dp)
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Eyebrow("本页目录")
                        Spacer(Modifier.weight(1f))
                        Text(
                            "收起",
                            style = TechTypography.eyebrow,
                            color = Tech.colors.muted,
                            modifier = Modifier.clickable { tocOpen = false },
                        )
                    }
                    toc.forEach { entry ->
                        Text(
                            entry.text,
                            style = TechTypography.body,
                            color = Tech.colors.inkSoft,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onTocPick(entry.anchor)
                                    tocOpen = false
                                }
                                .padding(start = 14.dp * (entry.level - 1).coerceIn(0, 3)),
                        )
                    }
                }
            }
        }
    }
}
