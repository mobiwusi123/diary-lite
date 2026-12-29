package com.diary.lite

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 设计 token 与通用组件。
 *
 * 旧版到处硬编码 dp/sp 和十六进制颜色，改一处要翻四个文件。
 * 这里把间距、圆角、卡片、标签、分段切换、空状态、确认框、提示条集中一处，
 * 各个页面只拼组件，不再各自画。
 */

// ── token ───────────────────────────────────────────────────
object Dim {
    /** 页面左右边距 */
    val page = 18.dp
    /** 卡片内边距 */
    val pad = 18.dp
    val padSm = 14.dp
    /** 组件之间的常规间距 */
    val gap = 14.dp
    val gapSm = 9.dp
    val gapXs = 5.dp
    /** 大圆角是可爱感的一半来源 */
    val radius = 26.dp
    val radiusSm = 19.dp
    val radiusXs = 12.dp
    val pill = 999.dp
    /** 列表底部留白，给悬浮按钮让位 */
    val listBottom = 108.dp
    /** 宽屏双栏的断点 */
    val wide = 840.dp
}

/** 旧代码沿用的两个常量，保留同名以免到处改 */
val CARD_RADIUS = Dim.radius
val GUTTER = Dim.page

// ── 语义色 ──────────────────────────────────────────────────
enum class Tone { INFO, GOOD, WARN, BAD }

// ── 日记卡片底色 ────────────────────────────────────────────
/**
 * 日记自定义底色 → 实际卡片色。
 * 深色模式下把浅色底往卡片色上压，否则白底卡片在黑背景里会刺眼。
 */
fun Diary.cardTint(p: Palette): Color? {
    if (color.isBlank() || color == Diary.PIN_COLOR || color.equals("#F8F8F8", true)) return null
    val c = runCatching { Color(android.graphics.Color.parseColor(color)) }.getOrNull() ?: return null
    return if (p.isDark) lerp(c, p.card, 0.84f) else c
}

/** 深色模式下文字压在自定义底色上是否需要换成深色字 */
@Composable
fun onTintColor(tint: Color?): Color {
    val p = palette()
    if (tint == null) return p.text
    if (p.isDark) return p.text
    val luminance = 0.299f * tint.red + 0.587f * tint.green + 0.114f * tint.blue
    return if (luminance > 0.6f) p.text else Color(0xFFF5F6F8)
}

// ── 卡片 ────────────────────────────────────────────────────
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    color: Color = palette().card,
    border: Color = palette().border,
    radius: androidx.compose.ui.unit.Dp = Dim.radius,
    padding: PaddingValues = PaddingValues(Dim.pad),
    onClick: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val p = palette()
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        shape = RoundedCornerShape(radius),
        color = color,
        border = BorderStroke(1.dp, border),
        // 奶油底上浮着的暖白卡片：柔影比描边更能撑起层次
        shadowElevation = if (p.isDark) 3.dp else 7.dp,
        tonalElevation = 1.dp,
    ) {
        Column(Modifier.padding(padding), content = content)
    }
}

// ── 标签 / 胶囊 ────────────────────────────────────────────
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    leading: ImageVector? = null,
    onClick: (() -> Unit)? = null,
) {
    val p = palette()
    val bg = if (selected) p.primary else p.card
    val fg = if (selected) p.onPrimary else p.sub
    Row(
        modifier
            .shadow(
                elevation = if (selected) 6.dp else 2.dp,
                shape = RoundedCornerShape(Dim.pill),
                clip = false,
            )
            .clip(RoundedCornerShape(Dim.pill))
            .background(bg)
            .border(1.dp, if (selected) p.primary else p.border, RoundedCornerShape(Dim.pill))
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Icon(leading, null, tint = fg, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text,
            fontSize = 13.sp,
            fontFamily = Fonts.cn,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
        )
    }
}

// ── 分段切换 ────────────────────────────────────────────────
@Composable
fun <T> Segmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = palette()
    Row(
        modifier
            .fillMaxWidth()
            .shadow(2.dp, RoundedCornerShape(Dim.pill), clip = false)
            .clip(RoundedCornerShape(Dim.pill))
            .background(p.fill)
            .border(1.dp, p.decoAccent.copy(alpha = 0.35f), RoundedCornerShape(Dim.pill))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier
                    .weight(1f)
                    .then(
                        if (on) Modifier.shadow(5.dp, RoundedCornerShape(Dim.pill), clip = false)
                        else Modifier
                    )
                    .clip(RoundedCornerShape(Dim.pill))
                    .background(if (on) p.primary else Color.Transparent)
                    .clickable { onSelect(value) }
                    .padding(vertical = 10.dp, horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    fontSize = 13.sp,
                    fontFamily = Fonts.cn,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    color = if (on) p.onPrimary else p.sub,
                    maxLines = 1,
                )
            }
        }
    }
}

// ── 区块标题 ────────────────────────────────────────────────
@Composable
fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    val p = palette()
    Row(
        modifier.fillMaxWidth().padding(start = Dim.page, end = Dim.page, top = 24.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 强调色小竖条 + 尾随圆点，像手帐里的标记贴
        Box(
            Modifier
                .width(6.dp)
                .height(22.dp)
                .clip(RoundedCornerShape(Dim.pill))
                .background(p.decoAccent)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            fontSize = 17.sp,
            fontFamily = Fonts.cn,
            fontWeight = FontWeight.Bold,
            color = p.textDark,
            modifier = Modifier.weight(1f),
        )
        Box(Modifier.size(7.dp).clip(CircleShape).background(p.decoPink))
        Spacer(Modifier.width(5.dp))
        Box(Modifier.size(5.dp).clip(CircleShape).background(Color(0xFFFFC94D)))
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

// ── 空状态插画（单色 + alpha 分层，tint 跟随强调色） ──────────
enum class EmptyArt(val resId: Int) {
    WRITE(R.drawable.illust_write),
    BOOK(R.drawable.illust_book),
    NOTES(R.drawable.illust_notes),
    CALENDAR(R.drawable.illust_calendar),
}

/** 兼容旧调用：按图标选择最贴近的插画 */
private fun ImageVector.toEmptyArt(): EmptyArt = when (this) {
    Icons.Default.CalendarMonth -> EmptyArt.CALENDAR
    Icons.AutoMirrored.Filled.MenuBook, Icons.Default.MenuBook, Icons.Default.Bookmarks -> EmptyArt.BOOK
    Icons.Default.Notes, Icons.Default.Insights -> EmptyArt.NOTES
    else -> EmptyArt.WRITE
}

/** 空状态背景里的小爱心。 */
private fun DrawScope.drawEmptyHeart(center: Offset, size: Float, color: Color) {
    val w = size
    val h = size * 0.92f
    val path = Path().apply {
        moveTo(center.x, center.y + h * 0.42f)
        cubicTo(
            center.x - w * 0.62f, center.y + h * 0.02f,
            center.x - w * 0.46f, center.y - h * 0.52f,
            center.x, center.y - h * 0.18f,
        )
        cubicTo(
            center.x + w * 0.46f, center.y - h * 0.52f,
            center.x + w * 0.62f, center.y + h * 0.02f,
            center.x, center.y + h * 0.42f,
        )
        close()
    }
    drawPath(path, color)
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    art: EmptyArt? = null,
    compact: Boolean = false,
) {
    val p = palette()
    Column(
        Modifier.fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = if (compact) 4.dp else 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 小龙 + 小蛙双人组陪你等第一篇日记，身后撒一圈圆点和爱心
        // compact 用于日历下方的小区域：吉祥物和间距一起缩小，不挤日历
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxWidth().height(if (compact) 118.dp else 230.dp)) {
                val w = size.width
                val h = size.height
                // 一圈大小不一的糖果圆点
                val dots = listOf(
                    Triple(0.06f, 0.18f, 7f), Triple(0.16f, 0.08f, 5f),
                    Triple(0.86f, 0.10f, 6f), Triple(0.95f, 0.30f, 8f),
                    Triple(0.04f, 0.58f, 5f), Triple(0.97f, 0.66f, 5f),
                    Triple(0.12f, 0.88f, 6f), Triple(0.90f, 0.90f, 7f),
                    Triple(0.50f, 0.04f, 5f), Triple(0.30f, 0.06f, 4f),
                    Triple(0.72f, 0.05f, 4f),
                )
                val dotColors = listOf(
                    Color(0xFFFFC94D), p.primary, Color(0xFFF58AA2), Color(0xFF7ED491),
                )
                dots.forEachIndexed { i, (fx, fy, r) ->
                    drawCircle(dotColors[i % dotColors.size].copy(alpha = 0.55f), r, Offset(w * fx, h * fy))
                }
                drawEmptyHeart(Offset(w * 0.10f, h * 0.38f), 24f, Color(0xFFF58AA2).copy(alpha = 0.7f))
                drawEmptyHeart(Offset(w * 0.91f, h * 0.50f), 19f, Color(0xFFF58AA2).copy(alpha = 0.55f))
                drawEmptyHeart(Offset(w * 0.78f, h * 0.20f), 15f, Color(0xFFFFC94D).copy(alpha = 0.8f))
            }
            MascotDuo(if (compact) Modifier.width(210.dp) else Modifier)
        }
        Spacer(Modifier.height(if (compact) 4.dp else 14.dp))
        // 效果图同款小徽章：强调色浅底小药丸，随强调色走
        Box(
            Modifier.clip(RoundedCornerShape(999.dp)).background(p.decoAccentSoft)
                .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            Text(
                "奶龙小窝",
                fontSize = 11.sp, fontFamily = Fonts.cn,
                fontWeight = FontWeight.Bold, color = p.decoAccent, maxLines = 1,
            )
        }
        Spacer(Modifier.height(if (compact) 4.dp else 10.dp))
        Text(
            title,
            fontSize = if (compact) 16.sp else 20.sp,
            fontFamily = Fonts.cn,
            fontWeight = FontWeight.Bold,
            color = p.textDark,
            textAlign = TextAlign.Center,
            // 中文字体上下留白大，行高太紧会把字形上下切掉（截图实测）
            lineHeight = if (compact) 24.sp else 32.sp,
            modifier = Modifier.padding(vertical = 2.dp),
        )
        Spacer(Modifier.height(if (compact) 2.dp else 8.dp))
        Text(
            subtitle,
            fontSize = if (compact) 12.sp else 14.sp,
            fontFamily = Fonts.cn,
            color = p.sub,
            textAlign = TextAlign.Center,
            lineHeight = 21.sp,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(24.dp))
            Surface(
                shape = RoundedCornerShape(Dim.pill),
                color = p.primary,
                shadowElevation = 8.dp,
                modifier = Modifier.height(52.dp).clickable { onAction() },
            ) {
                Box(
                    Modifier.padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        actionLabel,
                        fontSize = 15.sp,
                        fontFamily = Fonts.cn,
                        fontWeight = FontWeight.Bold,
                        color = p.onPrimary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

// ── 搜索框 ──────────────────────────────────────────────────
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSearch: () -> Unit = {},
    trailing: @Composable (() -> Unit)? = null,
) {
    val p = palette()
    Row(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .shadow(if (p.isDark) 2.dp else 5.dp, RoundedCornerShape(Dim.pill), clip = false)
            .clip(RoundedCornerShape(Dim.pill))
            .background(p.card)
            .border(1.dp, p.border, RoundedCornerShape(Dim.pill))
            .padding(start = 18.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(30.dp).clip(CircleShape).background(p.decoAccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Search, null, tint = p.decoAccent, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(fontSize = 15.sp, color = p.text, fontFamily = Fonts.cn),
            cursorBrush = SolidColor(p.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(placeholder, fontSize = 15.sp, color = p.sub, fontFamily = Fonts.cn, maxLines = 1)
                }
                inner()
            },
        )
        if (value.isNotEmpty()) {
            IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Close, "清除", tint = p.sub, modifier = Modifier.size(17.dp))
            }
        }
        trailing?.invoke()
    }
}

// ── 设置行 ──────────────────────────────────────────────────
@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val p = palette()
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = Dim.pad, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            // 图标住在柔软的圆圈里，像一颗小糖
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(p.decoAccentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = p.decoAccent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 15.sp,
                fontFamily = Fonts.cn,
                fontWeight = FontWeight.SemiBold,
                color = p.textDark,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    fontSize = 13.sp,
                    fontFamily = Fonts.cn,
                    color = p.sub,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    val p = palette()
    SettingRow(
        title = title,
        subtitle = subtitle,
        modifier = modifier,
        onClick = { onChange(!checked) },
        trailing = {
            Switch(
                checked = checked,
                onCheckedChange = onChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = p.onPrimary,
                    checkedTrackColor = p.primary,
                    uncheckedThumbColor = p.card,
                    uncheckedTrackColor = p.fill,
                    uncheckedBorderColor = p.border,
                ),
            )
        },
    )
}

// ── 确认框 ──────────────────────────────────────────────────
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = false,
) {
    val p = palette()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.card,
        shape = RoundedCornerShape(Dim.radius),
        title = {
            Text(title, fontFamily = Fonts.cn, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = p.textDark)
        },
        text = { Text(text, fontFamily = Fonts.cn, fontSize = 14.sp, color = p.sub, lineHeight = 21.sp) },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) {
                Text(
                    confirmLabel,
                    fontFamily = Fonts.cn,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (danger) p.danger else p.primaryDark,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", fontFamily = Fonts.cn, fontSize = 15.sp, color = p.sub)
            }
        },
    )
}

// ── 提示条 ──────────────────────────────────────────────────
data class UiMessage(val text: String, val tone: Tone = Tone.INFO)

/** 屏幕顶部/底部的轻提示，3 秒后自动消失，不再像旧版那样常驻占一整行。 */
@Composable
fun MessageHost(message: UiMessage?, modifier: Modifier = Modifier, onDismiss: () -> Unit) {
    val p = palette()
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn() + slideInVertically { -it / 2 },
        exit = fadeOut() + slideOutVertically { -it / 2 },
        modifier = modifier,
    ) {
        val m = message ?: return@AnimatedVisibility
        val accent = when (m.tone) {
            Tone.GOOD -> p.success
            Tone.WARN -> Color(0xFFE0A030)
            Tone.BAD -> p.danger
            Tone.INFO -> p.primary
        }
        Surface(
            shape = RoundedCornerShape(Dim.pill),
            color = p.card,
            border = BorderStroke(1.dp, p.border),
            shadowElevation = 10.dp,
            modifier = Modifier.padding(horizontal = Dim.page),
        ) {
            Row(
                Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
                Spacer(Modifier.width(9.dp))
                Text(
                    m.text,
                    fontSize = 13.sp,
                    fontFamily = Fonts.cn,
                    color = p.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Default.Close, "关闭", tint = p.sub, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

// ── 小工具 ──────────────────────────────────────────────────
/** 细分割线 */
@Composable
fun Hairline(modifier: Modifier = Modifier, color: Color = palette().divider) {
    Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

/** 输入框（统一圆角与配色） */
@Composable
fun AppField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: androidx.compose.ui.text.input.VisualTransformation =
        androidx.compose.ui.text.input.VisualTransformation.None,
    trailing: @Composable (() -> Unit)? = null,
) {
    val p = palette()
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Dim.radiusSm))
            .background(p.fill)
            .border(1.dp, p.border, RoundedCornerShape(Dim.radiusSm))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            textStyle = LocalTextStyle.current.merge(
                TextStyle(fontSize = 14.sp, color = p.text, fontFamily = Fonts.cn, lineHeight = 21.sp)
            ),
            cursorBrush = SolidColor(p.primary),
            keyboardOptions = keyboardOptions,
            visualTransformation = visualTransformation,
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(placeholder, fontSize = 14.sp, color = p.sub, fontFamily = Fonts.cn)
                }
                inner()
            },
        )
        trailing?.invoke()
    }
}

/** 主按钮 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val p = palette()
    Surface(
        shape = RoundedCornerShape(Dim.pill),
        color = if (enabled && !loading) p.primary else p.fill,
        shadowElevation = if (enabled && !loading) 8.dp else 0.dp,
        modifier = modifier
            .height(52.dp)
            .then(if (enabled && !loading) Modifier.clickable { onClick() } else Modifier),
    ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
            if (loading) {
                androidx.compose.material3.CircularProgressIndicator(
                    Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = p.primary,
                )
            } else {
                Text(
                    text,
                    fontSize = 15.sp,
                    fontFamily = Fonts.cn,
                    fontWeight = FontWeight.Bold,
                    color = if (enabled) p.onPrimary else p.sub,
                    maxLines = 1,
                )
            }
        }
    }
}

/** 次按钮 */
@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    val p = palette()
    Surface(
        shape = RoundedCornerShape(Dim.pill),
        color = p.card,
        border = BorderStroke(1.dp, p.border),
        shadowElevation = if (p.isDark) 1.dp else 3.dp,
        modifier = modifier
            .height(52.dp)
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier),
    ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
            Text(
                text,
                fontSize = 15.sp,
                fontFamily = Fonts.cn,
                fontWeight = FontWeight.Bold,
                color = when {
                    !enabled -> p.sub
                    danger -> p.danger
                    else -> p.textDark
                },
            )
        }
    }
}

/** 标题栏（各整页子界面共用） */
@Composable
fun PageBar(
    title: String,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
) {
    val p = palette()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(42.dp)
                    .shadow(if (p.isDark) 1.dp else 3.dp, CircleShape, clip = false)
                    .clip(CircleShape)
                    .background(p.card)
                    .border(1.dp, p.border, CircleShape),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = p.textDark)
            }
            Spacer(Modifier.width(12.dp))
        } else {
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 24.sp,
                fontFamily = Fonts.cn,
                fontWeight = FontWeight.Bold,
                color = p.textDark,
                lineHeight = 30.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(subtitle, fontSize = 12.sp, fontFamily = Fonts.cn, color = p.sub)
            }
        }
        actions()
    }
}

/** 数字展示（统一用 DIN） */
@Composable
fun BigNumber(value: String, label: String, modifier: Modifier = Modifier) {
    val p = palette()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 28.sp, fontFamily = Fonts.num, fontWeight = FontWeight.Bold, color = p.textDark)
        Spacer(Modifier.height(5.dp))
        Text(label, fontSize = 12.sp, fontFamily = Fonts.cn, fontWeight = FontWeight.Medium, color = p.sub)
    }
}

@Suppress("unused")
private val materialRef = MaterialTheme::class
