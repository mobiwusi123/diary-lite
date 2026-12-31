package com.modu.wereadlite;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.LeadingMarginSpan;
import android.text.style.UnderlineSpan;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.widget.Scroller;

/**
 * 正文视图：两种翻页模式共用一份正文/高亮/选区数据。
 * - 点击模式（默认）：整章先排成行再按页切，左右点翻页，一页一页看。
 * - 滚动模式：整章一个 StaticLayout，手指拖动 scrollY 实时跟手，松手惯性；
 *   到章底/章顶继续拖则回调切章，像网页一样连续滚动。
 */
public class PageView extends View {

    public interface Callback {
        void onNextChapter();

        void onPrevChapter();

        void onMenu();

        void onPageChanged(int page, int total, int offset);
    }

    /** 长按选择 / 点划线回调，阅读页弹菜单和想法列表用。 */
    public interface SelectListener {
        /** 长按松手后的选区（章内绝对偏移）。 */
        void onSelection(int start, int end);

        /** 点在一条高亮上（kind：1 本地划线 / 2 书友划线）。 */
        void onHighlightTap(int start, int end, int kind);
    }

    /** 高亮种类。 */
    public static final int HL_LOCAL = 1;
    public static final int HL_CLOUD = 2;

    /** 页脚文字来源：整本书进度或按章进度由外部决定。 */
    public interface Footer {
        String caption();

        String pageLabel(int localPage, int localTotal, int offset);

        String percentLabel(int localPage, int localTotal, int offset);
    }

    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rulePaint = new Paint();
    private final Paint footerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint captionPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect tmpRect = new Rect();

    private int inkColor = Color.BLACK;
    private int ruleColor = Color.BLACK;
    private int footerColor = Color.BLACK;
    private int captionColor = 0xFF8A8A8A;
    private int handleColor = 0xFF444444;
    private int selHlColor = 0x4A000000;
    private boolean night;

    /** true 连续滚动；false 左右点击翻页。 */
    private boolean scrollMode;

    private String text = "";
    private int[] starts = new int[]{0};
    private int index;
    private int fontSizeSp = 22;
    private int linePct = 116;
    private int marginDp = 14;
    private int margin;
    private int footerHeight;
    private int indentCells = 4;

    /** 点击模式：当前页的 StaticLayout，starts[index] 对应布局 0 偏移。 */
    private StaticLayout layout;
    private int layoutStart = -1;
    /** 滚动模式：整章一个 StaticLayout，偏移 0 对应正文 0。 */
    private StaticLayout fullLayout;
    private int fullLayoutW = -1;

    /** 滚动模式当前纵向位移（>=0）；0=章首。 */
    private int scrollY;
    private final Scroller scroller;
    private VelocityTracker velocity;

    private boolean footerShown = false;
    private Callback callback;
    private Footer footer;
    private boolean pendingStartAtEnd;

    // ---------------- 划线高亮 + 长按选择 ----------------
    private int[] hlRanges = new int[0];
    private int[] hlKinds = new int[0];
    private SelectListener selectListener;
    private int selStart = -1;
    private int selEnd = -1;
    private boolean selecting;
    private boolean longFired;
    private boolean movedFar;
    private float downX;
    private float downY;
    private float lastY;
    private long downTime;
    /** 选区锚点：按住的那个字符绝对偏移；扩选时一端固定、另一端跟触点。 */
    private int anchor;
    private int autoSkips;
    /** 已发出切章请求、等新正文 setText 回来；期间不再重复回调，避免连点跳章。 */
    private boolean chapterRequested;
    /** 正在拖动的选区把手：0 无，1 起始端，-1 结束端。 */
    private int draggingHandle;
    private android.os.Handler handler = new android.os.Handler();

    private final Runnable longPress = new Runnable() {
        @Override
        public void run() {
            if (movedFar || longFired) return;
            int off = offsetFor(downX, downY);
            if (off < 0) return;
            longFired = true;
            selecting = true;
            selectWord(off);
            anchor = off;
            invalidate();
        }
    };

    public PageView(Context ctx) {
        super(ctx);
        paint.setSubpixelText(false);
        scroller = new Scroller(ctx);
        applyMetrics();
        setNight(Ui.night);
    }

    /** 夜间配色切换：正文字体由 PageView 自绘，必须整套换掉。 */
    public void setNight(boolean dark) {
        night = dark;
        if (dark) {
            inkColor = 0xFFD6DAE1;
            ruleColor = 0xFF3A3F48;
            footerColor = 0xFF9AA2AE;
            captionColor = 0xFF7C8494;
            handleColor = 0xFFB9C0CB;
            selHlColor = 0x4DFFFFFF;
            setBackgroundColor(0xFF15171B);
        } else {
            inkColor = Color.BLACK;
            ruleColor = Color.BLACK;
            footerColor = Color.BLACK;
            captionColor = 0xFF8A8A8A;
            handleColor = 0xFF444444;
            selHlColor = 0x4A000000;
            setBackgroundColor(Color.WHITE);
        }
        paint.setColor(inkColor);
        rulePaint.setColor(ruleColor);
        footerPaint.setColor(footerColor);
        captionPaint.setColor(captionColor);
        handlePaint.setColor(handleColor);
        fullLayout = null;
        layout = null;
        invalidate();
    }

    public boolean isNight() {
        return night;
    }

    /** 切换滚动 / 点击模式，保持当前正文偏移不跳。 */
    public void setScrollMode(boolean scroll) {
        if (scrollMode == scroll) return;
        int off = currentOffset();
        scrollMode = scroll;
        scroller.forceFinished(true);
        // 两种模式切换后都按当前偏移重新定位（滚动定位到对应行，点击定位到对应页）。
        initPosition(off);
    }

    public boolean isScrollMode() {
        return scrollMode;
    }

    public void setCallback(Callback cb) {
        callback = cb;
    }

    public void setFooter(Footer f) {
        footer = f;
        invalidate();
    }

    public void setFontSize(int sp) {
        if (sp < 14) sp = 14;
        if (sp > 40) sp = 40;
        if (sp == fontSizeSp) return;
        fontSizeSp = sp;
        reflow();
    }

    public void setLinePct(int pct) {
        if (pct < 100) pct = 100;
        if (pct > 220) pct = 220;
        if (pct == linePct) return;
        linePct = pct;
        reflow();
    }

    public void setMarginDp(int dp) {
        if (dp < 4) dp = 4;
        if (dp > 56) dp = 56;
        if (dp == marginDp) return;
        marginDp = dp;
        reflow();
    }

    public int linePct() {
        return linePct;
    }

    public int marginDp() {
        return marginDp;
    }

    public void setIndentCells(int cells) {
        if (cells < 0) cells = 0;
        if (cells > 12) cells = 12;
        if (cells == indentCells) return;
        indentCells = cells;
        reflow();
    }

    public int indentCells() {
        return indentCells;
    }

    // ---------------- 划线高亮 ----------------

    /**
     * 设置高亮区间并重绘。区间是章内绝对偏移，与分页/滚动无关。
     * kinds[i]：1 本地划线（深灰底）、2 书友划线（浅灰底）。
     */
    public void setHighlightRanges(int[] ranges, int[] kinds) {
        hlRanges = ranges == null ? new int[0] : ranges;
        hlKinds = kinds == null ? new int[0] : kinds;
        fullLayout = null;
        layout = null;
        invalidate();
    }

    public void setSelectListener(SelectListener l) {
        selectListener = l;
    }

    public void clearSelection() {
        if (!selecting && selStart < 0) return;
        selecting = false;
        selStart = -1;
        selEnd = -1;
        invalidate();
    }

    public boolean hasSelection() {
        return selecting && selStart >= 0 && selEnd > selStart;
    }

    public int selectionStart() {
        return selStart;
    }

    public int selectionEnd() {
        return selEnd;
    }

    public String selectionText() {
        if (!hasSelection()) return "";
        int to = Math.min(selEnd, text.length());
        return text.substring(Math.min(selStart, to), to);
    }

    /** 选区首行在视图里的 Y（含 margin），弹菜单贴着它上方。 */
    public int selectionTop() {
        if (!hasSelection()) return -1;
        int line = lineOfOffset(selStart);
        if (line < 0) return -1;
        Layout l = scrollMode ? fullLayout() : wholeLayout();
        if (l == null) return -1;
        int top = l.getLineTop(line) + margin;
        return scrollMode ? top - scrollY : top;
    }

    /** 字号/行距/边距/缩进变化后重新排版，保持当前阅读位置。 */
    private void reflow() {
        applyMetrics();
        if (getWidth() <= 0 || text.length() == 0) {
            invalidate();
            return;
        }
        int offset = currentOffset();
        clearLayouts();
        paginate();
        initPosition(offset);
        notifyPage();
        invalidate();
    }

    private void applyMetrics() {
        margin = dp(marginDp);
        footerHeight = dp(30);
        applyFontSize();
    }

    public int fontSize() {
        return fontSizeSp;
    }

    public void setFooterShown(boolean shown) {
        if (shown == footerShown) return;
        footerShown = shown;
        invalidate();
    }

    /** 跳到正文里的某个字符偏移（进度滑杆用）。 */
    public void setToOffset(int offset) {
        offset = Math.max(0, Math.min(offset, text.length()));
        if (!scrollMode) {
            int n = pageOf(offset);
            if (n == index) return;
            clearSelection();
            index = n;
            layout = null;
            layoutStart = -1;
        } else {
            clearSelection();
            scroller.forceFinished(true);
            scrollY = yForOffset(offset);
            clampScroll();
        }
        notifyPage();
        invalidate();
    }

    /** 本章当前页 / 本章总页。滚动模式下把当前位置折算成页，供进度面板/页脚用。 */
    public int currentPage() {
        if (scrollMode) {
            int[] pages = pageStartsCache();
            return pageOf(offsetAtTop());
        }
        return index;
    }

    public int totalPages() {
        if (scrollMode) return pageStartsCache().length;
        return starts.length;
    }

    private void applyFontSize() {
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, fontSizeSp,
                getResources().getDisplayMetrics()));
    }

    public void setText(String content, boolean startAtEnd, int offset) {
        text = content == null ? "" : content;
        clearSelection();
        scroller.forceFinished(true);
        scrollY = 0;
        autoSkips = 0;
        chapterRequested = false;
        lastNotifyPage = -1;
        lastNotifyOffset = -1;
        fullLayout = null;
        layout = null;
        layoutStart = -1;
        if (getWidth() > 0) {
            paginate();
            initPosition(offset > 0 ? offset : (startAtEnd ? text.length() : 0));
            notifyPage();
            invalidate();
        } else {
            index = 0;
            pendingStartAtEnd = startAtEnd;
        }
    }

    /** 当前阅读位置对应的章内字符偏移。 */
    public int currentOffset() {
        if (text.length() == 0) return 0;
        return scrollMode ? offsetAtTop() : starts[Math.max(0, Math.min(index, starts.length - 1))];
    }

    public int pageCount() {
        return totalPages();
    }

    public int pageIndex() {
        return currentPage();
    }

    public boolean next() {
        if (scrollMode) {
            scroller.forceFinished(true);
            scrollBy(getHeight() - margin - footerInset() - dp(8));
            return true;
        }
        if (index < starts.length - 1) {
            clearSelection();
            index++;
            layout = null;
            notifyPage();
            invalidate();
            return true;
        }
        requestNextChapter();
        return false;
    }

    public boolean prev() {
        if (scrollMode) {
            scroller.forceFinished(true);
            scrollBy(-(getHeight() - margin - footerInset() - dp(8)));
            return true;
        }
        if (index > 0) {
            clearSelection();
            index--;
            layout = null;
            notifyPage();
            invalidate();
            return true;
        }
        requestPrevChapter();
        return false;
    }

    private void requestNextChapter() {
        if (chapterRequested || callback == null) return;
        chapterRequested = true;
        callback.onNextChapter();
    }

    private void requestPrevChapter() {
        if (chapterRequested || callback == null) return;
        chapterRequested = true;
        callback.onPrevChapter();
    }

    /** 切章失败或已到全书末尾时放开锁，允许用户再次翻页。 */
    public void clearChapterRequest() {
        chapterRequested = false;
    }

    private void notifyPage() {
        // 滚动模式每一帧都在动，进度落盘做节流：只有当前位置对应的页/百分比
        // 真的变了才回调，避免 scroll 时每帧一次 commit() 把主线程拖卡。
        if (scrollMode) {
            int cur = currentOffset();
            if (lastNotifyPage == currentPage() && lastNotifyOffset / 100 == cur / 100) return;
            lastNotifyPage = currentPage();
            lastNotifyOffset = cur;
        }
        if (callback != null) callback.onPageChanged(currentPage(), totalPages(), currentOffset());
    }

    private int lastNotifyPage = -1;
    private int lastNotifyOffset = -1;

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        int before = currentOffset();
        clearLayouts();
        paginate();
        initPosition(before > 0 ? before : (pendingStartAtEnd ? text.length() : 0));
        pendingStartAtEnd = false;
        notifyPage();
    }

    // ---------------- 排版 ----------------

    private void clearLayouts() {
        fullLayout = null;
        fullLayoutW = -1;
        layout = null;
        layoutStart = -1;
    }

    private float lineSpacing() {
        return linePct / 100f;
    }

    private int contentWidth() {
        return getWidth() - margin * 2;
    }

    private int footerInset() {
        return footerShown ? footerHeight : 0;
    }

    private int contentHeight() {
        return getHeight() - margin - footerInset();
    }

    /** 段落首行缩进只加 LeadingMarginSpan，不改正文字符，偏移与原文完全一致。 */
    private CharSequence styledParagraphs(int start, int end) {
        CharSequence raw = text.subSequence(start, end);
        if (start >= end) return raw;
        SpannableStringBuilder ssb = new SpannableStringBuilder(raw);
        int n = ssb.length();
        int want = (int) (paint.getTextSize() * 0.5f * indentCells + 0.5f);
        int para = 0;
        boolean fresh = start == 0 || text.charAt(start - 1) == '\n';
        boolean anySpan = indentCells > 0 || hlRanges.length > 0;
        if (!anySpan) return raw;
        for (int i = 0; i <= n; i++) {
            if (i < n && ssb.charAt(i) != '\n') continue;
            if (fresh && i > para && indentCells > 0) {
                int extra = want - leadingBlankWidth(ssb, para, i);
                if (extra > 0) {
                    ssb.setSpan(new LeadingMarginSpan.Standard(extra, 0), para, i,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            para = i + 1;
            fresh = true;
        }
        // 划线作为 span 进布局，滚动/分页时都跟着正文一起画，位置最准。
        applyHighlightSpans(ssb, start);
        return ssb;
    }

    private int leadingBlankWidth(CharSequence s, int from, int to) {
        float w = 0f;
        for (int i = from; i < to; i++) {
            char c = s.charAt(i);
            if (c != ' ' && c != '\t' && c != '\r' && c != '　' && c != '\u00a0') break;
            w += paint.measureText(String.valueOf(c));
        }
        return (int) w;
    }

    /** 划线：在文字下方画一条线（系统下划线），不铺底色。 */
    private void applyHighlightSpans(SpannableStringBuilder ssb, int pageStart) {
        int pageEnd = pageStart + ssb.length();
        for (int i = 0; i + 1 < hlRanges.length; i += 2) {
            int s = Math.max(hlRanges[i], pageStart);
            int e = Math.min(hlRanges[i + 1], pageEnd);
            if (e <= s) continue;
            ssb.setSpan(new UnderlineSpan(), s - pageStart, e - pageStart,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private StaticLayout layoutOf(int start, int end, int width) {
        return new StaticLayout(styledParagraphs(start, end), paint, width,
                Layout.Alignment.ALIGN_NORMAL, lineSpacing(), 0f, false);
    }

    /** 整章排版；高亮 span 也在里面。返回后全章字符偏移 = StaticLayout 偏移。 */
    private StaticLayout fullLayout() {
        int w = contentWidth();
        if (w <= 0 || text.length() == 0) return null;
        if (fullLayout != null && fullLayoutW == w) return fullLayout;
        fullLayout = layoutOf(0, text.length(), w);
        fullLayoutW = w;
        return fullLayout;
    }

    /** 点击模式分页：整章排一次，按页高切页，避免每页重复测量整章。 */
    private void paginate() {
        int w = contentWidth();
        int h = contentHeight();
        if (w <= 0 || h <= 0 || text.length() == 0) {
            starts = new int[]{0};
            index = 0;
            return;
        }
        StaticLayout full = fullLayout();
        int lines = full.getLineCount();
        int[] lineStart = new int[lines];
        int[] lineTop = new int[lines];
        int[] lineBottom = new int[lines];
        for (int i = 0; i < lines; i++) {
            lineStart[i] = full.getLineStart(i);
            lineTop[i] = full.getLineTop(i);
            lineBottom[i] = full.getLineBottom(i);
        }
        starts = Pager.pageStarts(lineStart, lineTop, lineBottom, lines, h);
    }

    /** 滚动模式也用一套分页做页脚/进度，但只算不画。 */
    private int[] pageStartsCache() {
        if (scrollMode && starts.length <= 1 && text.length() > 0) paginate();
        return starts;
    }

    private int pageOf(int offset) {
        int p = 0;
        for (int i = 0; i < starts.length; i++) {
            if (starts[i] <= offset) p = i;
            else break;
        }
        return p;
    }

    private void initPosition(int offset) {
        offset = Math.max(0, Math.min(offset, text.length()));
        if (scrollMode) {
            scrollY = yForOffset(offset);
            clampScroll();
        } else {
            index = pageOf(offset);
            layout = null;
            layoutStart = -1;
        }
    }

    /** 触点 → 章内字符偏移；越界返回 -1。 */
    private int offsetFor(float x, float y) {
        Layout l = scrollMode ? fullLayout() : wholeLayout();
        if (l == null || l.getLineCount() == 0) return -1;
        int ly = (int) (y - margin) + (scrollMode ? scrollY : 0);
        int line = l.getLineForVertical(ly);
        if (line < 0 || line >= l.getLineCount()) return -1;
        int off = l.getOffsetForHorizontal(line, x - margin);
        off = Math.max(0, Math.min(off, l.getText().length()));
        int base = scrollMode ? 0 : starts[index];
        return base + off;
    }

    /**
     * 拖把手专用偏移映射：手柄圆点画在行底下方 dp(8)，手指按在圆上时 y 已经落到
     * 下一行，用普通 offsetFor 会取到下一行行首——这就是"前面一个光标一拖就选整行、
     * 还改不回来"的根因。这里先把 y 回退手柄偏移，再取所在行 + 水平字符位置。
     */
    private int offsetForHandle(float px, float py) {
        Layout l = scrollMode ? fullLayout() : wholeLayout();
        if (l == null || l.getLineCount() == 0) return -1;
        int ly = (int) (py - margin - dp(8)) + (scrollMode ? scrollY : 0);
        int line = l.getLineForVertical(ly);
        if (line < 0) line = 0;
        if (line >= l.getLineCount()) line = l.getLineCount() - 1;
        int off = l.getOffsetForHorizontal(line, px - margin);
        off = Math.max(0, Math.min(off, l.getText().length()));
        int base = scrollMode ? 0 : starts[index];
        return base + off;
    }

    /** 整章布局命中缓存时返回，供触点映射和外部查询用。 */
    private Layout wholeLayout() {
        int w = contentWidth();
        if (scrollMode || w <= 0 || starts.length == 0) return null;
        if (layout != null && layoutStart == starts[index]) return layout;
        int end = pageDrawEnd();
        if (end <= starts[index]) return null;
        layout = layoutOf(starts[index], end, w);
        layoutStart = starts[index];
        return layout;
    }

    private StaticLayout ensureLayout() {
        if (layout != null && layoutStart == starts[index]) return layout;
        int w = contentWidth();
        if (w <= 0 || starts.length == 0) return null;
        int end = pageDrawEnd();
        if (end <= starts[index]) return null;
        layout = layoutOf(starts[index], end, w);
        layoutStart = starts[index];
        return layout;
    }

    private int pageDrawEnd() {
        int end = index + 1 < starts.length ? starts[index + 1] : text.length();
        if (end > starts[index] && text.charAt(end - 1) == '\n') end--;
        return end;
    }

    private int lineOfOffset(int absOffset) {
        Layout l = scrollMode ? fullLayout() : wholeLayout();
        if (l == null) return -1;
        int rel = Math.max(0, Math.min(absOffset - (scrollMode ? 0 : starts[index]),
                l.getText().length() - 1));
        return l.getLineForOffset(rel);
    }

    // ---------------- 滚动引擎 ----------------

    private int maxScroll() {
        StaticLayout l = fullLayout();
        if (l == null) return 0;
        return Math.max(0, l.getHeight() - contentHeight());
    }

    private void clampScroll() {
        int max = maxScroll();
        if (scrollY < 0) scrollY = 0;
        if (scrollY > max) scrollY = max;
    }

    private void scrollBy(int dy) {
        scrollY += dy;
        int max = maxScroll();
        if (scrollY > max) {
            int over = scrollY - max;
            scrollY = max;
            if (over > dp(24) && autoSkips < 6) {
                autoSkips++;
                scrollY = 0;
                requestNextChapter();
            }
        } else if (scrollY < 0) {
            int over = -scrollY;
            scrollY = 0;
            if (over > dp(24) && autoSkips < 6) {
                autoSkips++;
                requestPrevChapter();
            }
        }
        notifyPage();
        invalidate();
    }

    /** 章内字符偏移 → 滚动位移（定位到该字符所在行的顶部）。 */
    private int yForOffset(int offset) {
        StaticLayout l = fullLayout();
        if (l == null || text.length() == 0) return 0;
        int rel = Math.max(0, Math.min(offset, text.length() - 1));
        int line = l.getLineForOffset(rel);
        return Math.max(0, l.getLineTop(line));
    }

    /** 当前可视顶部对应的章内字符偏移。 */
    private int offsetAtTop() {
        StaticLayout l = fullLayout();
        if (l == null || text.length() == 0) return 0;
        int line = l.getLineForVertical(scrollY);
        if (line < 0) line = 0;
        if (line >= l.getLineCount()) line = l.getLineCount() - 1;
        return l.getLineStart(line);
    }

    // ---------------- 取词 / 扩选 ----------------

    /** 中文单字也算 CJK（含扩展 A 区与兼容表意文字）。 */
    private boolean isCjk(char c) {
        return (c >= '\u4E00' && c <= '\u9FFF')
                || (c >= '\u3400' && c <= '\u4DBF')
                || (c >= '\uF900' && c <= '\uFAFF');
    }

    private boolean isSentenceBreak(char c) {
        return c == '。' || c == '！' || c == '？' || c == '；' || c == '，'
                || c == '、' || c == '：' || c == '…' || c == '\n'
                || c == '.' || c == '!' || c == '?' || c == ';' || c == ',';
    }

    /**
     * 长按取词：拉丁/数字取连续段；中文取一个短句——从按住位置向前后扩到最近标点，
     * 最多 12 字、最少包含按住字本身。拖动把手可继续逐字扩选。
     */
    private void selectWord(int off) {
        if (text.length() == 0) return;
        off = Math.max(0, Math.min(off, text.length() - 1));
        int s = off;
        int e = off + 1;
        char c = text.charAt(off);
        if (c < 128 && Character.isLetterOrDigit(c)) {
            while (s > 0 && Character.isLetterOrDigit(text.charAt(s - 1))) s--;
            while (e < text.length() && Character.isLetterOrDigit(text.charAt(e))) e++;
        } else if (isCjk(c)) {
            final int LIMIT = 12;
            int left = 0;
            while (s > 0 && left < LIMIT && !isSentenceBreak(text.charAt(s - 1))) {
                s--;
                left++;
            }
            int right = 0;
            while (e < text.length() && right < LIMIT && !isSentenceBreak(text.charAt(e))) {
                e++;
                right++;
            }
        }
        wordStart = s;
        wordEnd = e;
        selStart = s;
        selEnd = e;
    }

    private int wordStart;
    private int wordEnd;

    /** 拖动扩选：以 anchor 为固定端，触点在锚左边就向左扩，在右边就向右扩。 */
    private void extendSelection(float x, float y) {
        int off = offsetFor(x, y);
        if (off < 0) return;
        int oldS = selStart;
        int oldE = selEnd;
        if (off < wordStart) {
            // 拖到词左边：左端跟手，右端固定在词尾
            selStart = off;
            selEnd = wordEnd;
        } else if (off >= wordEnd) {
            // 拖到词右边：右端跟手，左端固定在词首
            selStart = wordStart;
            selEnd = Math.min(off + 1, text.length());
        } else {
            // 还在初始词内（含锚点两侧）：保持原词，不缩窄
            selStart = wordStart;
            selEnd = wordEnd;
        }
        if (selEnd <= selStart) selEnd = selStart + 1;
        if (oldS != selStart || oldE != selEnd) invalidate();
    }

    // ---------------- 绘制 ----------------

    @Override
    protected void onDraw(Canvas canvas) {
        StaticLayout l;
        int baseX = margin;
        int baseY = margin;
        if (scrollMode) {
            l = fullLayout();
            if (l == null) return;
            canvas.save();
            canvas.clipRect(margin, margin, getWidth() - margin, getHeight() - footerInset());
            canvas.translate(baseX, baseY - scrollY);
            l.draw(canvas);
            if (hasSelection()) drawSelection(canvas, l, 0);
            if (hasSelection()) drawHandles(canvas, l, 0);
            canvas.restore();
        } else {
            l = ensureLayout();
            int end = pageDrawEnd();
            if (l == null || layoutStart != starts[index]) {
                l = layoutOf(starts[index], end, contentWidth());
                layout = l;
                layoutStart = starts[index];
            }
            canvas.save();
            canvas.translate(baseX, baseY);
            l.draw(canvas);
            if (hasSelection()) drawSelection(canvas, l, starts[index]);
            if (hasSelection()) drawHandles(canvas, l, starts[index]);
            canvas.restore();
        }

        if (!footerShown) return;
        int baseLine = getHeight() - dp(9);
        int ruleY = baseLine - dp(18);
        canvas.drawLine(margin, ruleY, getWidth() - margin, ruleY, rulePaint);

        int page = currentPage();
        int total = totalPages();
        int at = currentOffset();
        footerPaint.setTextSize(dp(11));
        String left = footer == null ? null : footer.pageLabel(page, total, at);
        String right = footer == null ? null : footer.percentLabel(page, total, at);
        if (left == null) left = (page + 1) + "/" + total;
        if (right == null) right = percent();
        float leftW = footerPaint.measureText(left);
        float rightW = right.length() == 0 ? 0f : footerPaint.measureText(right);
        canvas.drawText(left, margin, baseLine, footerPaint);
        if (rightW > 0f) canvas.drawText(right, getWidth() - margin - rightW, baseLine, footerPaint);

        captionPaint.setTextSize(dp(10));
        String cap = footer == null ? "" : footer.caption();
        if (cap == null) cap = "";
        if (cap.length() > 0) {
            float gap = dp(10);
            float avail = getWidth() - margin * 2f - leftW - rightW - gap * 2f;
            if (avail > dp(36)) {
                CharSequence e = TextUtils.ellipsize(cap, captionPaint, avail,
                        TextUtils.TruncateAt.END);
                String s = e.toString();
                float capW = captionPaint.measureText(s);
                float capX = margin + leftW + gap + (avail - capW) / 2f;
                canvas.drawText(s, capX, baseLine, captionPaint);
            }
        }
    }

    /** 选区底色直接画在已排好的布局上，不进 layout、不用反复重建 span。 */
    private void drawSelection(Canvas canvas, Layout l, int base) {
        int s = Math.max(selStart, base);
        int e = Math.min(selEnd, base + l.getText().length());
        if (e <= s) return;
        int lineS = l.getLineForOffset(s - base);
        int lineE = l.getLineForOffset(Math.min(e - base, l.getText().length()) - 1);
        handlePaint.setColor(selHlColor);
        for (int line = lineS; line <= lineE && line < l.getLineCount(); line++) {
            int lo = l.getLineStart(line);
            int hi = l.getLineEnd(line);
            int a = Math.max(lo, s - base);
            int b = Math.min(hi, e - base);
            if (b <= a) continue;
            float x1 = l.getPrimaryHorizontal(a);
            float x2 = l.getPrimaryHorizontal(b);
            int top = l.getLineTop(line);
            int bot = l.getLineBottom(line);
            if (x2 <= x1) {
                // 行首/行尾接管：整行高亮（软换行处 text 没字符，但视觉上属于选区）
                x1 = 0;
                x2 = l.getWidth();
            }
            canvas.drawRect(x1, top, x2, bot, handlePaint);
        }
        handlePaint.setColor(handleColor);
    }

    /** 选区两端的拖动手柄：一条竖线 + 底部小圆点。 */
    private void drawHandles(Canvas canvas, Layout l, int base) {
        int[][] ends = {{selStart, 1}, {selEnd - 1, -1}};
        for (int[] spec : ends) {
            int rel = Math.max(0, Math.min(spec[0] - base, l.getText().length() - 1));
            int line = l.getLineForOffset(rel);
            if (line < 0 || line >= l.getLineCount()) continue;
            float x = l.getPrimaryHorizontal(rel);
            int top = l.getLineTop(line);
            int bot = l.getLineBottom(line);
            canvas.drawLine(x, top, x, bot + dp(6), handlePaint);
            canvas.drawCircle(x, bot + dp(8), dp(4), handlePaint);
        }
    }

    private String percent() {
        if (text.length() == 0) return "";
        int p = currentOffset() * 100 / Math.max(1, text.length());
        return p + "%";
    }

    // ---------------- 触摸 ----------------

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (scrollMode && action != MotionEvent.ACTION_DOWN && velocity == null) {
            velocity = VelocityTracker.obtain();
        }
        if (scrollMode && velocity != null) velocity.addMovement(event);

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                lastY = downY;
                downTime = System.currentTimeMillis();
                movedFar = false;
                longFired = false;
                draggingHandle = 0;
                scroller.forceFinished(true);
                if (scrollMode && velocity != null) {
                    velocity.clear();
                    velocity.addMovement(event);
                }
                // 已有选区时先看是否按在某个把手上：是的话直接进拖把手模式，
                // 不再等长按、也不当滚动。这是"拖动选择不了"的关键修复。
                if (hasSelection()) {
                    int h = handleHit(event.getX(), event.getY());
                    if (h != 0) {
                        draggingHandle = h;
                        longFired = true;
                        selecting = true;
                        anchor = h == 1 ? selStart : selEnd - 1;
                        handler.removeCallbacks(longPress);
                        return true;
                    }
                }
                handler.postDelayed(longPress, 420);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (draggingHandle != 0) {
                    int off = offsetForHandle(event.getX(), event.getY());
                    if (off >= 0) {
                        if (draggingHandle == 1) {
                            // 拖起始端：左端跟手，不能超过结束端前一个字
                            selStart = Math.min(off, selEnd - 1);
                        } else {
                            // 拖结束端：右端跟手，不能超过起始端后一个字
                            selEnd = Math.max(off + 1, selStart + 1);
                        }
                        invalidate();
                    }
                    if (Math.abs(event.getY() - downY) > dp(64)) autoScrollWhileSelecting(event.getY());
                    lastY = event.getY();
                    return true;
                }
                if (scrollMode) {
                    float y = event.getY();
                    float dy = y - lastY;
                    if (selecting && longFired) {
                        extendSelection(event.getX(), y);
                        if (Math.abs(y - downY) > dp(64)) autoScrollWhileSelecting(y);
                    } else {
                        if (Math.abs(y - downY) > dp(10) || Math.abs(event.getX() - downX) > dp(10)) {
                            movedFar = true;
                            handler.removeCallbacks(longPress);
                        }
                        if (movedFar) scrollBy(-(int) dy);
                    }
                    lastY = y;
                    return true;
                }
                if (Math.abs(event.getX() - downX) > dp(16)
                        || Math.abs(event.getY() - downY) > dp(16)) {
                    movedFar = true;
                    if (!longFired) handler.removeCallbacks(longPress);
                }
                if (selecting && longFired) extendSelection(event.getX(), event.getY());
                return true;
            case MotionEvent.ACTION_UP:
                handler.removeCallbacks(longPress);
                if (draggingHandle != 0) {
                    draggingHandle = 0;
                    // 拖完把手：更新菜单里的选区文字
                    notifySelection();
                    recycleVelocity();
                    return true;
                }
                if (scrollMode && movedFar && !selecting && !longFired && velocity != null) {
                    velocity.computeCurrentVelocity(1000);
                    int vy = (int) -velocity.getYVelocity();
                    int max = maxScroll();
                    // 允许惯性越过章尾一段，computeScroll 检测到越界后自动切下一章
                    scroller.fling(0, scrollY, 0, vy, 0, 0,
                            -Math.max(dp(240), Math.abs(vy) / 3),
                            max + Math.max(dp(240), Math.abs(vy) / 3));
                    recycleVelocity();
                    postInvalidate();
                    return true;
                }
                recycleVelocity();
                return onUp(event);
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longPress);
                recycleVelocity();
                return true;
            default:
                return true;
        }
    }

    private void recycleVelocity() {
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
    }

    /**
     * 判断触点是否落在选区把手上。返回 1=起始端，-1=结束端，0=没命中。
     * 手柄画在 (x, lineBottom+dp(8))，x 是字符的水平位置；命中半径放宽到 dp(28)，
     * 手指粗也好点中。滚动模式下要把 scrollY 换算回布局坐标。
     */
    private int handleHit(float px, float py) {
        Layout l = scrollMode ? fullLayout() : wholeLayout();
        if (l == null) return 0;
        int base = scrollMode ? 0 : starts[index];
        int radius = dp(28);
        int[][] ends = {{selStart, 1}, {selEnd - 1, -1}};
        for (int[] spec : ends) {
            int rel = Math.max(0, Math.min(spec[0] - base, l.getText().length() - 1));
            int line = l.getLineForOffset(rel);
            if (line < 0 || line >= l.getLineCount()) continue;
            float x = l.getPrimaryHorizontal(rel) + (scrollMode ? margin : margin);
            float y = l.getLineBottom(line) + dp(8) + (scrollMode ? margin - scrollY : margin);
            if (Math.abs(px - x) <= radius && Math.abs(py - y) <= radius) return spec[1];
        }
        return 0;
    }

    /** 选中状态下拖到屏幕边缘自动滚屏，方便选到更远处的字。 */
    private void autoScrollWhileSelecting(float y) {
        int edge = dp(60);
        if (y < margin + edge) scrollBy(-dp(18));
        else if (y > getHeight() - footerInset() - edge) scrollBy(dp(18));
    }

    @Override
    public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            int max = maxScroll();
            int curr = scroller.getCurrY();
            // 惯性滑动冲过章尾（或章首）时接着读下一章，别把内容截在“最后一章”
            if (max > 0 && curr - max > dp(24)) {
                scroller.forceFinished(true);
                scrollY = max;
                notifyPage();
                invalidate();
                if (autoSkips < 6) {
                    autoSkips++;
                    requestNextChapter();
                }
                return;
            }
            if (curr < -dp(24)) {
                scroller.forceFinished(true);
                scrollY = 0;
                notifyPage();
                invalidate();
                if (autoSkips < 6) {
                    autoSkips++;
                    requestPrevChapter();
                }
                return;
            }
            scrollY = Math.max(0, Math.min(curr, max));
            notifyPage();
            invalidate();
            postInvalidate();
        }
    }

    private boolean onUp(MotionEvent event) {
        float x = event.getX();
        if (longFired) {
            if (selecting) notifySelection();
            return true;
        }
        if (movedFar) return true; // 拖动过不算点击
        int w = getWidth();
        int off = offsetFor(x, event.getY());
        if (selStart >= 0 && off >= selStart && off < selEnd) return true;
        boolean dismissedSel = false;
        if (selStart >= 0) {
            clearSelection();
            if (selectListener != null) selectListener.onHighlightTap(-1, -1, 0);
            dismissedSel = true;
        }
        if (!dismissedSel && off >= 0) {
            for (int i = 0; i + 1 < hlRanges.length; i += 2) {
                int e = hlRanges[i + 1];
                if (off >= hlRanges[i] && off < e) {
                    int kind = i / 2 < hlKinds.length ? hlKinds[i / 2] : HL_CLOUD;
                    if (selectListener != null) {
                        selectListener.onHighlightTap(hlRanges[i], e, kind);
                    }
                    return true;
                }
            }
        }
        if (x < w * 0.28f) prev();
        else if (x > w * 0.72f) next();
        else if (callback != null) callback.onMenu();
        return true;
    }

    private void notifySelection() {
        if (selectListener != null && selEnd > selStart) {
            selectListener.onSelection(selStart, selEnd);
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

}
