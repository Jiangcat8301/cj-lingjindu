package com.youthimpacthub.lingjindu.mobile

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 设计稿 project-ai-md/Design.md 第三章的 19 个 token，深/浅两套。 */
class Palette(
    val bg: Color, val surface: Color, val control: Color, val line: Color,
    val text: Color, val muted: Color,
    val accent: Color, val accentStrong: Color, val accentText: Color, val onAccent: Color,
    val accent2: Color, val onAccent2: Color, val accent3: Color,
    val accentOff: Color,
    val navBg: Color, val notch: Color, val glow: Color, val halo: Color,
)

val DarkPalette = Palette(
    bg = Color(0xFF252836), surface = Color(0xFF1F1D2B), control = Color(0xFF2D303E), line = Color(0xFF393C49),
    text = Color(0xFFFFFFFF), muted = Color(0xFFABBBC2),
    accent = Color(0xFFEA7C69), accentStrong = Color(0xFFB8492F), accentText = Color(0xFFEA7C69),
    onAccent = Color(0xFFFFFFFF), accent2 = Color(0xFF75CEAC), onAccent2 = Color(0xFF12251E),
    accent3 = Color(0xFF9088DA),
    accentOff = Color(0xFF5A3D39),   // 发送键禁用态底色（不透明，不能用 alpha 否则漏背景）
    navBg = Color(0xE62E3142), notch = Color(0xFF000000),
    glow = Color(0x73EA7C69), halo = Color(0x29B8492F),
)

val LightPalette = Palette(
    bg = Color(0xFFF6F5F9), surface = Color(0xFFFFFFFF), control = Color(0xFFEFEDF4), line = Color(0xFFE5E2EC),
    text = Color(0xFF1F1D2B), muted = Color(0xFF7B8496),
    accent = Color(0xFFDB5F49), accentStrong = Color(0xFFB8492F), accentText = Color(0xFFC25440),
    onAccent = Color(0xFFFFFFFF), accent2 = Color(0xFF3FA37E), onAccent2 = Color(0xFF12251E),
    accent3 = Color(0xFF6C63C9),
    accentOff = Color(0xFFC9ACA6),
    navBg = Color(0xE6FFFFFF), notch = Color(0xFFF6F5F9),
    glow = Color(0x52DB5F49), halo = Color(0x29B8492F),
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }

/** 1u = 屏宽/390 dp，所有尺寸都乘它，和设计稿的 u 单位对齐。 */
val LocalU = staticCompositionLocalOf { 1f }

/** 当前是否深色（跟随系统时由系统决定），遮罩层要用它。 */
val LocalDark = staticCompositionLocalOf { true }

@Composable fun u(n: Float): Dp = (n * LocalU.current).dp
@Composable fun Int.u(): Dp = (toFloat() * LocalU.current).dp

@Composable
fun AppTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
        ThemeMode.System -> isSystemInDarkTheme()
    }
    val p = if (dark) DarkPalette else LightPalette
    val scheme = if (dark) {
        darkColorScheme(primary = p.accent, background = p.bg, surface = p.surface,
            onPrimary = p.onAccent, onBackground = p.text, onSurface = p.text)
    } else {
        lightColorScheme(primary = p.accent, background = p.bg, surface = p.surface,
            onPrimary = p.onAccent, onBackground = p.text, onSurface = p.text)
    }
    CompositionLocalProvider(LocalPalette provides p, LocalDark provides dark) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
