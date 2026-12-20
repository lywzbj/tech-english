package com.techenglish.app.core.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography
import org.commonmark.ext.gfm.tables.TableBlock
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

/**
 * Markdown → Compose 渲染器（讲义正文 / 试卷材料块 / 解析共用），
 * 对应前端 .prose 排版：标题衬线加粗、blockquote 左绿边、代码块 mono 底色。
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

/** 渲染整篇 markdown；highlightAnchor 命中的标题加绿底（TOC 跳转反馈）。 */
@Composable
fun MarkdownContent(
    markdown: String,
    modifier: Modifier = Modifier,
    highlightAnchor: String? = null,
    highlightTick: Int = 0,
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
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        var headingCounter = 0
        blocks.forEach { node ->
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

@Composable
private fun RenderBlock(
    node: Node,
    highlight: Boolean = false,
    requester: BringIntoViewRequester? = null,
) {
    when (node) {
        is Heading -> HeadingBlock(node, highlight, requester)
        is Paragraph -> InlineText(node, TechTypography.body.copy(lineHeight = 26.sp))
        is BulletList -> ListBlock(node, ordered = false)
        is OrderedList -> ListBlock(node, ordered = true)
        is BlockQuote -> BlockQuoteBlock(node)
        is FencedCodeBlock -> CodeBlock(node.literal)
        is IndentedCodeBlock -> CodeBlock(node.literal)
        is ThematicBreak -> HorizontalDivider(color = Tech.colors.line)
        is TableBlock -> TableComposable(node)
        else -> InlineText(node, TechTypography.body)
    }
}

@Composable
private fun HeadingBlock(
    node: Heading,
    highlight: Boolean,
    requester: BringIntoViewRequester?,
) {
    val style = when (node.level) {
        1 -> TechTypography.pageTitle
        2 -> TechTypography.pageTitle.copy(fontSize = 24.sp, lineHeight = 32.sp)
        3 -> TechTypography.body.copy(fontSize = 19.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
        else -> TechTypography.body.copy(fontWeight = FontWeight.Bold)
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
        Text(
            text,
            style = style.copy(fontFamily = TechTypography.fontReading),
            color = Tech.colors.ink,
        )
    }
}

@Composable
private fun InlineText(node: Node, base: TechTextStyle) {
    val annotated = buildAnnotated(node, base, Tech.colors.surface3)
    Text(
        text = annotated,
        color = Tech.colors.inkSoft,
        modifier = Modifier.fillMaxWidth(),
    )
}

private typealias TechTextStyle = androidx.compose.ui.text.TextStyle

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
                Row {
                    Text(
                        if (ordered) "${index + 1}." else "•",
                        style = TechTypography.mono,
                        color = Tech.colors.green,
                        modifier = Modifier.width(28.dp),
                    )
                    Column(Modifier.fillMaxWidth()) {
                        var inner: Node? = item.firstChild
                        while (inner != null) {
                            val innerNode = inner
                            inner = inner.next
                            when (innerNode) {
                                is Paragraph -> InlineText(innerNode, TechTypography.body)
                                is BulletList -> ListBlock(innerNode, ordered = false)
                                is OrderedList -> ListBlock(innerNode, ordered = true)
                                else -> if (textOf(innerNode).isNotBlank()) {
                                    InlineText(innerNode, TechTypography.body)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 引用块：左 3px 绿边 + soft 底，完整渲染块内正文/列表/表格。 */
@Composable
private fun BlockQuoteBlock(node: Node) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .background(Tech.colors.greenSoft, TechShapes.sm),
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
                .padding(horizontal = 12.dp, vertical = 10.dp),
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
            .background(Tech.colors.surface3, TechShapes.sm),
    ) {
        Text(
            literal.trimEnd(),
            style = TechTypography.mono.copy(fontSize = 13.sp, lineHeight = 20.sp),
            color = Tech.colors.inkSoft,
            modifier = Modifier.padding(14.dp),
        )
    }
}

@Composable
private fun TableComposable(node: TableBlock) {
    val rows = ArrayList<TableRow>()
    var child = node.firstChild
    while (child != null) {
        when (child) {
            is TableHead -> {
                var row = child.firstChild
                while (row != null) {
                    if (row is TableRow) rows.add(row)
                    row = row.next
                }
            }
            is TableRow -> rows.add(child)
        }
        child = child.next
    }
    if (rows.isEmpty()) return

    val maxCols = rows.maxOf { row ->
        var count = 0
        var cell = row.firstChild
        while (cell != null) {
            if (cell is TableCell) count++
            cell = cell.next
        }
        count
    }.coerceAtLeast(1)
    // 3 列内按可用宽度铺满；列数更多时固定列宽并横向滚动，避免挤成一列字。
    val cellWidth = if (maxCols <= 3) 100.dp else 96.dp
    val scrollState = rememberScrollState()
    val header = node.firstChild is TableHead

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Tech.colors.surface, TechShapes.sm)
            .border(1.dp, Tech.colors.line, TechShapes.sm)
            .horizontalScroll(scrollState),
    ) {
        rows.forEachIndexed { rowIndex, row ->
            val isHeader = header && rowIndex == 0
            Row(
                modifier = Modifier.background(
                    if (isHeader) Tech.colors.surface2 else Color.Transparent
                ),
            ) {
                var cell = row.firstChild
                while (cell != null) {
                    if (cell is TableCell) {
                        val style = TechTypography.body.copy(
                            lineHeight = 22.sp,
                            fontWeight = if (isHeader) FontWeight.SemiBold else null,
                        )
                        Text(
                            text = buildAnnotated(cell, style, Tech.colors.surface3),
                            style = style,
                            color = Tech.colors.inkSoft,
                            modifier = Modifier
                                .width(cellWidth)
                                .padding(10.dp),
                        )
                    }
                    cell = cell.next
                }
            }
            if (rowIndex < rows.lastIndex) {
                HorizontalDivider(color = Tech.colors.line, thickness = 0.5.dp)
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
        is HtmlInline -> append(node.literal)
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
            is HtmlInline -> sb.append(child.literal)
            else -> sb.append(textOf(child))
        }
        child = child.next
    }
    return sb.toString()
}
