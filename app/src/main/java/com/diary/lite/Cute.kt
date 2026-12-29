package com.diary.lite

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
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
            .offset(y = (-lift * 4).dp),
    )
}

/** 空状态的双人组：小龙 + 小蛙并排。 */
@Composable
fun MascotDuo(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
        MascotArt(Mascot.DRAGON, size = 168.dp)
        MascotArt(Mascot.FROG, size = 168.dp)
    }
}
