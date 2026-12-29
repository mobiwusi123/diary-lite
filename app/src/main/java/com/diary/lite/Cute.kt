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
import androidx.compose.ui.graphics.graphicsLayer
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
    zoom: Float = 1f,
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
            .offset(y = (-lift * 5).dp)
            // 吉祥物图是竖版，塞进圆圈/胶囊会显得小；zoom 放大填满，头往下挪一点不被裁
            .graphicsLayer(
                scaleX = zoom,
                scaleY = zoom,
                translationY = if (zoom > 1f) size.value * 0.10f else 0f,
            ),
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
        val each = minOf(available / 2, 192.dp)
        Box(
            Modifier.fillMaxWidth().height(each + 30.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Canvas(Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                // 身后的小装饰（先画，吉祥物压在上面）
                drawSparkle(Offset(w * 0.08f, h * 0.20f), 13f, Color(0xFFFFC94D).copy(alpha = 0.85f))
                drawSparkle(Offset(w * 0.92f, h * 0.16f), 16f, p.primary.copy(alpha = 0.55f))
                drawSparkle(Offset(w * 0.50f, h * 0.07f), 10f, Color(0xFFF58AA2).copy(alpha = 0.8f))
                drawSparkle(Offset(w * 0.84f, h * 0.48f), 9f, Color(0xFFFFC94D).copy(alpha = 0.7f))
                drawHeart(Offset(w * 0.17f, h * 0.46f), 22f, Color(0xFFF58AA2).copy(alpha = 0.75f))
                drawHeart(Offset(w * 0.88f, h * 0.70f), 17f, Color(0xFFF58AA2).copy(alpha = 0.55f))
                drawCircle(p.primary.copy(alpha = 0.35f), 6f, Offset(w * 0.28f, h * 0.14f))
                drawCircle(Color(0xFFFFC94D).copy(alpha = 0.65f), 5f, Offset(w * 0.70f, h * 0.24f))
                drawCircle(Color(0xFF7ED491).copy(alpha = 0.6f), 7f, Offset(w * 0.05f, h * 0.68f))
                drawCircle(p.primary.copy(alpha = 0.28f), 4.5f, Offset(w * 0.62f, h * 0.10f))
                // 脚下的柔软地影：一大一小两层椭圆，边缘感更软
                val shadow = if (p.isDark) Color.Black else Color(0xFFB07A45)
                drawOval(
                    color = shadow.copy(alpha = if (p.isDark) 0.34f else 0.16f),
                    topLeft = Offset(w * 0.10f, h - 30f),
                    size = Size(w * 0.80f, 30f),
                )
                drawOval(
                    color = shadow.copy(alpha = if (p.isDark) 0.30f else 0.14f),
                    topLeft = Offset(w * 0.20f, h - 24f),
                    size = Size(w * 0.60f, 22f),
                )
            }
            Row(verticalAlignment = Alignment.Bottom) {
                MascotArt(Mascot.DRAGON, size = each)
                MascotArt(Mascot.FROG, size = each)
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
                Modifier.size(64.dp).clip(CircleShape).background(p.primarySoft),
                contentAlignment = Alignment.Center,
            ) {
                MascotArt(Mascot.DRAGON, size = 62.dp, bob = false, zoom = 1.55f)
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
            MascotArt(Mascot.FROG, size = 44.dp, bob = false, zoom = 1.15f)
        }
    }
}
