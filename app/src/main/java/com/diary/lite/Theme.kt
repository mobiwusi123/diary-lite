package com.diary.lite

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** 主题模式：跟随系统 / 浅色 / 深色 */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** 强调色：只换主色与浅底，中性色保持一致，整套界面跟着走。 */
enum class Accent(
    val id: String,
    val label: String,
    val lightPrimary: Color,
    val darkPrimary: Color,
    val lightSoft: Color,
    val darkSoft: Color,
) {
    TEAL("teal", "青瓷", Color(0xFF2FA8B8), Color(0xFF4FC3D0), Color(0xFFE3F4F6), Color(0xFF1B3338)),
    INDIGO("indigo", "靛蓝", Color(0xFF4C6FE0), Color(0xFF7C9BFF), Color(0xFFE6ECFD), Color(0xFF1E2742)),
    GREEN("green", "松绿", Color(0xFF2E9E6B), Color(0xFF55C28D), Color(0xFFE2F5EB), Color(0xFF183328)),
    AMBER("amber", "琥珀", Color(0xFFDD8A2B), Color(0xFFF0A850), Color(0xFFFDF0DF), Color(0xFF3A2A14)),
    ROSE("rose", "玫瑰", Color(0xFFD9536F), Color(0xFFF08098), Color(0xFFFCE7EC), Color(0xFF3A1D25)),
    BUTTER("butter", "奶黄", Color(0xFFF0A92E), Color(0xFFFFC94D), Color(0xFFFFF3D6), Color(0xFF3D2F14)),
    FROG("frog", "奶蛙", Color(0xFF4CAF6D), Color(0xFF7ED491), Color(0xFFEAF7E3), Color(0xFF1E3524));

    companion object {
        fun of(id: String?): Accent = entries.firstOrNull { it.id == id } ?: TEAL
    }
}

object ThemePrefs {
    private const val PREFS = "theme"
    private const val KEY = "mode"
    private const val KEY_ACCENT = "accent"

    fun get(ctx: Context): ThemeMode = runCatching {
        ThemeMode.valueOf(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "SYSTEM")!!)
    }.getOrDefault(ThemeMode.SYSTEM)

    fun set(ctx: Context, mode: ThemeMode) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, mode.name).apply()
    }

    fun accent(ctx: Context): Accent =
        Accent.of(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ACCENT, null))

    fun setAccent(ctx: Context, accent: Accent) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ACCENT, accent.id).apply()
    }

    /** 本机设备名（写日记时记到 device 字段） */
    fun deviceName(): String {
        val m = android.os.Build.MANUFACTURER ?: ""
        val mod = android.os.Build.MODEL ?: ""
        return "$m $mod".trim()
    }
}

/** 当前配色。字段名保持旧版语义，新增的只做补充。 */
data class Palette(
    val primary: Color,
    val primaryDark: Color,
    val primarySoft: Color,
    val bg: Color,
    val text: Color,
    val textDark: Color,
    val sub: Color,
    val divider: Color,
    val card: Color,
    val danger: Color,
    val onPrimary: Color,
    val bar: Color,
    /** 次级填充（输入框、轨道、未选中态） */
    val fill: Color,
    /** 卡片描边 */
    val border: Color,
    /** 遮罩 */
    val scrim: Color,
    /** 成功态 */
    val success: Color,
    val isDark: Boolean,
)

private fun buildPalette(accent: Accent, dark: Boolean): Palette = if (dark) {
    val primary = accent.darkPrimary
    Palette(
        primary = primary,
        primaryDark = lerp(primary, Color.White, 0.18f),
        primarySoft = accent.darkSoft,
        bg = Color(0xFF171310),
        text = Color(0xFFEDE6DA),
        textDark = Color(0xFFFAF4E8),
        sub = Color(0xFFA89C8C),
        divider = Color(0xFF332A21),
        card = Color(0xFF221C17),
        danger = Color(0xFFE5736E),
        onPrimary = Color(0xFF0C1416),
        bar = Color(0xFF1D1712),
        fill = Color(0xFF2A221B),
        border = Color(0xFF3A3026),
        scrim = Color(0x99000000),
        success = Color(0xFF5CC48E),
        isDark = true,
    )
} else {
    val primary = accent.lightPrimary
    Palette(
        primary = primary,
        primaryDark = lerp(primary, Color.Black, 0.28f),
        primarySoft = accent.lightSoft,
        bg = Color(0xFFFBF7F0),
        text = Color(0xFF3A3D48),
        textDark = Color(0xFF1F2229),
        sub = Color(0xFF9AA0AC),
        divider = Color(0xFFF1E9DA),
        card = Color(0xFFFFFFFF),
        danger = Color(0xFFD9534F),
        onPrimary = Color.White,
        bar = Color(0xFFFFFFFF),
        fill = Color(0xFFF4EEE3),
        border = Color(0xFFECE3D4),
        scrim = Color(0x66000000),
        success = Color(0xFF2E9E6B),
        isDark = false,
    )
}

val LightPalette = buildPalette(Accent.TEAL, false)
val DarkPalette = buildPalette(Accent.TEAL, true)

val LocalPalette = staticCompositionLocalOf { LightPalette }

/** 取当前配色（Composable 里用） */
@Composable
fun palette(): Palette = LocalPalette.current

/** 主题包装：决定浅色/深色与强调色，并套上 MaterialTheme。 */
@Composable
fun DiaryTheme(mode: ThemeMode, accent: Accent = Accent.TEAL, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val p = buildPalette(accent, dark)
    val scheme = if (dark) darkColorScheme(
        primary = p.primary, onPrimary = p.onPrimary,
        background = p.bg, onBackground = p.text,
        surface = p.card, onSurface = p.text,
        surfaceVariant = p.fill, onSurfaceVariant = p.sub,
        outline = p.border, outlineVariant = p.divider,
        error = p.danger,
    ) else lightColorScheme(
        primary = p.primary, onPrimary = p.onPrimary,
        background = p.bg, onBackground = p.text,
        surface = p.card, onSurface = p.text,
        surfaceVariant = p.fill, onSurfaceVariant = p.sub,
        outline = p.border, outlineVariant = p.divider,
        error = p.danger,
    )
    val body = Fonts.body
    val typo = Typography(
        titleLarge = TextStyle(fontFamily = body, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp),
        titleMedium = TextStyle(fontFamily = body, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
        titleSmall = TextStyle(fontFamily = body, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp),
        bodyLarge = TextStyle(fontFamily = body, fontSize = 16.sp, lineHeight = 26.sp),
        bodyMedium = TextStyle(fontFamily = body, fontSize = 14.sp, lineHeight = 21.sp),
        bodySmall = TextStyle(fontFamily = body, fontSize = 12.sp, lineHeight = 17.sp),
        labelLarge = TextStyle(fontFamily = body, fontSize = 14.sp, fontWeight = FontWeight.Medium),
        labelMedium = TextStyle(fontFamily = body, fontSize = 12.sp, fontWeight = FontWeight.Medium),
        labelSmall = TextStyle(fontFamily = body, fontSize = 11.sp, fontWeight = FontWeight.Medium),
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = typo) { content() }
    }
}
