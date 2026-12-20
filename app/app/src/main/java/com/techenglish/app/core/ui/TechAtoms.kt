package com.techenglish.app.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.techenglish.app.core.theme.Tech
import com.techenglish.app.core.theme.TechShapes
import com.techenglish.app.core.theme.TechTypography

/** 前端 .card：边框 + 圆角 16 + surface 底 + 浅阴影。 */
@Composable
fun TechCard(
    modifier: Modifier = Modifier,
    background: Color = Tech.colors.surface,
    shape: RoundedCornerShape = TechShapes.md,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .background(background, shape)
            .border(1.dp, Tech.colors.line, shape)
    ) {
        content()
    }
}

/** 前端 .pill：全圆角小标签。tone 对应 .pill.green/.amber/.blue 等修饰。 */
enum class PillTone { GREEN, AMBER, ROSE, BLUE, PLAIN }

@Composable
fun TechPill(
    text: String,
    modifier: Modifier = Modifier,
    tone: PillTone = PillTone.GREEN,
) {
    val c = Tech.colors
    val (bg, fg) = when (tone) {
        PillTone.GREEN -> c.greenSoft to c.green
        PillTone.AMBER -> c.amberSoft to c.amberText
        PillTone.ROSE -> c.roseSoft to c.rose
        PillTone.BLUE -> c.blueSoft to c.blue
        PillTone.PLAIN -> c.surface3 to c.muted
    }
    Text(
        text = text,
        style = TechTypography.eyebrow,
        color = fg,
        modifier = modifier
            .background(bg, TechShapes.pill)
            .border(
                1.dp,
                if (tone == PillTone.PLAIN) Tech.colors.line else Color.Transparent,
                TechShapes.pill,
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

/** 前端 .eyebrow：11px 大写字距绿色小标。 */
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = TechTypography.eyebrow,
        color = Tech.colors.green,
        modifier = modifier,
    )
}

/** 前端 .empty：虚线边框空态卡。 */
@Composable
fun TechEmpty(message: String, modifier: Modifier = Modifier, hint: String? = null) {
    TechCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 26.dp),
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = message,
                style = TechTypography.body,
                color = Tech.colors.muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            if (hint != null) {
                Text(
                    text = hint,
                    style = TechTypography.body,
                    color = Tech.colors.faint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** 侧边栏/hero 的深绿纵向渐变（--side-1 → --side-3），在组合内取当前主题色。 */
@Composable
fun techSideGradient(): Brush {
    val c = Tech.colors
    return Brush.verticalGradient(listOf(c.side1, c.side2, c.side3))
}
