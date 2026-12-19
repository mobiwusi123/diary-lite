package com.modu.wereadlite;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.widget.TextView;

/** 极简配色与控件工厂：墨水屏只有黑白灰，不用任何主题色。
 *  灰阶刻度对齐微信读书墨水屏官方 8 级色板（从官方客户端还原）。
 *  夜间配色由 ReaderActivity 启动时 applyNight 一次设定；阅读页单实例，
 *  这些静态字段在整页生命周期内稳定，所有引用 Ui.INK 的地方自动跟随。 */
final class Ui {

    static int INK = 0xFF212832;   // 主文字/图标，官方最深墨色
    static int SUB = 0xFF595959;   // 次要文字
    static int LIGHT = 0xFFA0A0A0; // 弱化文字
    static int LINE = 0xFFE0E0E0;  // 分割线
    static int TILE = 0xFFF2F2F2;  // 卡片/按钮底色
    static int BG = 0xFFFFFFFF;    // 页面/面板/列表底色
    static int ON_INK = 0xFFFFFFFF;// INK 实心底上的文字
    static int CURRENT_BG = 0xFFF6F2E8; // 目录「当前读到」行底色
    static int GOLD = 0xFFA8782C;  // 「当前读到」图标/文字
    static int GOLD_SUB = 0xFFB0A48C;
    static boolean night = false;
    static final String APP_NAME = "阅记";

    /** 夜间配色：深色底 + 浅墨字；所有面板、列表、卡片统一切过去。 */
    static void applyNight(boolean dark) {
        night = dark;
        if (dark) {
            INK = 0xFFE3E6EC;
            SUB = 0xFFADB5C2;
            LIGHT = 0xFF7C8494;
            LINE = 0xFF2C3038;
            TILE = 0xFF262A32;
            BG = 0xFF15171B;
            ON_INK = 0xFF15171B;
            CURRENT_BG = 0xFF2B2518;
            GOLD = 0xFFD2AC6B;
            GOLD_SUB = 0xFF9E8C69;
        } else {
            INK = 0xFF212832;
            SUB = 0xFF595959;
            LIGHT = 0xFFA0A0A0;
            LINE = 0xFFE0E0E0;
            TILE = 0xFFF2F2F2;
            BG = 0xFFFFFFFF;
            ON_INK = 0xFFFFFFFF;
            CURRENT_BG = 0xFFF6F2E8;
            GOLD = 0xFFA8782C;
            GOLD_SUB = 0xFFB0A48C;
        }
    }

    private Ui() {
    }

    static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    static GradientDrawable box(int fill, int strokeColor, int strokeWidth, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        if (strokeWidth > 0) d.setStroke(strokeWidth, strokeColor);
        d.setCornerRadius(radius);
        return d;
    }

    static GradientDrawable oval(int fill) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fill);
        return d;
    }

    static TextView text(Context c, CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** 底栏和关于页的版本号取自包信息，免得和 manifest 里的 versionName 各写一份。 */
    static String version(Context c) {
        String v = "";
        try {
            v = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            v = "";
        }
        if (v == null) v = "";
        return v.length() == 0 ? APP_NAME : APP_NAME + " " + v;
    }

    /** 行距百分比转成倍数显示（108 -> 1.08）。手拼，不用 String.format：部分地区设置下它会给出逗号小数点。 */
    static String lineSpacing(int pct) {
        return (pct / 100) + "." + String.valueOf(100 + pct % 100).substring(1);
    }

    /** 阅读时长：云端给的是秒。不足一分钟不显示 0，免得看着像没读。 */
    static String duration(int seconds) {
        if (seconds < 0) return "";
        if (seconds < 60) return "不足 1 分钟";
        int m = seconds / 60;
        if (m < 60) return m + " 分钟";
        int h = m / 60;
        int rest = m % 60;
        return rest == 0 ? h + " 小时" : h + " 小时 " + rest + " 分";
    }
}
