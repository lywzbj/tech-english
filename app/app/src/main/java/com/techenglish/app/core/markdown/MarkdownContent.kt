package com.techenglish.app.core.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableBody
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Document
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlInline
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Markdown → Compose 渲染器（讲义正文 / 试卷材料块 / 解析共用），
 * 对应前端 .prose 排版：标题衬线加粗、blockquote 左绿边、代码块 mono 底色，
 * 表格完整渲染表头与主体、斑马纹、竖线分隔，宽表支持横向滚动。
 */
object MarkdownParser {
    private val parser: Parser = Parser.builder()
        .extensions(listOf(TablesExtension.create()))
        .build()

    fun parse(markdown: String): Document = parser.parse(markdown) as Document
}

/** TOC 条目：anchor 与渲染顺序一致（heading-N）。 */
data class TocEntry(val anchor: String, val text: String, val level: Int)

fun extractToc(markdown: String): List<TocEntry> {
    val out = ArrayList<TocEntry>()
    var counter = 0
    var node: Node? = MarkdownParser.parse(markdown).firstChild
    while (node != null) {
        if (node is Heading) {
            counter++
            out.add(TocEntry("heading-$counter", textOf(node), node.level))
        }
        node = node.next
    }
    return out
}

/** 正文统一行高（15sp / 27sp ≈ 1.8，贴近前端 .prose line-height 1.8）。 */
private val ReadingBody = TechTypography.body.copy(lineHeight = 27.sp)

/** 正文英文单词点按回调：word 为选中的单词，context 为所在块内语境句。 */
private val LocalMarkdownWordClick = compositionLocalOf<((String, String) -> Unit)?> { null }

/** 渲染整篇 markdown；highlightAnchor 命中的标题加绿底（TOC 跳转反馈）；onWordClick 可选启用点词查词。 */
@Composable
fun MarkdownContent(
    markdown: String,
    modifier: Modifier = Modifier,
    highlightAnchor: String? = null,
    highlightTick: Int = 0,
    onWordClick: ((word: String, context: String) -> Unit)? = null,
) {
    val blocks = remember(markdown) {
        val doc = MarkdownParser.parse(markdown)
        val out = ArrayList<Node>()
        var child = doc.firstChild
        while (child != null) {
            out.add(child)
            child = child.next
        }
        out
    }
    val requesters = remember(markdown) {
        val map = HashMap<String, BringIntoViewRequester>()
        var counter = 0
        blocks.forEach { node ->
            if (node is Heading) {
                counter++
                map["heading-$counter"] = BringIntoViewRequester()
            }
        }
        map
    }
    LaunchedEffect(highlightAnchor, highlightTick) {
        if (highlightAnchor != null) {
            requesters[highlightAnchor]?.bringIntoView()
        }
    }
    val latestOnWordClick = rememberUpdatedState(onWordClick)
    val wordClickHandler: ((String, String) -> Unit)? = remember(onWordClick == null) {
        if (onWordClick == null) {
            null
        } else {
            { word: String, context: String ->
                latestOnWordClick.value?.invoke(word, context)
                Unit
            }
        }
    }
    CompositionLocalProvider(LocalMarkdownWordClick provides wordClickHandler) {
        Column(modifier = modifier) {
            var headingCounter = 0
            blocks.forEachIndexed { index, node ->
                // 标题前留更大段距，正文块之间 12dp，接近网页 .prose 的阅读节奏。
                val topGap = when {
                    index == 0 -> 0.dp
                    node is Heading -> when (node.level) {
                        1, 2 -> 20.dp
                        3 -> 16.dp
                        else -> 12.dp
                    }
                    else -> 12.dp
                }
                if (topGap > 0.dp) Spacer(Modifier.height(topGap))
                if (node is Heading) {
                    headingCounter++
                    val anchor = "heading-$headingCounter"
                    RenderBlock(
                        node = node,
                        highlight = highlightAnchor == anchor,
                        requester = requesters[anchor],
                    )
                } else {
                    RenderBlock(node)
                }
            }
        }
    }
}

@Composable
private fun RenderBlock(
    node: Node,
    highlight: Boolean = false,
    requester: BringIntoViewRequester? = null,
) {
    when (node) {
        is Heading -> HeadingBlock(node, highlight, requester)
        is Paragraph -> InlineText(node, ReadingBody)
        is BulletList -> ListBlock(node, ordered = false)
        is OrderedList -> ListBlock(node, ordered = true)
        is BlockQuote -> BlockQuoteBlock(node)
        is FencedCodeBlock -> CodeBlock(node.literal)
        is IndentedCodeBlock -> CodeBlock(node.literal)
        is ThematicBreak -> HorizontalDivider(color = Tech.colors.line)
        is TableBlock -> TableComposable(node)
        else -> InlineText(node, ReadingBody)
    }
}

@Composable
private fun HeadingBlock(
    node: Heading,
    highlight: Boolean,
    requester: BringIntoViewRequester?,
) {
    val style = when (node.level) {
        1 -> TechTypography.pageTitle.copy(fontSize = 28.sp, lineHeight = 36.sp)
        2 -> TechTypography.pageTitle.copy(
            fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold,
        )
        3 -> ReadingBody.copy(
            fontFamily = TechTypography.fontReading,
            fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold,
        )
        4 -> ReadingBody.copy(
            fontFamily = TechTypography.fontReading,
            fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold,
        )
        else -> ReadingBody.copy(
            fontFamily = TechTypography.fontReading,
            fontWeight = FontWeight.SemiBold,
        )
    }
    val text = textOf(node)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (requester != null) Modifier.bringIntoViewRequester(requester)
                else Modifier
            )
            .then(
                if (highlight) Modifier
                    .background(Tech.colors.greenSoft, TechShapes.sm)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
                else Modifier
            ),
    ) {
        WordClickableText(
            text = AnnotatedString(text),
            style = style.copy(fontFamily = TechTypography.fontReading),
            color = Tech.colors.ink,
        )
    }
}

@Composable
private fun InlineText(node: Node, base: TechTextStyle) {
    val annotated = buildAnnotated(node, base, Tech.colors.surface3)
    WordClickableText(
        text = annotated,
        style = base,
        color = Tech.colors.inkSoft,
        modifier = Modifier.fillMaxWidth(),
    )
}

private typealias TechTextStyle = androidx.compose.ui.text.TextStyle

private data class WordHit(val word: String, val start: Int, val end: Int)

private val WORD_PATTERN = Regex("[A-Za-z][A-Za-z'-]*")

/**
 * 正文文本：配置了 onWordClick 时监听点按并通过 TextLayoutResult 定位英文单词。
 * 手势只观察不消费事件，长按选择复制、滚动等原有交互不受影响。
 */
@Composable
private fun WordClickableText(
    text: AnnotatedString,
    style: TechTextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    textAlign: TextAlign? = null,
) {
    val onWordClick = LocalMarkdownWordClick.current
    val plainText = text.text
    val words = remember(plainText) {
        WORD_PATTERN.findAll(plainText).mapNotNull { match ->
            val word = match.value.trim('\'', '-')
            if (word.length < 2) {
                null
            } else {
                WordHit(word, match.range.first, match.range.last + 1)
            }
        }.toList()
    }
    var layoutResult by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    val textModifier = if (onWordClick == null || words.isEmpty()) {
        modifier
    } else {
        modifier.pointerInput(plainText, onWordClick, words) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var tapped = false
                var cancelled = false
                withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null) {
                            cancelled = true
                            break
                        }
                        if (change.changedToUpIgnoreConsumed()) {
                            tapped = true
                            break
                        }
                        if ((change.position - down.position).getDistance() >
                            viewConfiguration.touchSlop
                        ) {
                            cancelled = true
                            break
                        }
                        if (change.isConsumed) {
                            cancelled = true
                            break
                        }
                    }
                }
                if (tapped && !cancelled) {
                    val result = layoutResult
                    if (result != null) {
                        val offset = result.getOffsetForPosition(down.position)
                        val hit = words.firstOrNull { offset in it.start..it.end }
                        if (hit != null) {
                            onWordClick(
                                hit.word,
                                sentenceAround(plainText, hit.start, hit.end),
                            )
                        }
                    }
                }
            }
        }
    }
    Text(
        text = text,
        style = style,
        color = color,
        textAlign = textAlign,
        onTextLayout = { layoutResult = it },
        modifier = textModifier,
    )
}

/** 取单词所在语境句（无标点时截取前后片段），用于生词本语境与查词弹层展示。 */
private fun sentenceAround(text: String, start: Int, end: Int): String {
    var sentenceStart = start
    while (sentenceStart > 0 && start - sentenceStart < 140) {
        val ch = text[sentenceStart - 1]
        if (ch == '.' || ch == '!' || ch == '?' || ch == ';' || ch == '。' || ch == '；') break
        sentenceStart--
    }
    var sentenceEnd = end
    while (sentenceEnd < text.length && sentenceEnd - start < 200) {
        val ch = text[sentenceEnd]
        sentenceEnd++
        if (ch == '.' || ch == '!' || ch == '?') break
    }
    return text.substring(sentenceStart, sentenceEnd)
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(220)
}

@Composable
private fun ListBlock(node: Node, ordered: Boolean) {
    val items = ArrayList<Node>()
    var child = node.firstChild
    while (child != null) {
        items.add(child)
        child = child.next
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEachIndexed { index, item ->
            if (item is ListItem) {
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        if (ordered) "${index + 1}." else "•",
                        style = TechTypography.body.copy(
                            fontFamily = if (ordered) TechTypography.fontMono else TechTypography.fontUi,
                            fontSize = if (ordered) 13.sp else 15.sp,
                            lineHeight = 27.sp,
                            fontWeight = if (ordered) FontWeight.Medium else FontWeight.Bold,
                        ),
                        color = Tech.colors.green,
                        modifier = Modifier.width(24.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        var inner: Node? = item.firstChild
                        while (inner != null) {
                            val innerNode = inner
                            inner = inner.next
                            when (innerNode) {
                                is Paragraph -> InlineText(innerNode, ReadingBody)
                                is BulletList -> ListBlock(innerNode, ordered = false)
                                is OrderedList -> ListBlock(innerNode, ordered = true)
                                is BlockQuote -> BlockQuoteBlock(innerNode)
                                is TableBlock -> TableComposable(innerNode)
                                is Heading -> HeadingBlock(innerNode, false, null)
                                else -> if (textOf(innerNode).isNotBlank()) {
                                    InlineText(innerNode, ReadingBody)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 引用块：左 3px 绿边 + surface2 底，完整渲染块内正文/列表/表格。 */
@Composable
private fun BlockQuoteBlock(node: Node) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .background(Tech.colors.surface2, TechShapes.sm),
    ) {
        Box(
            Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(Tech.colors.green)
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            var child = node.firstChild
            while (child != null) {
                val current = child
                child = child.next
                RenderBlock(current)
            }
        }
    }
}

@Composable
private fun CodeBlock(literal: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TechShapes.sm)
            .background(Tech.colors.surface3, TechShapes.sm),
    ) {
        Text(
            literal.trimEnd(),
            style = TechTypography.mono.copy(fontSize = 13.sp, lineHeight = 20.sp),
            color = Tech.colors.inkSoft,
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(14.dp),
        )
    }
}

// ---- 表格 ----

private data class TableData(
    val rows: List<List<TableCell?>>,
    val headerRowCount: Int,
    val colCount: Int,
    val weights: List<Float>,
)

private fun collectTableRows(parent: Node, into: MutableList<TableRow>) {
    var child = parent.firstChild
    while (child != null) {
        if (child is TableRow) into.add(child)
        child = child.next
    }
}

private fun rowCells(row: TableRow): List<TableCell> {
    val cells = ArrayList<TableCell>()
    var child = row.firstChild
    while (child != null) {
        if (child is TableCell) cells.add(child)
        child = child.next
    }
    return cells
}

private fun readTable(node: TableBlock): TableData {
    val headRows = ArrayList<TableRow>()
    val bodyRows = ArrayList<TableRow>()
    var child = node.firstChild
    while (child != null) {
        when (child) {
            // GFM 表格主体在 TableBody 里，必须拆开收集，否则只剩表头。
            is TableHead -> collectTableRows(child, headRows)
            is TableBody -> collectTableRows(child, bodyRows)
            is TableRow -> bodyRows.add(child)
        }
        child = child.next
    }
    val rawRows = (headRows + bodyRows).map(::rowCells)
    val colCount = rawRows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
    val rows = rawRows.map { cells -> List(colCount) { index -> cells.getOrNull(index) } }
    val weights = (0 until colCount).map { col ->
        var maxUnits = 6
        rows.forEach { row ->
            val cell = row[col] ?: return@forEach
            val units = displayUnits(textOf(cell))
            if (units > maxUnits) maxUnits = units
        }
        maxUnits.coerceIn(8, 56).toFloat()
    }
    return TableData(rows, headRows.size, colCount, weights)
}

/** 粗略估算文本显示宽度：CJK/全角字符按 2 个单位，ASCII 按 1 个单位。 */
private fun displayUnits(text: String): Int {
    var units = 0
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        i += Character.charCount(cp)
        units += when {
            Character.isWhitespace(cp) -> 1
            cp >= 0x2E80 -> 2
            else -> 1
        }
    }
    return units
}

@Composable
private fun TableComposable(node: TableBlock) {
    val table = remember(node) { readTable(node) }
    if (table.rows.isEmpty()) return
    val c = Tech.colors
    val scrollState = rememberScrollState()

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val available = maxWidth
        val colCount = table.colCount
        val totalWeight = table.weights.sum().coerceAtLeast(1f)
        // 列少时按可用宽度铺满并自动分配列宽；列多或屏幕太窄时改为逐列定宽横向滚动，
        // 避免把每列挤成两三个字一行。
        val minCol = 76.dp
        val fit = available >= minCol * colCount.toFloat()
        val colWidths: List<Dp>
        val tableWidth: Dp
        if (fit) {
            val extra = available - minCol * colCount.toFloat()
            colWidths = table.weights.map { weight ->
                minCol + extra * (weight / totalWeight)
            }
            tableWidth = available
        } else {
            colWidths = table.weights.map { weight ->
                (20.dp + (weight * 6.2f).dp).coerceIn(84.dp, 200.dp)
            }
            tableWidth = colWidths.fold(0.dp) { acc, width -> acc + width }
        }
        val scrollable = tableWidth > available
        val cellStyle = TechTypography.body.copy(fontSize = 14.sp, lineHeight = 21.sp)

        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(TechShapes.sm)
                    .background(c.surface, TechShapes.sm)
                    .border(1.dp, c.line, TechShapes.sm),
            ) {
                Column(Modifier.horizontalScroll(scrollState)) {
                    table.rows.forEachIndexed { rowIndex, row ->
                        val isHeader = rowIndex < table.headerRowCount
                        val bodyIndex = rowIndex - table.headerRowCount
                        val rowBackground = when {
                            isHeader -> c.surface2
                            bodyIndex >= 0 && bodyIndex % 2 == 1 -> c.surface2
                            else -> c.surface
                        }
                        Row(
                            modifier = Modifier
                                .width(tableWidth)
                                .height(IntrinsicSize.Min)
                                .background(rowBackground),
                        ) {
                            colWidths.forEachIndexed { colIndex, colWidth ->
                                val cell = row.getOrNull(colIndex)
                                val textAlign = when (cell?.alignment) {
                                    TableCell.Alignment.CENTER -> TextAlign.Center
                                    TableCell.Alignment.RIGHT -> TextAlign.End
                                    else -> TextAlign.Start
                                }
                                Box(
                                    modifier = Modifier
                                        .width(colWidth)
                                        .fillMaxHeight()
                                        .drawBehind {
                                            if (colIndex < colCount - 1) {
                                                val stroke = 1.dp.toPx()
                                                drawRect(
                                                    color = c.line,
                                                    topLeft = Offset(size.width - stroke, 0f),
                                                    size = Size(stroke, size.height),
                                                )
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 9.dp),
                                ) {
                                    if (cell != null) {
                                        WordClickableText(
                                            text = buildAnnotated(cell, cellStyle, c.surface3),
                                            style = cellStyle.copy(
                                                fontWeight = if (isHeader) {
                                                    FontWeight.SemiBold
                                                } else {
                                                    FontWeight.Normal
                                                },
                                            ),
                                            color = if (isHeader) c.ink else c.inkSoft,
                                            textAlign = textAlign,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }
                        if (rowIndex < table.rows.lastIndex) {
                            HorizontalDivider(color = c.line, thickness = 0.5.dp)
                        }
                    }
                }
            }
            if (scrollable) {
                Spacer(Modifier.height(5.dp))
                Text(
                    "左右滑动查看完整表格 →",
                    style = TechTypography.body.copy(fontSize = 11.sp, lineHeight = 16.sp),
                    color = c.faint,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** 行内样式：粗体/斜体/行内代码 → SpanStyle。 */
private fun buildAnnotated(node: Node, base: TechTextStyle, codeBg: Color): AnnotatedString {
    return buildAnnotatedString {
        appendInline(node, base, codeBg)
    }
}

private fun AnnotatedString.Builder.appendInline(node: Node, base: TechTextStyle, codeBg: Color) {
    when (node) {
        is Text -> append(node.literal)
        is SoftLineBreak -> append(' ')
        is HardLineBreak -> append('\n')
        is Code -> {
            pushStyle(
                SpanStyle(
                    fontFamily = FontFamily.Monospace,
                    background = codeBg,
                )
            )
            append(node.literal)
            pop()
        }
        is StrongEmphasis -> {
            pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
            appendChildren(node, base, codeBg)
            pop()
        }
        is Emphasis -> {
            pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
            appendChildren(node, base, codeBg)
            pop()
        }
        is Link -> {
            // 讲义暂不内嵌外链点击，保留链接文字即可。
            if (node.firstChild != null) appendChildren(node, base, codeBg) else append(node.destination)
        }
        is HtmlInline -> if (node.literal.equals("<br>", ignoreCase = true) ||
            node.literal.equals("<br/>", ignoreCase = true) ||
            node.literal.equals("<br />", ignoreCase = true)
        ) append('\n') else append(node.literal)
        else -> appendChildren(node, base, codeBg)
    }
}

private fun AnnotatedString.Builder.appendChildren(node: Node, base: TechTextStyle, codeBg: Color) {
    var child = node.firstChild
    while (child != null) {
        appendInline(child, base, codeBg)
        child = child.next
    }
}

internal fun textOf(node: Node): String {
    val sb = StringBuilder()
    var child = node.firstChild
    while (child != null) {
        when (child) {
            is Text -> sb.append(child.literal)
            is Code -> sb.append(child.literal)
            is SoftLineBreak -> sb.append(' ')
            is HardLineBreak -> sb.append('\n')
            is HtmlInline -> sb.append(child.literal)
            else -> sb.append(textOf(child))
        }
        child = child.next
    }
    return sb.toString()
}
