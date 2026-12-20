package com.techenglish.app.core.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * 前端样式令牌的安卓映射（frontend/src/styles/main.css 三套主题：
 * light / sepia / night）。组件一律引用这里的语义令牌，不硬编码色值——
 * 与前端 "New colors must be added as tokens here" 的约定一致。
 */
@Immutable
data class TechColors(
    val bg: Color,
    val bgDeep: Color,
    val surface: Color,
    val surface2: Color,
    val surface3: Color,
    val ink: Color,
    val inkSoft: Color,
    val muted: Color,
    val faint: Color,
    val line: Color,
    val lineStrong: Color,
    val green: Color,
    val green2: Color,
    val green3: Color,
    val greenSolid: Color,
    val greenSolidHover: Color,
    val greenSolidActive: Color,
    val greenSoft: Color,
    val greenLine: Color,
    val amber: Color,
    val amberSoft: Color,
    val amberLine: Color,
    val amberText: Color,
    val rose: Color,
    val roseSoft: Color,
    val roseLine: Color,
    val blue: Color,
    val blueSoft: Color,
    val blueLine: Color,
    val washA: Color,
    val washB: Color,
    val hero1: Color,
    val hero2: Color,
    val hero3: Color,
    val heroInk: Color,
    val heroKicker: Color,
    val heroChip: Color,
    val side1: Color,
    val side2: Color,
    val side3: Color,
    val sideInk: Color,
    val selection: Color,
) {
    /** 判分绿：正确项的图标与得分（对应 green-2）。 */
    val correct: Color get() = green2
    /** 判分玫红：错误项边框与图标。 */
    val wrong: Color get() = rose
}

/** light 主题（html[data-theme='light']）。 */
val LightTechColors = TechColors(
    bg = Color(0xFFF4F6F4), bgDeep = Color(0xFFE9ECE9),
    surface = Color(0xFFFFFFFF), surface2 = Color(0xFFF6F8F6), surface3 = Color(0xFFEDF1ED),
    ink = Color(0xFF1E2B23), inkSoft = Color(0xFF3F4C43), muted = Color(0xFF67746A),
    faint = Color(0xFF97A199), line = Color(0xFFE3E7E3), lineStrong = Color(0xFFCFD6CF),
    green = Color(0xFF245C43), green2 = Color(0xFF3B7A5B), green3 = Color(0xFFDCEBE2),
    greenSolid = Color(0xFF245C43), greenSolidHover = Color(0xFF3B7A5B),
    greenSolidActive = Color(0xFF1A4632),
    greenSoft = Color(0xFFE7F0EA), greenLine = Color(0xFFB8D3C2),
    amber = Color(0xFFC97838), amberSoft = Color(0xFFF7E7D7), amberLine = Color(0xFFE5CFB7),
    amberText = Color(0xFF8D4D1D),
    rose = Color(0xFFB35D58), roseSoft = Color(0xFFF9EDEB), roseLine = Color(0xFFE0BDB9),
    blue = Color(0xFF446B88), blueSoft = Color(0xFFE9F1F6), blueLine = Color(0xFFB7CADE),
    washA = Color(0xFFF2F7F3), washB = Color(0xFFFBFCFA),
    hero1 = Color(0xFF1E4431), hero2 = Color(0xFF163124), hero3 = Color(0xFF12261C),
    heroInk = Color(0xFFEEF5EF), heroKicker = Color(0xFFA8C8B3), heroChip = Color(0xFFC6DDCD),
    side1 = Color(0xFF1B3528), side2 = Color(0xFF162A20), side3 = Color(0xFF12231B),
    sideInk = Color(0xFFEEF5EF),
    selection = Color(0xFFCFE3D7),
)

/** sepia 主题（html[data-theme='sepia']）。 */
val SepiaTechColors = TechColors(
    bg = Color(0xFFF3ECD8), bgDeep = Color(0xFFE9DFC2),
    surface = Color(0xFFFBF6E7), surface2 = Color(0xFFF6EED9), surface3 = Color(0xFFECE1C4),
    ink = Color(0xFF2E3426), inkSoft = Color(0xFF4D4A35), muted = Color(0xFF6F6B52),
    faint = Color(0xFFA29D82), line = Color(0xFFE2D8B8), lineStrong = Color(0xFFCFC39B),
    green = Color(0xFF35684D), green2 = Color(0xFF4C7F60), green3 = Color(0xFFE4E8CC),
    greenSolid = Color(0xFF5F7140), greenSolidHover = Color(0xFF74894F),
    greenSolidActive = Color(0xFF4A5A30),
    greenSoft = Color(0xFFEAEDCF), greenLine = Color(0xFFC5C39A),
    amber = Color(0xFFB06F34), amberSoft = Color(0xFFF0DFBD), amberLine = Color(0xFFDDC49A),
    amberText = Color(0xFF7C4A17),
    rose = Color(0xFFA85850), roseSoft = Color(0xFFF3E2CD), roseLine = Color(0xFFDDC0A8),
    blue = Color(0xFF4D6F84), blueSoft = Color(0xFFECEBD2), blueLine = Color(0xFFC8C6A4),
    washA = Color(0xFFF4EED7), washB = Color(0xFFFDF8E8),
    hero1 = Color(0xFF4D4527), hero2 = Color(0xFF3D351E), hero3 = Color(0xFF2F2816),
    heroInk = Color(0xFFF7F1DE), heroKicker = Color(0xFFDCC084), heroChip = Color(0xFFEAD9AE),
    side1 = Color(0xFF423A24), side2 = Color(0xFF352E1C), side3 = Color(0xFF292315),
    sideInk = Color(0xFFF4ECD8),
    selection = Color(0xFFE7DCAC),
)

/** night 主题（html[data-theme='night']）：文字强调绿与按钮实心绿是两个令牌。 */
val NightTechColors = TechColors(
    bg = Color(0xFF101310), bgDeep = Color(0xFF0A0C0A),
    surface = Color(0xFF1A1E1B), surface2 = Color(0xFF212622), surface3 = Color(0xFF2A302B),
    ink = Color(0xFFE9EDE9), inkSoft = Color(0xFFCCD3CD), muted = Color(0xFF99A29A),
    faint = Color(0xFF6E776F), line = Color(0xFF2F3630), lineStrong = Color(0xFF414A43),
    green = Color(0xFF83C5A1), green2 = Color(0xFF6CB189), green3 = Color(0xFF22392C),
    greenSolid = Color(0xFF2E6B4E), greenSolidHover = Color(0xFF3D8561),
    greenSolidActive = Color(0xFF245239),
    greenSoft = Color(0xFF21362A), greenLine = Color(0xFF3C5849),
    amber = Color(0xFFDFA063), amberSoft = Color(0xFF33281A), amberLine = Color(0xFF57432A),
    amberText = Color(0xFFE2A86B),
    rose = Color(0xFFE09A94), roseSoft = Color(0xFF372421), roseLine = Color(0xFF5C3A35),
    blue = Color(0xFF93BDD9), blueSoft = Color(0xFF1F2C36), blueLine = Color(0xFF35505F),
    washA = Color(0xFF22302A), washB = Color(0xFF242A25),
    hero1 = Color(0xFF1F2B23), hero2 = Color(0xFF19231C), hero3 = Color(0xFF141C16),
    heroInk = Color(0xFFE4EAE4), heroKicker = Color(0xFF8FD0AB), heroChip = Color(0xFFB5DCC4),
    side1 = Color(0xFF1A211B), side2 = Color(0xFF151A16), side3 = Color(0xFF11150F),
    sideInk = Color(0xFFE6EBE6),
    selection = Color(0xFF33543F),
)

/** 语义令牌 → Material3 ColorScheme（让 M3 组件吃同一套品牌色）。 */
fun techColorScheme(colors: TechColors, dark: Boolean): ColorScheme {
    return if (dark) darkColorScheme(
        primary = colors.green,
        onPrimary = Color(0xFF101310),
        primaryContainer = colors.greenSoft,
        onPrimaryContainer = colors.green,
        secondary = colors.green2,
        onSecondary = Color(0xFF101310),
        secondaryContainer = colors.surface3,
        onSecondaryContainer = colors.inkSoft,
        tertiary = colors.blue,
        onTertiary = Color(0xFF101310),
        background = colors.bg,
        onBackground = colors.ink,
        surface = colors.surface,
        onSurface = colors.ink,
        surfaceVariant = colors.surface2,
        onSurfaceVariant = colors.muted,
        outline = colors.line,
        outlineVariant = colors.line,
        error = colors.rose,
        onError = Color(0xFFFFFFFF),
        errorContainer = colors.roseSoft,
        onErrorContainer = colors.rose,
        surfaceContainer = colors.surface,
        surfaceContainerHigh = colors.surface2,
        surfaceContainerHighest = colors.surface3,
    ) else lightColorScheme(
        primary = colors.greenSolid,
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = colors.greenSoft,
        onPrimaryContainer = colors.green,
        secondary = colors.green2,
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = colors.greenSoft,
        onSecondaryContainer = colors.green,
        tertiary = colors.blue,
        onTertiary = Color(0xFFFFFFFF),
        background = colors.bg,
        onBackground = colors.ink,
        surface = colors.surface,
        onSurface = colors.ink,
        surfaceVariant = colors.surface2,
        onSurfaceVariant = colors.muted,
        outline = colors.line,
        outlineVariant = colors.line,
        error = colors.rose,
        onError = Color(0xFFFFFFFF),
        errorContainer = colors.roseSoft,
        onErrorContainer = colors.rose,
        surfaceContainer = colors.surface,
        surfaceContainerHigh = colors.surface2,
        surfaceContainerHighest = colors.surface3,
    )
}
