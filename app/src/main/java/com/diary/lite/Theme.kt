package com.diary.lite

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** 主题模式：跟随系统 / 浅色 / 深色 */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

object ThemePrefs {
    private const val PREFS = "theme"
    private const val KEY = "mode"

    fun get(ctx: Context): ThemeMode = runCatching {
        ThemeMode.valueOf(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "SYSTEM")!!)
    }.getOrDefault(ThemeMode.SYSTEM)

    fun set(ctx: Context, mode: ThemeMode) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, mode.name).apply()
    }

    /** 本机设备名（写日记时记到 device 字段） */
    fun deviceName(): String {
        val m = android.os.Build.MANUFACTURER ?: ""
        val mod = android.os.Build.MODEL ?: ""
        return "$m $mod".trim()
    }
}

/** 当前配色（浅色 / 深色） */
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
)

val LightPalette = Palette(
    primary = Color(0xFF3BB4C1), primaryDark = Color(0xFF069EAF),
    primarySoft = Color(0xFFE4F5F7), bg = Color(0xFFF8F8F8),
    text = Color(0xFF363847), textDark = Color(0xFF2B2D38),
    sub = Color(0xFFB2B2B2), divider = Color(0xFFEEEEEE),
    card = Color(0xFFFFFFFF), danger = Color(0xFFD9534F),
    onPrimary = Color.White, bar = Color(0xFFFFFFFF),
)

val DarkPalette = Palette(
    primary = Color(0xFF4FC3D0), primaryDark = Color(0xFF35A8B6),
    primarySoft = Color(0xFF1E3A40), bg = Color(0xFF14161A),
    text = Color(0xFFE4E6EC), textDark = Color(0xFFF2F3F7),
    sub = Color(0xFF7C8494), divider = Color(0xFF2A2E36),
    card = Color(0xFF1E2128), danger = Color(0xFFE06C67),
    onPrimary = Color(0xFF0E1518), bar = Color(0xFF1E2128),
)

val LocalPalette = staticCompositionLocalOf { LightPalette }

/** 取当前配色（Composable 里用） */
@Composable
fun palette(): Palette = LocalPalette.current

/** 主题包装：决定浅色/深色并套 MaterialTheme */
@Composable
fun DiaryTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val p = if (dark) DarkPalette else LightPalette
    val scheme = if (dark) darkColorScheme(
        primary = p.primary, onPrimary = p.onPrimary, background = p.bg, surface = p.card,
        onBackground = p.text, onSurface = p.text
    ) else lightColorScheme(
        primary = p.primary, onPrimary = p.onPrimary, background = p.bg, surface = p.card,
        onBackground = p.text, onSurface = p.text
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme) { content() }
    }
}
