package com.diary.lite

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight

/**
 * 字体栈。
 *
 * res/font 里放的是三套自定义字体：阿里妈妈方圆体（可变字重 wght 200–700）、
 * Helvetica Neue Thin Extended（日期大字）、DIN Medium（数字强调）。
 * 缺文件时自动退回系统字体，不会编译失败。
 *
 * 旧版把所有文字都挂在同一档 Thin 上，加粗由系统合成，标题和正文一样虚。
 * 这里把可变字体按字重切成 4 档注册，标题才真的能粗起来。
 */
object Fonts {

    /** 中文正文 / 标题：阿里妈妈方圆体，按字重分档 */
    val cn: FontFamily = variableOrNull("alimama_thin", 200f..700f, FontFamily.SansSerif)

    /** 正文字体（= cn，语义别名） */
    val body: FontFamily get() = cn

    /** 日期大字：Helvetica Neue Thin Extended */
    val day: FontFamily = fontOrNull("helvetica_thin_ex", FontFamily.SansSerif)

    /** 数字强调：DIN Medium */
    val num: FontFamily = fontOrNull("din_medium", FontFamily.SansSerif)

    /** 可变字体：同一 resId 按字重注册多档，缺文件或系统不支持变轴就走 fallback */
    @OptIn(ExperimentalTextApi::class)
    private fun variableOrNull(
        name: String,
        axis: ClosedFloatingPointRange<Float>,
        fallback: FontFamily,
    ): FontFamily {
        val id = fontId(name)
        if (id == 0) return fallback
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) {
            return FontFamily(Font(id, FontWeight.Normal))
        }
        val span = axis.endInclusive - axis.start
        val steps = listOf(
            FontWeight.Light to axis.start,
            FontWeight.Normal to axis.start + span * 0.4f,
            FontWeight.SemiBold to axis.start + span * 0.8f,
            FontWeight.Bold to axis.endInclusive,
        )
        val fonts = steps.mapNotNull { (weight, value) ->
            runCatching {
                Font(
                    resId = id,
                    weight = weight,
                    variationSettings = FontVariation.Settings(FontVariation.weight(value.toInt())),
                )
            }.getOrNull()
        }
        return if (fonts.size == steps.size) FontFamily(fonts) else fallback
    }

    private fun fontOrNull(name: String, vararg fallback: FontFamily): FontFamily {
        val id = fontId(name)
        return if (id != 0) FontFamily(Font(id, FontWeight.Normal))
        else fallback.firstOrNull() ?: FontFamily.Default
    }

    /** 通过反射读 R.font 字段，避免为不存在的字体生成编译期引用 */
    private fun fontId(name: String): Int = try {
        Class.forName("com.diary.lite.R\$font").getField(name).getInt(null)
    } catch (_: Throwable) {
        0
    }
}
