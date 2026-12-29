package com.diary.lite

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 可爱小伙伴：胖乎乎的黄色小龙 + 梨形身材的黄色小蛙。
 * 3D 吉祥物图片（透明底 WebP）以 Base64 文本存在 MascotData.kt，
 * 运行时解码成 Bitmap，只在空状态、顶栏、悬浮按钮这些地方露脸，
 * 不抢日记本身的戏。
 */
enum class Mascot { DRAGON, FROG }

/** 解码后的图片缓存：每只小伙伴只解码一次，之后所有露脸处共用。 */
private val dragonBitmap: ImageBitmap by lazy { decodeMascot(MascotData.DRAGON_BASE64) }
private val frogBitmap: ImageBitmap by lazy { decodeMascot(MascotData.FROG_BASE64) }

private fun decodeMascot(base64: String): ImageBitmap {
    val bytes = Base64.decode(base64, Base64.DEFAULT)
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap()
}

/** 小伙伴本体。bob=true 时轻轻上下浮动（空状态用），顶栏小尺寸关掉动画省电。 */
@Composable
fun MascotArt(
    mascot: Mascot,
    size: Dp = 96.dp,
    bob: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "mascot")
    val lift by transition.animateFloat(
        initialValue = 0f,
        targetValue = if (bob) 1f else 0f,
        animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Reverse),
        label = "lift",
    )
    val bitmap = remember(mascot) {
        when (mascot) {
            Mascot.DRAGON -> dragonBitmap
            Mascot.FROG -> frogBitmap
        }
    }
    Image(
        bitmap = bitmap,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .size(size)
            .offset(y = (-lift * 5).dp),
            // 不做放大裁切：Fit 保证整只奶龙/奶蛙完整露出，圆圈里靠内边距留白
    )
}

/** 四角小星星（闪光），给双人组当背景装饰。 */
private fun DrawScope.drawSparkle(center: Offset, radius: Float, color: Color) {
    val waist = radius * 0.28f
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticBezierTo(center.x + waist, center.y - waist, center.x + radius, center.y)
        quadraticBezierTo(center.x + waist, center.y + waist, center.x, center.y + radius)
        quadraticBezierTo(center.x - waist, center.y + waist, center.x - radius, center.y)
        quadraticBezierTo(center.x - waist, center.y - waist, center.x, center.y - radius)
        close()
    }
    drawPath(path, color)
}

/** 一颗圆乎乎的小爱心。 */
private fun DrawScope.drawHeart(center: Offset, size: Float, color: Color) {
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

/**
 * 空状态的双人组：小龙 + 小蛙并排，脚下有一片柔软的椭圆地影，
 * 身后散着星星、爱心和圆点，像贴纸一样热闹。
 * 尺寸跟着可用宽度走：宽屏更大，窄屏自动收一点，绝不溢出。
 */
@Composable
fun MascotDuo(modifier: Modifier = Modifier) {
    val p = palette()
    BoxWithConstraints(modifier) {
        val available = if (maxWidth == Dp.Infinity) 364.dp else maxWidth
        // 双宝居中靠拢（效果图同款相邻站位），不再各占半屏相隔老远
        val each = minOf(available * 0.44f, 176.dp)
        Box(
            Modifier.fillMaxWidth().height(each + 30.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Canvas(Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                // 身后的小装饰（先画，吉祥物压在上面）
                drawSparkle(Offset(w * 0.14f, h * 0.18f), 15f, Color(0xFFFFC94D).copy(alpha = 0.9f))
                drawSparkle(Offset(w * 0.86f, h * 0.14f), 17f, p.decoAccent.copy(alpha = 0.75f))
                drawSparkle(Offset(w * 0.50f, h * 0.05f), 12f, p.decoPink.copy(alpha = 0.85f))
                drawSparkle(Offset(w * 0.80f, h * 0.46f), 10f, Color(0xFFFFC94D).copy(alpha = 0.75f))
                drawSparkle(Offset(w * 0.20f, h * 0.62f), 9f, p.decoGreen.copy(alpha = 0.7f))
                drawSparkle(Offset(w * 0.66f, h * 0.08f), 8f, p.decoAccent.copy(alpha = 0.6f))
                drawHeart(Offset(w * 0.24f, h * 0.40f), 24f, p.decoPink.copy(alpha = 0.8f))
                drawHeart(Offset(w * 0.82f, h * 0.68f), 18f, p.decoPink.copy(alpha = 0.6f))
                drawHeart(Offset(w * 0.38f, h * 0.10f), 14f, Color(0xFFFFC94D).copy(alpha = 0.85f))
                drawCircle(p.decoAccent.copy(alpha = 0.5f), 6f, Offset(w * 0.32f, h * 0.16f))
                drawCircle(Color(0xFFFFC94D).copy(alpha = 0.7f), 5f, Offset(w * 0.70f, h * 0.26f))
                drawCircle(p.decoGreen.copy(alpha = 0.65f), 7f, Offset(w * 0.10f, h * 0.72f))
                drawCircle(p.decoPink.copy(alpha = 0.45f), 4.5f, Offset(w * 0.58f, h * 0.12f))
                drawCircle(p.decoAccent.copy(alpha = 0.4f), 4f, Offset(w * 0.90f, h * 0.38f))
                // 脚下的柔软地影：一大一小两层椭圆，边缘感更软
                val shadow = if (p.isDark) Color.Black else Color(0xFFB07A45)
                drawOval(
                    color = shadow.copy(alpha = if (p.isDark) 0.34f else 0.16f),
                    topLeft = Offset(w * 0.18f, h - 30f),
                    size = Size(w * 0.64f, 30f),
                )
                drawOval(
                    color = shadow.copy(alpha = if (p.isDark) 0.30f else 0.14f),
                    topLeft = Offset(w * 0.26f, h - 24f),
                    size = Size(w * 0.48f, 22f),
                )
            }
            Row(verticalAlignment = Alignment.Bottom) {
                MascotArt(Mascot.DRAGON, size = each)
                // 负间距让双宝肩并肩，像效果图里贴在一起
                MascotArt(Mascot.FROG, size = each, modifier = Modifier.offset(x = (-18).dp))
            }
        }
    }
}

/**
 * 奶龙档案：用户身份卡——一只热爱记录与阅读的奶龙。
 * 统计页和设置页共用，footprint 传现成统计文案即可，不碰数据层。
 */
@Composable
fun NailongProfileCard(footprint: String? = null, modifier: Modifier = Modifier) {
    val p = palette()
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = p.card,
        border = androidx.compose.foundation.BorderStroke(1.dp, p.border),
        shadowElevation = 3.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(64.dp).clip(CircleShape).background(p.decoAccentSoft),
                contentAlignment = Alignment.Center,
            ) {
                MascotArt(Mascot.DRAGON, size = 54.dp, bob = false)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "奶龙档案",
                    fontSize = 17.sp, fontFamily = Fonts.cn,
                    fontWeight = FontWeight.Bold, color = p.textDark, maxLines = 1,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "热爱记录与阅读的奶龙",
                    fontSize = 13.sp, fontFamily = Fonts.cn, color = p.sub,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (footprint != null) {
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(999.dp)).background(p.primarySoft)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            footprint,
                            fontSize = 11.sp, fontFamily = Fonts.cn,
                            fontWeight = FontWeight.SemiBold, color = p.primaryDark, maxLines = 1,
                        )
                    }
                }
            }
            MascotArt(Mascot.FROG, size = 44.dp, bob = false)
        }
    }
}
