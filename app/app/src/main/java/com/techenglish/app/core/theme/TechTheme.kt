package com.techenglish.app.core.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/**
 * 主题装配。mode: light / sepia / night；night 恒为暗色，sepia 恒为亮色，
 * system 跟随系统暗色（默认）——对应前端 useTheme 的持久化 + 夜间模式。
 */
enum class ThemeMode { SYSTEM, LIGHT, SEPIA, NIGHT }

@Composable
fun TechTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val (colors, dark) = when (mode) {
        ThemeMode.SYSTEM -> if (systemDark) NightTechColors to true else LightTechColors to false
        ThemeMode.LIGHT -> LightTechColors to false
        ThemeMode.SEPIA -> SepiaTechColors to false
        ThemeMode.NIGHT -> NightTechColors to true
    }
    CompositionLocalProvider(LocalTechColors provides colors, LocalDarkTheme provides dark) {
        MaterialTheme(
            colorScheme = techColorScheme(colors, dark),
            typography = MaterialTheme.typography,
            content = content,
        )
    }
}
