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
    TEAL("teal", "青瓷", Color(0xFF1FA8B5), Color(0xFF55CBD4), Color(0xFFDFF3F0), Color(0xFF17363A)),
    INDIGO("indigo", "靛蓝", Color(0xFF5573E6), Color(0xFF8FA8FF), Color(0xFFE7EBFF), Color(0xFF252A47)),
    GREEN("green", "松绿", Color(0xFF2FA36C), Color(0xFF5CCB92), Color(0xFFE0F4E4), Color(0xFF1B3628)),
    AMBER("amber", "琥珀", Color(0xFFE08A24), Color(0xFFF5AC4D), Color(0xFFFFEDD2), Color(0xFF40301A)),
    ROSE("rose", "玫瑰", Color(0xFFE05274), Color(0xFFF58AA2), Color(0xFFFFE3EA), Color(0xFF42232D)),
    BUTTER("butter", "奶黄", Color(0xFFF2A81D), Color(0xFFFFC94D), Color(0xFFFFF0C9), Color(0xFF453416)),
    FROG("frog", "奶蛙", Color(0xFF43B26A), Color(0xFF7ED491), Color(0xFFE7F6DC), Color(0xFF213B28));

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
    // 装饰色：decoAccent/decoAccentSoft 直接由当前强调色派生（奶黄/奶蛙/青瓷等），
    // 顶栏按钮、搜索与设置图标圆底、头像圆底、底栏指示器、区块竖条、空状态徽章都用它；
    // 粉/绿只留给小点缀（星星、爱心、标签贴纸轮换），不进主按钮
    val decoAccent: Color,
    val decoAccentSoft: Color,
    val decoPink: Color,
    val decoPinkSoft: Color,
    val decoGreen: Color,
    val decoGreenSoft: Color,
    val isDark: Boolean,
)

private fun buildPalette(accent: Accent, dark: Boolean): Palette = if (dark) {
    val primary = accent.darkPrimary
    Palette(
        primary = primary,
        primaryDark = lerp(primary, Color.White, 0.18f),
        primarySoft = accent.darkSoft,
        // 暖棕黑：像烤过的可可，而不是冷灰黑
        bg = Color(0xFF1E1611),
        text = Color(0xFFF0E2D0),
        textDark = Color(0xFFFFF6E9),
        sub = Color(0xFFC4AC94),
        divider = Color(0xFF3D2E23),
        card = Color(0xFF2C2119),
        danger = Color(0xFFF08A7E),
        onPrimary = Color(0xFF2A1A10),
        bar = Color(0xFF251B14),
        fill = Color(0xFF372A20),
        border = Color(0xFF4B392A),
        scrim = Color(0xA6120B07),
        success = Color(0xFF6FD39A),
        decoAccent = primary, decoAccentSoft = accent.darkSoft,
        decoPink = Color(0xFFF58AA2), decoPinkSoft = Color(0xFF42232D),
        decoGreen = Color(0xFF7ED491), decoGreenSoft = Color(0xFF213B28),
        isDark = true,
    )
} else {
    val primary = accent.lightPrimary
    Palette(
        primary = primary,
        primaryDark = lerp(primary, Color.Black, 0.28f),
        primarySoft = accent.lightSoft,
        // 奶油底 + 暖白卡片 + 可可棕文字，整页像一块奶油蛋糕
        bg = Color(0xFFFFF6E9),
        text = Color(0xFF5A4232),
        textDark = Color(0xFF38271C),
        sub = Color(0xFFA68A72),
        divider = Color(0xFFF5E4C9),
        card = Color(0xFFFFFDF7),
        danger = Color(0xFFE05252),
        onPrimary = Color.White,
        bar = Color(0xFFFFFBF2),
        fill = Color(0xFFFFEFD6),
        border = Color(0xFFF1DFC2),
        scrim = Color(0x665A3A22),
        success = Color(0xFF2FA36C),
        decoAccent = primary, decoAccentSoft = accent.lightSoft,
        decoPink = Color(0xFFE05274), decoPinkSoft = Color(0xFFFFE3EA),
        decoGreen = Color(0xFF43B26A), decoGreenSoft = Color(0xFFE7F6DC),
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
        primaryContainer = p.primarySoft, onPrimaryContainer = p.primaryDark,
        secondary = p.primary, onSecondary = p.onPrimary,
        secondaryContainer = p.fill, onSecondaryContainer = p.text,
        tertiary = p.primary, onTertiary = p.onPrimary,
        tertiaryContainer = p.primarySoft, onTertiaryContainer = p.primaryDark,
        background = p.bg, onBackground = p.text,
        surface = p.card, onSurface = p.text,
        surfaceVariant = p.fill, onSurfaceVariant = p.sub,
        outline = p.border, outlineVariant = p.divider,
        error = p.danger, scrim = p.scrim,
    ) else lightColorScheme(
        primary = p.primary, onPrimary = p.onPrimary,
        primaryContainer = p.primarySoft, onPrimaryContainer = p.primaryDark,
        secondary = p.primary, onSecondary = p.onPrimary,
        secondaryContainer = p.fill, onSecondaryContainer = p.text,
        tertiary = p.primary, onTertiary = p.onPrimary,
        tertiaryContainer = p.primarySoft, onTertiaryContainer = p.primaryDark,
        background = p.bg, onBackground = p.text,
        surface = p.card, onSurface = p.text,
        surfaceVariant = p.fill, onSurfaceVariant = p.sub,
        outline = p.border, outlineVariant = p.divider,
        error = p.danger, scrim = p.scrim,
    )
    val body = Fonts.body
    val typo = Typography(
        titleLarge = TextStyle(fontFamily = body, fontSize = 23.sp, fontWeight = FontWeight.Bold, lineHeight = 29.sp),
        titleMedium = TextStyle(fontFamily = body, fontSize = 17.sp, fontWeight = FontWeight.Bold, lineHeight = 23.sp),
        titleSmall = TextStyle(fontFamily = body, fontSize = 15.sp, fontWeight = FontWeight.Bold, lineHeight = 21.sp),
        bodyLarge = TextStyle(fontFamily = body, fontSize = 16.sp, lineHeight = 27.sp),
        bodyMedium = TextStyle(fontFamily = body, fontSize = 14.sp, lineHeight = 22.sp),
        bodySmall = TextStyle(fontFamily = body, fontSize = 12.sp, lineHeight = 18.sp),
        labelLarge = TextStyle(fontFamily = body, fontSize = 15.sp, fontWeight = FontWeight.Bold),
        labelMedium = TextStyle(fontFamily = body, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
        labelSmall = TextStyle(fontFamily = body, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = typo) { content() }
    }
}
