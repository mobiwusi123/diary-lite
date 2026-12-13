package com.diary.lite

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

/**
 * 字体栈。
 *
 * 原版「一本日记」用的是三套自定义字体。为了让这个仓库本身可以直接 clone 下来编译，
 * 仓库里默认不放字体文件 —— 需要的字体请自行放进 app/src/main/res/font/，
 * 文件名与下方常量一致即可自动生效；缺文件时自动退回系统字体，不会编译失败。
 *
 * 下载方式见 README 的「字体」一节。
 */
object Fonts {

    /** 中文正文字体：阿里妈妈方圆体 Thin（免费商用，可自行下载） */
    val cn: FontFamily = fontOrNull(
        "alimama_thin",
        FontFamily.Default,
        FontFamily.SansSerif,
    )

    /** 日期大字：Helvetica Neue Thin Extended（商业字体，仓库不内嵌） */
    val day: FontFamily = fontOrNull(
        "helvetica_thin_ex",
        FontFamily.SansSerif,
    )

    /** 数字强调：DIN Medium（商业字体，仓库不内嵌） */
    val num: FontFamily = fontOrNull(
        "din_medium",
        FontFamily.SansSerif,
        FontFamily.Monospace,
    )

    /**
     * 按名字查找 R.font.<name>，找不到就走 fallback 链。
     *
     * 只在编译期生成的 R 表里查，因此缺文件时返回 fallback，不会抛异常。
     */
    private fun fontOrNull(name: String, vararg fallback: FontFamily): FontFamily {
        val id = fontId(name)
        return if (id != 0) {
            FontFamily(Font(id, FontWeight.Normal))
        } else {
            fallback.firstOrNull() ?: FontFamily.Default
        }
    }

    /** 通过反射读 R.font 字段，避免为不存在的字体生成编译期引用 */
    private fun fontId(name: String): Int = try {
        Class.forName("com.diary.lite.R\$font")
            .getField(name)
            .getInt(null)
    } catch (_: Throwable) {
        0
    }
}
