package com.diary.lite

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.Color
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
    val page = 16.dp
    /** 卡片内边距 */
    val pad = 16.dp
    val padSm = 12.dp
    /** 组件之间的常规间距 */
    val gap = 12.dp
    val gapSm = 8.dp
    val gapXs = 4.dp
    val radius = 18.dp
    val radiusSm = 12.dp
    val radiusXs = 8.dp
    val pill = 999.dp
    /** 列表底部留白，给悬浮按钮让位 */
    val listBottom = 96.dp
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
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        shape = RoundedCornerShape(radius),
        color = color,
        border = BorderStroke(1.dp, border),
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
    val bg = if (selected) p.primary else p.fill
    val fg = if (selected) p.onPrimary else p.sub
    Row(
        modifier
            .clip(RoundedCornerShape(Dim.pill))
            .background(bg)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Icon(leading, null, tint = fg, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(text, fontSize = 12.sp, fontFamily = Fonts.cn, color = fg, maxLines = 1)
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
            .clip(RoundedCornerShape(Dim.radiusSm))
            .background(p.fill)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(Dim.radiusSm - 3.dp))
                    .background(if (on) p.card else Color.Transparent)
                    .clickable { onSelect(value) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    fontSize = 13.sp,
                    fontFamily = Fonts.cn,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) p.textDark else p.sub,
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
        modifier.fillMaxWidth().padding(start = Dim.page, end = Dim.page, top = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            fontSize = 13.sp,
            fontFamily = Fonts.cn,
            fontWeight = FontWeight.Bold,
            color = p.textDark,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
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

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    art: EmptyArt? = null,
) {
    val p = palette()
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(112.dp).clip(CircleShape).background(p.primarySoft.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(art?.resId ?: icon.toEmptyArt().resId),
                contentDescription = null,
                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(p.primary),
                modifier = Modifier.size(96.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(title, fontSize = 16.sp, fontFamily = Fonts.cn, fontWeight = FontWeight.Bold, color = p.textDark)
        Spacer(Modifier.height(6.dp))
        Text(
            subtitle,
            fontSize = 13.sp,
            fontFamily = Fonts.cn,
            color = p.sub,
            textAlign = TextAlign.Center,
            lineHeight = 19.sp,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            Pill(text = actionLabel, selected = true, onClick = onAction, modifier = Modifier.height(36.dp))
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
            .clip(RoundedCornerShape(Dim.pill))
            .background(p.fill)
            .padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Search, null, tint = p.sub, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(fontSize = 14.sp, color = p.text, fontFamily = Fonts.cn),
            cursorBrush = SolidColor(p.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(placeholder, fontSize = 14.sp, color = p.sub, fontFamily = Fonts.cn, maxLines = 1)
                }
                inner()
            },
        )
        if (value.isNotEmpty()) {
            IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Close, "清除", tint = p.sub, modifier = Modifier.size(16.dp))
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
            .padding(horizontal = Dim.pad, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(p.primarySoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = p.primaryDark, modifier = Modifier.size(17.dp))
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontFamily = Fonts.cn, color = p.textDark)
            if (subtitle != null) {
                Text(
                    subtitle,
                    fontSize = 12.sp,
                    fontFamily = Fonts.cn,
                    color = p.sub,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 2.dp),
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
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(title, fontFamily = Fonts.cn, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = p.textDark)
        },
        text = { Text(text, fontFamily = Fonts.cn, fontSize = 13.sp, color = p.sub, lineHeight = 20.sp) },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) {
                Text(confirmLabel, fontFamily = Fonts.cn, fontSize = 14.sp, color = if (danger) p.danger else p.primaryDark)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", fontFamily = Fonts.cn, fontSize = 14.sp, color = p.sub)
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
            shadowElevation = 6.dp,
            modifier = Modifier.padding(horizontal = Dim.page),
        ) {
            Row(
                Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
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
            .padding(horizontal = 14.dp, vertical = 12.dp),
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
        shape = RoundedCornerShape(Dim.radiusSm),
        color = if (enabled && !loading) p.primary else p.fill,
        modifier = modifier
            .height(44.dp)
            .then(if (enabled && !loading) Modifier.clickable { onClick() } else Modifier),
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (loading) {
                androidx.compose.material3.CircularProgressIndicator(
                    Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = p.primary,
                )
            } else {
                Text(
                    text,
                    fontSize = 14.sp,
                    fontFamily = Fonts.cn,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) p.onPrimary else p.sub,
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
        shape = RoundedCornerShape(Dim.radiusSm),
        color = p.fill,
        modifier = modifier
            .height(44.dp)
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier),
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                text,
                fontSize = 14.sp,
                fontFamily = Fonts.cn,
                fontWeight = FontWeight.Medium,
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
        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = p.textDark)
            }
        } else {
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f).padding(start = if (onBack != null) 0.dp else 4.dp)) {
            Text(title, fontSize = 19.sp, fontFamily = Fonts.cn, fontWeight = FontWeight.Bold, color = p.textDark)
            if (subtitle != null) {
                Text(subtitle, fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub)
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
        Text(value, fontSize = 24.sp, fontFamily = Fonts.num, fontWeight = FontWeight.Bold, color = p.textDark)
        Spacer(Modifier.height(4.dp))
        Text(label, fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub)
    }
}

@Suppress("unused")
private val materialRef = MaterialTheme::class
