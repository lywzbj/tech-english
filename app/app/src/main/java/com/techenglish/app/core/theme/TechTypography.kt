package com.techenglish.app.core.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 版式与形状令牌。前端三字体栈在安卓上的对应：
 * - fontUi（Inter/PingFang）→ 系统默认无衬线（SansSerif）
 * - fontReading（Iowan/Palatino 衬线）→ Serif —— 大标题、词头、题目正文
 * - fontMono（JetBrains Mono）→ Monospace —— 题号、音标、计时器
 */
object TechTypography {
    val fontUi: FontFamily = FontFamily.SansSerif
    val fontReading: FontFamily = FontFamily.Serif
    val fontMono: FontFamily = FontFamily.Monospace

    /** eyebrow：11px 大写 letter-spacing 0.16em 绿色小标。 */
    val eyebrow = TextStyle(
        fontFamily = fontUi, fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp, letterSpacing = 1.8.sp,
    )

    /** 正文（body 15px/1.6）。 */
    val body = TextStyle(fontFamily = fontUi, fontSize = 15.sp, lineHeight = 24.sp)

    /** 题干/阅读正文（14px/1.6，reading 衬线）。 */
    val question = TextStyle(fontFamily = fontReading, fontSize = 14.sp, lineHeight = 22.sp)

    /** 页面大标题（衬线）。 */
    val pageTitle = TextStyle(
        fontFamily = fontReading, fontWeight = FontWeight.Bold,
        fontSize = 30.sp, lineHeight = 38.sp,
    )

    /** hero 大标题（衬线，查词页「查一个词.」）。 */
    val hero = TextStyle(
        fontFamily = fontReading, fontWeight = FontWeight.Bold,
        fontSize = 52.sp, lineHeight = 62.sp,
    )

    /** 词头（衬线）。 */
    val wordHead = TextStyle(
        fontFamily = fontReading, fontWeight = FontWeight.Bold,
        fontSize = 42.sp, lineHeight = 52.sp,
    )

    /** 计时器/题号（mono）。 */
    val mono = TextStyle(
        fontFamily = fontMono, fontWeight = FontWeight.Medium,
        fontSize = 16.sp, letterSpacing = 0.5.sp,
    )

    /** 音标（mono，绿色）。 */
    val phonetic = TextStyle(fontFamily = fontMono, fontSize = 15.sp)
}

/** 圆角令牌：10 / 16 / 24 / pill。 */
object TechShapes {
    val sm = RoundedCornerShape(10.dp)
    val md = RoundedCornerShape(16.dp)
    val lg = RoundedCornerShape(24.dp)
    val xl = RoundedCornerShape(26.dp) // 登录表单卡
    val pill = RoundedCornerShape(999.dp)
}

internal val LocalTechColors = staticCompositionLocalOf { LightTechColors }
internal val LocalDarkTheme = staticCompositionLocalOf { false }

/** 组件侧统一取色入口，等价于 CSS var(--green) 这类引用。 */
object Tech {
    val colors: TechColors
        @Composable get() = LocalTechColors.current
    val dark: Boolean
        @Composable get() = LocalDarkTheme.current
}
