package com.hytrans.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristic;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;
import android.util.Log;
import android.graphics.text.LineBreaker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 悬浮译文块离屏渲染器（后台线程；0.8 穿透窗口补偿 + 逐像素预补偿来自 longmaotrans 经验，
 * 排版与覆盖形态按文档/阅读效果优化，参考 PlayTranslate 的原位替换覆盖层）。
 *
 * <p>0.8 穿透窗口补偿：所有绘制目标色收敛在安全色域 [51,204]，输出 = (目标×255 - 51×F)/204，
 * 成屏 == 目标色且不留原文残影。
 * <ul>
 *   <li>小圆角统一底板：译文块使用统一 5dp 小圆角纯色矩形（无描边、无文字描边），
 *       抗锯齿边缘按实际底帧像素做 alpha 混合后再预补偿，圆角过渡自然且不出现硬边；</li>
 *   <li>统一底色：整屏所有译文块共用同一套主题配色（浅色暖纸底 + 深墨字 / 深色底 + 浅字），
 *       两种主题均在 [51,204] 安全色域内且对比度 ≥4.5；</li>
 *   <li>自适应排版（参考 {@link AdaptiveLayout}）：
 *       <b>P1/P2</b> 优先在原始块位置完整替换/换行；<b>P3</b> 使用原位核心区向上下左右有界扩展，
 *       在「向下 / 四周 / 向上」锚点中择优；<b>P4</b> 在首选最小可读字号 5.5sp 以上用真实字体度量二分
 *       最大可容纳字号；<b>P5</b> 仍放不下时在原文附近空白寻找气泡位置（上下左右，按距离与字体评分）；
 *       <b>P6</b> 全部放不下时才截断为省略号并保留完整译文，通过设置面板查看全文；</li>
 *   <li>优先级与碰撞：按标题/按钮 &gt; 正文 &gt; 小字号辅助标签排序，高优先级先翻译先占位；
 *       骨架只覆盖原框不额外占空白，译文面板按实际尺寸动态避让其他原文块与已放置译文块；</li>
 *   <li>RTL：通过 {@link FloatingScript} 识别目标语言/译文方向，阿拉伯语等使用 RTL paragraph
 *       direction 与相对起点对齐换算，单行默认右对齐；断行交给真实字体度量与 StaticLayout。</li>
 * </ul>
 */
public final class TranslationRenderer {
    private TranslationRenderer() {}

    /** 译文层窗口完全不透明：不再使用 0.8 穿透窗口 + 亮度预补偿，避免底层原文透出形成重影。 */
    public static final float WINDOW_ALPHA = 1f;
    private static final float PANEL_RADIUS_DP = 5f;

    public static final class Panel {
        public final Bitmap bitmap;
        public final float drawX;
        public final float drawY;
        public final boolean skeleton;
        /** 译文未能在可读字号内完整显示（已省略号收尾，完整译文保存在 fullText）。 */
        public final boolean truncated;
        public final String fullText;
        /** 对应原文块矩形（邻近气泡归属标注用）。 */
        public final FRect sourceRect;
        /** 邻近气泡相对原文的方位（{@link AdaptiveLayout#SIDE_BELOW} 等）；-1 表示原位面板。 */
        public final int side;
        /** 邻近气泡序号（1 起）；0 表示无归属标注。 */
        public final int tag;
        public final float fontSp;
        public final float targetSp;
        public final float movedPx;
        public final float minReadableSp;
        /** 归属标注主色/描边光晕色（取自统一底色盘的文字色与底色，保证深浅底都清晰）。 */
        public final int accentColor;
        public final int haloColor;

        Panel(Bitmap bitmap, float drawX, float drawY, boolean skeleton, boolean truncated, String fullText) {
            this(bitmap, drawX, drawY, skeleton, truncated, fullText, null, -1, 0, 0f, 0f, 0f, 0f, 0, 0);
        }

        Panel(Bitmap bitmap, float drawX, float drawY, boolean skeleton, boolean truncated, String fullText,
              FRect sourceRect, int side, int tag, float fontSp, float targetSp,
              float movedPx, float minReadableSp, int accentColor, int haloColor) {
            this.bitmap = bitmap;
            this.drawX = drawX;
            this.drawY = drawY;
            this.skeleton = skeleton;
            this.truncated = truncated;
            this.fullText = fullText;
            this.sourceRect = sourceRect;
            this.side = side;
            this.tag = tag;
            this.fontSp = fontSp;
            this.targetSp = targetSp;
            this.movedPx = movedPx;
            this.minReadableSp = minReadableSp;
            this.accentColor = accentColor;
            this.haloColor = haloColor;
        }

        public boolean isNearby() {
            return side >= 0;
        }

        public void recycle() {
            if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
        }
    }

    /** 未完整显示条目（供长按设置面板「查看完整译文」列出）。 */
    public static final class OverflowItem {
        public final int index;
        public final String fullText;

        public OverflowItem(int index, String fullText) {
            this.index = index;
            this.fullText = fullText;
        }
    }

    private static final class BlockGeom {
        FRect src;
        List<FRect> lineRects;
        float glyphPx;
        String original;
        FloatingSemantics.Kind kind = FloatingSemantics.Kind.BODY;
        /** 所属视觉层级的统一目标字号（sp），由会话同级共识决定。 */
        float targetSp;
        /** 实际排版收缩下限（sp）：类型最小可读字号与同级共识缩放下限取大。 */
        float fitFloorSp;
    }

    private static final class HorizontalFit {
        StaticLayout layout;
        float fontSp;
        boolean truncated;
    }

    private static final class Placement {
        float left;
        float top;
        float width;
        float height;
        HorizontalFit fit;
        int anchor;
        int side = -1;
        float distance;
        float score;
    }

    /** 一次屏幕翻译的排版会话：固定块几何、优先级与当前已占译文面板，可逐块渲染骨架/译文面板。 */
    public static final class Session {
        private final Bitmap frame;
        private final int viewW;
        private final int viewH;
        private final float density;
        private final float scaledDensity;
        private final float padX;
        private final float padY;
        private final float baseTextPx;
        private final float margin;
        private final float gap;
        private final boolean targetRtl;
        private final ColorAdapt.Palette palette;
        private final List<BlockGeom> geoms = new ArrayList<>();
        private final OverlayLayout.Align[] baseAligns;
        private final FloatingSemantics.Kind[] kinds;
        private final FloatingTypography.Level[] levels;
        /** 各视觉层级的初始统一字号（sp）与当前同级共识目标字号（sp），索引为 Level.ordinal()。 */
        private final float[] levelCanonicalSp = new float[FloatingTypography.Level.values().length];
        private final float[] levelTargetSp = new float[FloatingTypography.Level.values().length];
        private final int[] priorityOrder;
        private final int[] orderRank;
        /** 每个原文块所属列/分栏的水平容器边界（避免译文面板越过分栏线/卡片边界）。 */
        private final float[] containerL;
        private final float[] containerR;
        /** 已渲染译文面板占用的矩形（按块索引；null 表示仍为骨架/未译，只占原框）。仅 worker 线程访问。 */
        private final FRect[] reservedPanels;
        private long preOcrMs;
        private long preTranslateMs;
        private FloatingLayoutMetrics.Builder metricsBuilder = new FloatingLayoutMetrics.Builder();
        private volatile FloatingLayoutMetrics.Snapshot metricsSnapshot;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint measurePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);

        private Session(Context ctx, Bitmap frame, List<OcrBlockGrouper.TextBlock> blocks,
                        boolean darkBg, String targetLang) {
            this.frame = frame;
            this.viewW = frame != null ? frame.getWidth() : ctx.getResources().getDisplayMetrics().widthPixels;
            this.viewH = frame != null ? frame.getHeight() : ctx.getResources().getDisplayMetrics().heightPixels;
            this.density = ctx.getResources().getDisplayMetrics().density;
            this.scaledDensity = ctx.getResources().getDisplayMetrics().scaledDensity;
            this.palette = ColorAdapt.unified(darkBg);
            this.targetRtl = FloatingScript.isRtlLanguage(targetLang);
            // 小圆角统一底板 + 紧凑内边距（5dp 圆角在 3dp 内边距外，不切到正文）
            this.padX = 3f * density;
            this.padY = 2f * density;
            this.margin = 4f * density;
            this.gap = 2f * density;
            fillPaint.setStyle(Paint.Style.FILL);
            measurePaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));

            List<OverlayLayout.Block> layoutBlocks = new ArrayList<>();
            for (OcrBlockGrouper.TextBlock b : blocks) {
                BlockGeom g = geomOf(b);
                if (g != null) {
                    geoms.add(g);
                    layoutBlocks.add(new OverlayLayout.Block(g.src, toFRects(g.lineRects), g.glyphPx, g.original));
                }
            }
            int gn = geoms.size();
            this.containerL = new float[gn];
            this.containerR = new float[gn];
            List<FRect> srcs = new ArrayList<>(gn);
            for (BlockGeom g : geoms) srcs.add(g.src);
            float[][] cb = AdaptiveLayout.columnBounds(srcs, viewW, margin,
                    Math.max(24f * density, viewW * 0.05f));
            for (int i = 0; i < gn; i++) {
                containerL[i] = Math.min(geoms.get(i).src.left, cb[i][0]);
                containerR[i] = Math.max(geoms.get(i).src.right, cb[i][1]);
            }
            // 整屏统一字号基准：按块行数加权中位数，避免个别标题/图注或抖动带偏全屏版式
            float[] glyphs = new float[gn];
            int[] weights = new int[gn];
            for (int i = 0; i < gn; i++) {
                BlockGeom g = geoms.get(i);
                glyphs[i] = g.glyphPx;
                weights[i] = Math.max(1, g.lineRects.size());
            }
            this.baseTextPx = FloatingTypography.sessionBasePx(glyphs, weights, density, scaledDensity);
            this.baseAligns = new OverlayLayout.Align[gn];
            for (int i = 0; i < gn; i++) {
                baseAligns[i] = OverlayLayout.inferAlign(geoms.get(i).lineRects, viewW);
            }
            // 语义分类驱动版式：标题/按钮/正文/列表/表格单元格/标签/图注
            this.kinds = FloatingSemantics.classifyAll(layoutBlocks, baseTextPx, viewW, viewH);
            // 分栏内单行文本若只是恰好跨过屏幕中线，不应被当成居中大标题：按所在分栏容器的中线复核，
            // 未在容器内居中的降级为列表项/标签，避免分栏列表行被放大成标题字号并整体漂移。
            for (int i = 0; i < gn; i++) {
                FloatingSemantics.Kind k = kinds[i];
                BlockGeom g = geoms.get(i);
                boolean singleLine = g.lineRects == null || g.lineRects.size() <= 1;
                float cw = containerR[i] - containerL[i];
                if (!singleLine || cw >= viewW * 0.86f) continue;
                if (k != FloatingSemantics.Kind.TITLE && k != FloatingSemantics.Kind.CAPTION) continue;
                float ccx = (containerL[i] + containerR[i]) * 0.5f;
                float tol = Math.max(6f * density, cw * 0.006f);
                if (Math.abs((g.src.left + g.src.right) * 0.5f - ccx) > tol) {
                    kinds[i] = k == FloatingSemantics.Kind.TITLE
                            ? FloatingSemantics.Kind.LIST_ITEM : FloatingSemantics.Kind.LABEL;
                }
            }
            // 渲染对齐不能仅凭「靠近屏幕中线」就把列表行/正文块当居中：列表项、表格单元格、标签
            // 一律沿用源文本起点（LTR 左/RTL 右）；正文只按多行边缘判断；只有标题/图注允许居中。
            for (int i = 0; i < gn; i++) {
                FloatingSemantics.Kind k = kinds[i];
                BlockGeom g = geoms.get(i);
                boolean srcRtl = FloatingScript.isRtlText(g.original);
                if (k == FloatingSemantics.Kind.LIST_ITEM || k == FloatingSemantics.Kind.TABLE_CELL
                        || k == FloatingSemantics.Kind.LABEL) {
                    baseAligns[i] = srcRtl ? OverlayLayout.Align.RIGHT : OverlayLayout.Align.LEFT;
                } else if (k == FloatingSemantics.Kind.BODY) {
                    OverlayLayout.Align a = OverlayLayout.inferAlignByEdges(g.lineRects);
                    if (a == OverlayLayout.Align.LEFT && srcRtl) a = OverlayLayout.Align.RIGHT;
                    baseAligns[i] = a;
                }
            }
            inferRightAlignedColumns();
            // 同级字号统一：标题级/正文级/辅助级各自共用统一目标字号，级内再按共识收紧
            this.levels = new FloatingTypography.Level[gn];
            float baseSp = baseTextPx / Math.max(0.01f, scaledDensity);
            for (FloatingTypography.Level lv : FloatingTypography.Level.values()) {
                float init = FloatingTypography.initialLevelSp(lv, baseSp);
                levelCanonicalSp[lv.ordinal()] = init;
                levelTargetSp[lv.ordinal()] = init;
            }
            int[] pri = new int[gn];
            for (int i = 0; i < gn; i++) {
                geoms.get(i).kind = kinds[i];
                levels[i] = FloatingTypography.levelOf(kinds[i]);
                pri[i] = FloatingSemantics.priorityOf(kinds[i]);
            }
            refreshLevelSizes();
            this.priorityOrder = AdaptiveLayout.priorityOrderWith(layoutBlocks, pri);
            this.orderRank = new int[gn];
            for (int k = 0; k < priorityOrder.length; k++) orderRank[priorityOrder[k]] = k;
            this.reservedPanels = new FRect[gn];
        }

        /**
         * 列级右对齐推断：设置页等界面里紧挨开关/箭头的值列（如「已开启」「已关闭」「查看」）
         * 通常右对齐成一列——右缘几乎重合、左缘随字数参差，且原文为单行紧凑块。
         * 单行块按左缘锚定时这类值列只能向右扩宽，会被开关挡住而被迫缩字（同级字号忽大忽小）；
         * 识别为右对齐后固定右缘向左扩宽到标签订阅的空隙，同级字号即可保持一致。
         */
        private void inferRightAlignedColumns() {
            int n = geoms.size();
            if (n < 3) return;
            float tol = Math.max(5f * density, viewW * 0.008f);
            for (int i = 0; i < n; i++) {
                BlockGeom gi = geoms.get(i);
                boolean singleI = gi.lineRects == null || gi.lineRects.size() <= 1;
                if (!singleI || !isValueColumnKind(kinds[i])) continue;
                if (FloatingScript.isRtlText(gi.original)) continue;
                if (gi.src.width() > viewW * 0.45f) continue;
                int count = 0;
                float minL = Float.MAX_VALUE, maxL = -Float.MAX_VALUE;
                float minW = Float.MAX_VALUE, maxW = -Float.MAX_VALUE;
                boolean[] member = new boolean[n];
                for (int j = 0; j < n; j++) {
                    BlockGeom gj = geoms.get(j);
                    boolean singleJ = gj.lineRects == null || gj.lineRects.size() <= 1;
                    if (!singleJ || !isValueColumnKind(kinds[j])) continue;
                    if (FloatingScript.isRtlText(gj.original)) continue;
                    if (gj.src.width() > viewW * 0.45f) continue;
                    if (Math.abs(gj.src.right - gi.src.right) > tol) continue;
                    member[j] = true;
                    count++;
                    minL = Math.min(minL, gj.src.left);
                    maxL = Math.max(maxL, gj.src.left);
                    minW = Math.min(minW, gj.src.width());
                    maxW = Math.max(maxW, gj.src.width());
                }
                if (count < 3) continue;
                // 左缘参差而右缘重合 → 真正的右对齐列；左缘也重合说明只是同宽左对齐，不误改
                if (maxL - minL < tol * 1.5f || maxW - minW < tol) continue;
                for (int j = 0; j < n; j++) {
                    if (member[j]) baseAligns[j] = OverlayLayout.Align.RIGHT;
                }
            }
        }

        private static boolean isValueColumnKind(FloatingSemantics.Kind k) {
            return k == FloatingSemantics.Kind.TABLE_CELL || k == FloatingSemantics.Kind.LABEL
                    || k == FloatingSemantics.Kind.LIST_ITEM;
        }

        /** 把各层级当前目标字号同步到每个块的目标字号与收缩下限。 */
        private void refreshLevelSizes() {
            for (int i = 0; i < geoms.size(); i++) {
                BlockGeom g = geoms.get(i);
                int lv = levels[i].ordinal();
                g.targetSp = levelTargetSp[lv];
                g.fitFloorSp = FloatingTypography.peerFitFloorSp(g.targetSp,
                        FloatingSemantics.minSpOf(g.kind));
            }
        }

        /** 当前各视觉层级的目标字号（sp），供诊断与测试核对同级字号。 */
        public float[] levelTargetSp() {
            return levelTargetSp.clone();
        }

        /** 语义分类结果（供回归测试/诊断）。 */
        public FloatingSemantics.Kind kindOf(int index) {
            if (index < 0 || index >= kinds.length) return FloatingSemantics.Kind.BODY;
            return kinds[index];
        }

        /** 最近一次整屏排版的指标（尚未整屏排版时返回累计值）。 */
        public FloatingLayoutMetrics.Snapshot metrics() {
            FloatingLayoutMetrics.Snapshot s = metricsSnapshot;
            return s != null ? s : metricsBuilder.build();
        }

        public String metricsJson() {
            return metrics().toJson();
        }

        /** 记录本轮 OCR/翻译耗时（在 renderAll 前调用），供排版指标一并输出。 */
        public void setPreTimings(long ocrMs, long translateMs) {
            this.preOcrMs = Math.max(0L, ocrMs);
            this.preTranslateMs = Math.max(0L, translateMs);
        }

        public int size() {
            return geoms.size();
        }

        /** 译文顺序：高优先级先译先占位，同级按阅读顺序。 */
        public int[] priorityOrder() {
            return priorityOrder.clone();
        }

        /** 块的原始 OCR 文本（用于按索引取待译文本，避免过滤后索引错位）。 */
        public String originalText(int index) {
            if (index < 0 || index >= geoms.size()) return "";
            return geoms.get(index).original == null ? "" : geoms.get(index).original;
        }

        private static List<FRect> toFRects(List<FRect> in) {
            return new ArrayList<>(in);
        }

        private BlockGeom geomOf(OcrBlockGrouper.TextBlock b) {
            FRect src = b.rect;
            if (src == null) return null;
            // OCR 框通常紧贴字形，会把原文抗锯齿边缘/圆角徽标描边留在面板外；
            // 原地向外扩 2~5dp（随字高封顶）作为实际覆盖矩形，同时仍限制在屏幕内。
            float bleedX = Math.min(5f * density, Math.max(3f, src.height() * 0.18f));
            float bleedY = Math.min(2.5f * density, Math.max(2f, src.height() * 0.10f));
            float l = clamp(src.left - bleedX, 0f, viewW);
            float t = clamp(src.top - bleedY, 0f, viewH);
            float r = clamp(src.right + bleedX, l, viewW);
            float btm = clamp(src.bottom + bleedY, t, viewH);
            src = new FRect(l, t, r, btm);
            if (src.width() < 8f || src.height() < 8f) return null;
            List<FRect> lines = new ArrayList<>();
            for (FRect lr : b.lineRects) {
                float ll = clamp(lr.left, 0f, viewW);
                float tt = clamp(lr.top, 0f, viewH);
                float rr = clamp(lr.right, ll, viewW);
                float bb = clamp(lr.bottom, tt, viewH);
                if (rr - ll > 1f && bb - tt > 1f) lines.add(new FRect(ll, tt, rr, bb));
            }
            List<Float> sizes = new ArrayList<>();
            for (FRect lr : lines) {
                if (lr.width() > 4f && lr.height() > 4f) {
                    sizes.add(lr.height() > lr.width() * 1.25f ? lr.width() : lr.height());
                }
            }
            float glyph;
            if (sizes.isEmpty()) {
                glyph = Math.min(src.width(), src.height());
            } else {
                float[] arr = new float[sizes.size()];
                for (int i = 0; i < arr.length; i++) arr[i] = sizes.get(i);
                Arrays.sort(arr);
                glyph = arr[arr.length / 2];
            }
            glyph = Math.max(8f, glyph);
            if (lines.isEmpty()) lines.add(src);
            BlockGeom g = new BlockGeom();
            g.src = src;
            g.lineRects = lines;
            g.glyphPx = glyph;
            g.original = b.text == null ? "" : b.text.trim();
            return g;
        }

        private float targetTextPx(BlockGeom g) {
            return targetSpFor(g) * scaledDensity;
        }

        /** 类型最小可读字号（sp），用于可读性指标判定。 */
        private float kindMinSpFor(BlockGeom g) {
            return FloatingSemantics.minSpOf(g.kind);
        }

        /** 同级统一目标字号（sp）。 */
        private float targetSpFor(BlockGeom g) {
            return g.targetSp > 0f ? g.targetSp : kindMinSpFor(g);
        }

        /** 同级收缩下限（sp）：完整展示必须不低于同级共识字号的 90%。 */
        private float fitFloorSpFor(BlockGeom g) {
            return Math.max(kindMinSpFor(g), g.fitFloorSp > 0f ? g.fitFloorSp
                    : FloatingTypography.peerFitFloorSp(targetSpFor(g), kindMinSpFor(g)));
        }

        private float maxSpFor(BlockGeom g) {
            float floor = kindMinSpFor(g);
            return Math.max(floor, clamp(targetSpFor(g), floor, FloatingTypography.MAX_SP));
        }

        private float widestRunPx(String text, float sizePx) {
            measurePaint.setTextSize(sizePx);
            float w = 0f;
            for (String run : OverlayText.unbreakableRuns(text)) {
                w = Math.max(w, measurePaint.measureText(run));
            }
            return w;
        }

        private float capMaxSpByRuns(String text, float availW, float ceilingSp) {
            float w100 = widestRunPx(text, 100f);
            if (w100 <= 0f) return ceilingSp;
            float fitPx = availW * 100f / w100;
            float fitSp = fitPx / scaledDensity;
            return Math.max(FloatingTypography.EMERGENCY_MIN_SP, Math.min(fitSp, ceilingSp));
        }

        /**
         * 译文自然宽度（含内边距，px）：至少覆盖原框宽度（否则原文会露出来），
         * 短行按真实字宽允许横向延伸，长段落最多按约 16 个目标字宽估算以免形成超宽细条。
         */
        private float naturalPanelWidth(int index, BlockGeom g, String text) {
            float targetPx = targetTextPx(g);
            measurePaint.setTextSize(targetPx);
            float oneLine = measurePaint.measureText(text) + 2f * padX;
            float cW = Math.max(g.src.width(), containerR[index] - containerL[index]);
            float maxUseful;
            if (FloatingSemantics.isCompact(g.kind)) {
                // 按钮 / 标签 / 表格单元格：限制横向扩张，不能侵占邻居控件或相邻列
                float factor = g.kind == FloatingSemantics.Kind.TABLE_CELL ? 1.24f : 1.45f;
                maxUseful = Math.max(g.src.width(), Math.min(oneLine,
                        Math.min(cW, Math.max(g.src.width() * factor, g.src.width() + 4f * targetPx))));
            } else if (g.kind == FloatingSemantics.Kind.LIST_ITEM) {
                float avail = Math.max(g.src.width(), containerR[index] - g.src.left - margin);
                maxUseful = Math.min(oneLine, Math.min(avail, Math.max(g.src.width(), 18f * targetPx + 2f * padX)));
            } else if (g.kind == FloatingSemantics.Kind.TITLE) {
                maxUseful = Math.min(oneLine, cW);
            } else {
                maxUseful = Math.max(g.src.width(), Math.min(cW, 16f * targetPx + 2f * padX));
            }
            float minNeeded = Math.min(g.src.width(), Math.max(8f * density, g.src.width()));
            float w = clamp(oneLine, minNeeded, maxUseful);
            return Math.max(w, g.src.width());
        }

        private List<FRect> obstaclesFor(int self, boolean includeSelfSrc) {
            List<FRect> obs = new ArrayList<>(geoms.size() * 2 + 1);
            for (int j = 0; j < geoms.size(); j++) {
                if (j == self) {
                    if (includeSelfSrc) obs.add(geoms.get(j).src);
                    continue;
                }
                obs.add(geoms.get(j).src);
                if (reservedPanels[j] != null) obs.add(reservedPanels[j]);
            }
            return obs;
        }

        // ---------------- 骨架 ----------------

        /** 译文未到达时的骨架占位面板：仅覆盖原框，不额外占空白（把空白留给正式译文扩展）。 */
        public Panel renderSkeleton(int index) {
            if (index < 0 || index >= geoms.size()) return null;
            BlockGeom geom = geoms.get(index);
            FRect src = geom.src;
            int li = clamp((int) Math.floor(src.left), 0, Math.max(0, viewW - 8));
            int ti = clamp((int) Math.floor(src.top), 0, Math.max(0, viewH - 8));
            int ri = clamp((int) Math.ceil(src.right), li + 8, viewW);
            int bi = clamp((int) Math.ceil(src.bottom), ti + 8, viewH);
            int pw = ri - li;
            int ph = bi - ti;
            if (pw <= 0 || ph <= 0) return null;
            Bitmap target;
            try {
                target = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
            } catch (Throwable t) {
                return null;
            }
            Canvas canvas = new Canvas(target);
            fillPaint.setColor(palette.bg);
            float radius = Math.min(PANEL_RADIUS_DP * density, Math.min(pw, ph) * 0.35f);
            canvas.drawRoundRect(new RectF(0f, 0f, pw, ph), radius, radius, fillPaint);
            float sx = Math.max(2f * density, Math.min(4f * density, pw * 0.06f));
            float sy = Math.max(1.5f * density, Math.min(3f * density, ph * 0.10f));
            RectF contentRect = new RectF(sx, sy, pw - sx, ph - sy);
            if (contentRect.width() >= 4f && contentRect.height() >= 4f) {
                OverlayLayout.Align align = AdaptiveLayout.alignForRtl(baseAligns[index], src,
                        geom.lineRects.size(), targetRtl, viewW, density);
                drawSkeleton(canvas, contentRect, skeletonBarColor(palette), align, geom.lineRects.size());
            }
            return new Panel(target, li, ti, true, false, null);
        }

        // ---------------- 译文 ----------------

        /** 译文到达后的自适应面板（增量路径，兼容既有调用与单块重排）；text 为空返回 null。 */
        public Panel renderTranslated(int index, String text) {
            if (index < 0 || index >= geoms.size()) return null;
            String t = text == null ? "" : text.trim();
            if (t.isEmpty()) return null;
            BlockGeom geom = geoms.get(index);
            Placement chosen = computePlacement(index, geom, t);
            if (chosen == null) return null;
            return renderPlacement(index, geom, chosen, t, chosen.side >= 0 ? 1 : 0);
        }

        /**
         * 两次规划整屏渲染（P8）：
         * Pass 1 在已知全部译文文本的前提下逐块求理想放置（标题/按钮等语义类型参与版式约束）；
         * Pass 2 对截断/气泡/低字号的问题块做局部重排——若释放低优先级邻居的面板能换来更高优先级块
         * 回到原位并提升整体代价，则接受交换并重排被挪动的邻居；最多两轮，最后统一生成位图。
         */
        public List<Panel> renderAll(String[] texts) {
            long tLayout0 = System.currentTimeMillis();
            int n = geoms.size();
            List<Panel> out = new ArrayList<>(Collections.nCopies(n, null));
            String[] safe = new String[n];
            for (int i = 0; i < n; i++) {
                safe[i] = (texts != null && i < texts.length && texts[i] != null) ? texts[i].trim() : "";
            }
            Placement[] placed = new Placement[n];
            // Pass 1：按优先级逐块规划，高优先级先占位。
            // 同级字号共识：最多 3 轮；若某级多数块完整放下时字号明显低于统一目标，
            // 把整级目标统一降到共识字号后重排，保证同级文字视觉成组、不各自为政。
            for (int iter = 0; iter < 3; iter++) {
                Arrays.fill(reservedPanels, null);
                Arrays.fill(placed, null);
                for (int idx : priorityOrder) {
                    if (safe[idx].isEmpty()) continue;
                    Placement p = computePlacement(idx, geoms.get(idx), safe[idx]);
                    placed[idx] = p;
                    setReserved(idx, p);
                }
                if (iter < 2 && lowerLevelsToPeerConsensus(placed, safe)) continue;
                break;
            }
            // Pass 2：局部重排修复问题块（气泡 / 截断 / 显著低于同级收缩下限）
            for (int round = 0; round < 2; round++) {
                boolean improved = false;
                for (int idx : priorityOrder) {
                    if (safe[idx].isEmpty()) continue;
                    Placement cur = placed[idx];
                    if (cur == null || !isProblematic(idx, cur)) continue;
                    if (tryRepair(idx, safe[idx], placed, safe)) improved = true;
                }
                if (!improved) break;
            }
            // 邻近气泡按优先级顺序编号（1 起），供原文框/气泡角标/连线归属标注
            int[] tags = new int[n];
            int nextTag = 0;
            for (int idx : priorityOrder) {
                Placement p = placed[idx];
                if (p != null && p.side >= 0) tags[idx] = ++nextTag;
            }
            metricsBuilder = new FloatingLayoutMetrics.Builder();
            metricsBuilder.setWindowAlpha(WINDOW_ALPHA);
            for (int i = 0; i < n; i++) {
                if (placed[i] == null || safe[i].isEmpty()) continue;
                out.set(i, renderPlacement(i, geoms.get(i), placed[i], safe[i], tags[i]));
            }
            long layoutMs = Math.max(0L, System.currentTimeMillis() - tLayout0);
            metricsBuilder.setTimings(preOcrMs, preTranslateMs, layoutMs);
            metricsSnapshot = metricsBuilder.build();
            return out;
        }

        /**
         * 计算各视觉层级的同级字号共识：收集该级完整放下的块字号，若 25 分位明显低于当前目标，
         * 则将整级目标下调到共识字号（不低于初始字号的 78%）。若有层级调整返回 true，需要重排。
         */
        private boolean lowerLevelsToPeerConsensus(Placement[] placed, String[] texts) {
            int levelCount = levelCanonicalSp.length;
            float[][] feasible = new float[levelCount][geoms.size()];
            int[] counts = new int[levelCount];
            for (int i = 0; i < geoms.size(); i++) {
                if (texts[i] == null || texts[i].isEmpty()) continue;
                Placement p = placed[i];
                if (p == null || p.fit == null || p.fit.truncated || p.fit.fontSp <= 0f) continue;
                int lv = levels[i].ordinal();
                feasible[lv][counts[lv]++] = p.fit.fontSp;
            }
            boolean changed = false;
            FloatingTypography.Level[] allLevels = FloatingTypography.Level.values();
            for (int lv = 0; lv < levelCount && lv < allLevels.length; lv++) {
                if (counts[lv] <= 0) continue;
                float[] vals = Arrays.copyOf(feasible[lv], counts[lv]);
                float current = levelTargetSp[lv];
                float next = FloatingTypography.consensusSp(current, levelCanonicalSp[lv], vals,
                        FloatingTypography.minSpOfLevel(allLevels[lv]));
                if (next < current - 0.3f) {
                    levelTargetSp[lv] = next;
                    changed = true;
                }
            }
            if (changed) refreshLevelSizes();
            return changed;
        }

        private boolean isProblematic(int idx, Placement p) {
            BlockGeom g = geoms.get(idx);
            if (p.side >= 0 || p.fit.truncated) return true;
            float target = targetSpFor(g);
            return p.fit.fontSp + 0.15f < Math.min(target, maxSpFor(g))
                    || p.fit.fontSp + 0.05f < fitFloorSpFor(g);
        }

        private void setReserved(int idx, Placement p) {
            reservedPanels[idx] = p == null ? null : rectOf(p);
        }

        private FRect rectOf(Placement p) {
            int li = clamp((int) Math.floor(p.left), 0, Math.max(0, viewW - 8));
            int ti = clamp((int) Math.floor(p.top), 0, Math.max(0, viewH - 8));
            int ri = clamp((int) Math.ceil(p.left + p.width), li + 8, viewW);
            int bi = clamp((int) Math.ceil(p.top + p.height), ti + 8, viewH);
            return new FRect(li, ti, ri, bi);
        }

        private void releaseReserved(int idx) {
            reservedPanels[idx] = null;
        }

        private boolean overlaps(FRect a, FRect b, float pad) {
            if (a == null || b == null) return false;
            return a.left < b.right + pad && a.right > b.left - pad
                    && a.top < b.bottom + pad && a.bottom > b.top - pad;
        }

        private double blockCost(int idx, Placement p) {
            if (p == null) return 5000.0;
            BlockGeom g = geoms.get(idx);
            double c = 0;
            if (p.fit.truncated) c += 180.0;
            if (p.side >= 0) {
                c += 40.0 + Math.min(25.0, p.distance / Math.max(1f, density * 10f)) + sideCost(p.side);
                if (FloatingSemantics.isCompact(g.kind)) c += 16.0;
            }
            float target = targetSpFor(g);
            float floor = fitFloorSpFor(g);
            c += Math.max(0f, target - p.fit.fontSp) * 9.0;
            if (p.fit.fontSp + 0.05f < floor) c += (floor - p.fit.fontSp) * 35.0;
            float cx = p.left + p.width * 0.5f;
            float cy = p.top + p.height * 0.5f;
            float shift = (float) Math.hypot(cx - g.src.cx(), cy - g.src.cy());
            c += shift / Math.max(1f, density * 10f) * 4.0;
            int pri = FloatingSemantics.priorityOf(g.kind);
            double weight = pri >= 2 ? 1.45 : (pri == 1 ? 1.0 : 0.7);
            return c * weight;
        }

        private double sideCost(int side) {
            if (side == AdaptiveLayout.SIDE_BELOW) return 0.0;
            if (side == AdaptiveLayout.SIDE_ABOVE) return 6.0;
            if (side == AdaptiveLayout.SIDE_RIGHT) return 9.0;
            return 12.0;
        }

        /** 局部重排：把当前块放回“仅保留更高优先级障碍”的理想核心区，必要时让低优先级邻居重排。 */
        private boolean tryRepair(int idx, String text, Placement[] placed, String[] allTexts) {
            BlockGeom geom = geoms.get(idx);
            Placement cur = placed[idx];
            if (cur == null) return false;
            int n = geoms.size();
            FRect[] savedReserved = reservedPanels.clone();
            Placement[] savedPlaced = placed.clone();

            // 理想核心区：只避让全部原文框 + 更高优先级已占面板（低优先级面板可被挪动）
            List<FRect> idealObs = new ArrayList<>();
            for (int j = 0; j < n; j++) {
                if (j == idx) continue;
                idealObs.add(geoms.get(j).src);
                if (reservedPanels[j] != null && orderRank[j] < orderRank[idx]) idealObs.add(reservedPanels[j]);
            }
            FRect idealCore = AdaptiveLayout.coreRegion(geom.src, idealObs, viewW, viewH, margin, gap,
                    containerL[idx], containerR[idx]);
            Placement cand = computeCoreCandidate(idx, geom, idealCore, text);
            if (cand == null) return false;
            double oldOwn = blockCost(idx, cur);
            double newOwn = blockCost(idx, cand);
            if (newOwn >= oldOwn - 0.5) return false;

            FRect candRect = rectOf(cand);
            List<Integer> conflicts = new ArrayList<>();
            for (int j = 0; j < n; j++) {
                if (j == idx || placed[j] == null || orderRank[j] < orderRank[idx]) continue;
                if (overlaps(candRect, reservedPanels[j], gap)) conflicts.add(j);
            }
            // 临时移除冲突低优先级面板并放置当前块
            releaseReserved(idx);
            for (int c : conflicts) {
                releaseReserved(c);
                placed[c] = null;
            }
            placed[idx] = cand;
            setReserved(idx, cand);
            double newTotal = newOwn;
            double oldTotal = oldOwn;
            for (int c : conflicts) {
                oldTotal += blockCost(c, savedPlaced[c]);
                Placement p2 = computePlacement(c, geoms.get(c), allTexts[c]);
                placed[c] = p2;
                setReserved(c, p2);
                newTotal += blockCost(c, p2);
            }
            if (newTotal < oldTotal - 0.5) {
                return true;
            }
            // 回滚
            System.arraycopy(savedReserved, 0, reservedPanels, 0, n);
            System.arraycopy(savedPlaced, 0, placed, 0, n);
            return false;
        }

        /** 在给定核心区内按 TOP/FULL/UP 三锚点择优（修复阶段使用）。 */
        private Placement computeCoreCandidate(int index, BlockGeom geom, FRect core, String t) {
            FRect src = geom.src;
            boolean rtl = targetRtl || FloatingScript.isRtlText(t);
            OverlayLayout.Align align = effectiveAlign(index, geom);
            align = AdaptiveLayout.alignForRtl(align, src, geom.lineRects.size(), rtl, viewW, density);
            Layout.Alignment layoutAlign = layoutAlign(align, rtl);
            float naturalW = naturalPanelWidth(index, geom, t);
            core = clampCoreToContainer(index, core);
            float[] widths = widthHints(index, geom, align, t, naturalW);
            Placement bestCore = null;
            Placement bestTruncCore = null;
            for (AdaptiveLayout.AnchorRegion ar : AdaptiveLayout.anchorRegions(core, src)) {
                for (float wHint : widths) {
                    Placement p = tryCorePlacement(ar, geom, src, align, layoutAlign, rtl, t, wHint);
                    if (p == null) continue;
                    if (!p.fit.truncated) {
                        if (betterCore(p, bestCore)) bestCore = p;
                    } else if (betterTruncated(p, bestTruncCore)) {
                        bestTruncCore = p;
                    }
                }
            }
            return bestCore != null ? bestCore : bestTruncCore;
        }

        private OverlayLayout.Align effectiveAlign(int index, BlockGeom geom) {
            if (geom.kind == FloatingSemantics.Kind.BUTTON) return OverlayLayout.Align.CENTER;
            return baseAligns[index];
        }

        /** 把核心区水平方向夹在块所属分栏/列容器边界内（仍必须包含原文框）。 */
        private FRect clampCoreToContainer(int index, FRect core) {
            if (core == null) return null;
            FRect src = geoms.get(index).src;
            float l = Math.max(core.left, containerL[index]);
            float r = Math.min(core.right, containerR[index]);
            if (r - l < src.width() - 0.5f) {
                l = Math.min(l, src.left);
                r = Math.max(r, src.right);
            }
            return new FRect(l, core.top, r, core.bottom);
        }

        /** 候选面板宽度：自然宽度 → 单行宽度（受容器与扩张上限约束）→ 扩张上限。 */
        private float[] widthHints(int index, BlockGeom geom, OverlayLayout.Align align, String text, float naturalW) {
            float targetPx = targetTextPx(geom);
            measurePaint.setTextSize(targetPx);
            float oneLine = measurePaint.measureText(text) + 2f * padX;
            float cW = Math.max(geom.src.width(), containerR[index] - containerL[index]);
            float expanded = expandedWidthCap(index, geom, naturalW, cW);
            float[] raw = new float[]{naturalW, Math.min(oneLine, expanded), expanded};
            List<Float> out = new ArrayList<>(raw.length);
            for (float w : raw) {
                float v = Math.max(geom.src.width(), w);
                boolean dup = false;
                for (float e : out) if (Math.abs(e - v) < 2f) { dup = true; break; }
                if (!dup) out.add(v);
            }
            float[] arr = new float[out.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = out.get(i);
            return arr;
        }

        /**
         * 扩宽后的面板上限（含内边距，px）：只在容器内适度扩宽以容纳最长单词、避免词中断行，
         * 不允许借扩宽跨过分栏或贴满整屏形成超宽细条。
         */
        private float expandedWidthCap(int index, BlockGeom g, float naturalW, float containerW) {
            float targetPx = targetTextPx(g);
            float cap;
            if (g.kind == FloatingSemantics.Kind.TABLE_CELL) {
                cap = Math.max(naturalW, g.src.width() * 1.8f + 2f * targetPx);
            } else if (FloatingSemantics.isCompact(g.kind)) {
                // 按钮/标签：允许更充分横向扩张以保持整词单行（Law/Business/Terminology 不再被硬拆）
                cap = Math.max(naturalW, Math.max(g.src.width() * 3.4f, g.src.width() + 6f * targetPx));
            } else if (g.kind == FloatingSemantics.Kind.LIST_ITEM) {
                cap = Math.max(naturalW, Math.max(g.src.width() * 2.4f, g.src.width() + 4f * targetPx));
            } else if (g.kind == FloatingSemantics.Kind.TITLE) {
                cap = containerW;
            } else {
                cap = Math.max(naturalW, g.src.width() * 2.4f + 4f * targetPx);
            }
            return Math.max(g.src.width(), Math.min(containerW, cap));
        }

        /** 单块规划（不生成位图）：供增量渲染与两次规划复用。 */
        private Placement computePlacement(int index, BlockGeom geom, String t) {
            FRect src = geom.src;
            boolean rtl = targetRtl || FloatingScript.isRtlText(t);
            OverlayLayout.Align align = AdaptiveLayout.alignForRtl(effectiveAlign(index, geom), src,
                    geom.lineRects.size(), rtl, viewW, density);
            Layout.Alignment layoutAlign = layoutAlign(align, rtl);
            float naturalW = naturalPanelWidth(index, geom, t);
            List<FRect> obstacles = obstaclesFor(index, false);
            FRect core = AdaptiveLayout.coreRegion(src, obstacles, viewW, viewH, margin, gap,
                    containerL[index], containerR[index]);
            core = clampCoreToContainer(index, core);
            float[] widths = widthHints(index, geom, align, t, naturalW);

            // P1~P4：原位核心区的 TOP / FULL / UP 三种锚点 × 多种宽度择优
            Placement bestCore = null;
            Placement bestTruncCore = null;
            for (AdaptiveLayout.AnchorRegion ar : AdaptiveLayout.anchorRegions(core, src)) {
                for (float wHint : widths) {
                    Placement p = tryCorePlacement(ar, geom, src, align, layoutAlign, rtl, t, wHint);
                    if (p == null) continue;
                    if (overlapsReserved(index, p)) continue;
                    if (!p.fit.truncated) {
                        if (betterCore(p, bestCore)) bestCore = p;
                    } else {
                        if (betterTruncated(p, bestTruncCore)) bestTruncCore = p;
                    }
                }
            }

            Placement chosen = bestCore;
            // 原位优先：核心区被邻近原文框夹紧时，只在原文框间隙收紧到 0 的范围内原地扩张；
            // 绝不压到相邻原文块/图标/控件，放不下完整译文时宁可原位省略号截断（长按看全文）。
            if (chosen == null) {
                chosen = tryInlinePlacement(index, geom, src, align, layoutAlign, rtl, t, naturalW);
            }
            // P6：全部策略均放不下 → 原位核心区以最小可读字号截断预览（保留全文供设置面板查看）
            if (chosen == null) chosen = bestTruncCore;
            if (chosen == null) {
                chosen = forceCoreFallback(core, geom, src, align, layoutAlign, rtl, t, naturalW);
            }
            return chosen;
        }

        /**
         * 原位扩张：普通核心区保留 gap 间距，遇到紧凑原文框时先尝试把间隙收紧为 0
         *（仍避让全部其他原文框与已占面板），不覆盖任何相邻原文/图标。
         */
        private Placement tryInlinePlacement(int index, BlockGeom geom, FRect src,
                                            OverlayLayout.Align align, Layout.Alignment layoutAlign,
                                            boolean rtl, String text, float naturalW) {
            List<FRect> tightObs = obstaclesFor(index, false);
            FRect tightCore = AdaptiveLayout.coreRegion(src, tightObs, viewW, viewH, margin, 0f,
                    containerL[index], containerR[index]);
            tightCore = clampCoreToContainer(index, tightCore);
            if (tightCore.width() < src.width() - 0.5f || tightCore.height() < src.height() - 0.5f) {
                return null;
            }
            float wideW = relaxedPanelWidth(index, geom, text, naturalW, tightCore.width());
            return bestInlineInCore(index, tightCore, geom, src, align, layoutAlign,
                    rtl, text, naturalW, wideW);
        }

        private Placement bestInlineInCore(int index, FRect core, BlockGeom geom, FRect src,
                                           OverlayLayout.Align align, Layout.Alignment layoutAlign,
                                           boolean rtl, String text, float naturalW, float wideW) {
            if (core == null || core.width() < 8f || core.height() < 8f) return null;
            float[] widths = Math.abs(wideW - naturalW) < 2f
                    ? new float[]{naturalW} : new float[]{naturalW, wideW};
            Placement best = null;
            for (float wHint : widths) {
                for (AdaptiveLayout.AnchorRegion ar : AdaptiveLayout.anchorRegions(core, src)) {
                    Placement p = tryCorePlacement(ar, geom, src, align, layoutAlign, rtl, text, wHint);
                    if (p == null || p.fit.truncated) continue;
                    if (overlapsReserved(index, p)) continue;
                    if (maxSourceOverlapRatio(index, p) > 0.02f) continue;
                    if (best == null || betterInline(index, p, best)) best = p;
                }
                if (best != null) break;
            }
            return best;
        }

        private boolean betterInline(int index, Placement a, Placement b) {
            float oa = maxSourceOverlapRatio(index, a);
            float ob = maxSourceOverlapRatio(index, b);
            if (oa + 0.02f < ob) return true;
            if (ob + 0.02f < oa) return false;
            if (a.fit.fontSp > b.fit.fontSp + 0.4f) return true;
            if (b.fit.fontSp > a.fit.fontSp + 0.4f) return false;
            return anchorRank(a.anchor) <= anchorRank(b.anchor);
        }

        private float relaxedPanelWidth(int index, BlockGeom g, String text, float naturalW, float coreW) {
            float targetPx = targetTextPx(g);
            measurePaint.setTextSize(targetPx);
            float oneLine = measurePaint.measureText(text) + 2f * padX;
            float containerW = Math.max(g.src.width(), containerR[index] - containerL[index]);
            float cap = expandedWidthCap(index, g, naturalW, containerW);
            if (g.kind == FloatingSemantics.Kind.TABLE_CELL) {
                cap = Math.max(naturalW, Math.min(oneLine, cap));
            } else if (FloatingSemantics.isCompact(g.kind) || g.kind == FloatingSemantics.Kind.TITLE) {
                cap = Math.max(naturalW, Math.min(oneLine, cap));
            } else if (g.kind == FloatingSemantics.Kind.LIST_ITEM) {
                cap = Math.max(naturalW, Math.min(oneLine, cap));
            }
            return Math.min(coreW, Math.max(g.src.width(), cap));
        }

        private float maxSourceOverlapRatio(int index, Placement p) {
            FRect r = rectOf(p);
            float worst = 0f;
            for (int j = 0; j < geoms.size(); j++) {
                if (j == index) continue;
                FRect s = geoms.get(j).src;
                if (s == null) continue;
                float ow = Math.min(r.right, s.right) - Math.max(r.left, s.left);
                float oh = Math.min(r.bottom, s.bottom) - Math.max(r.top, s.top);
                if (ow > 0.5f && oh > 0.5f) {
                    float area = Math.max(1f, s.width() * s.height());
                    worst = Math.max(worst, ow * oh / area);
                }
            }
            return worst;
        }

        private boolean overlapsReserved(int index, Placement p) {
            FRect r = rectOf(p);
            for (int j = 0; j < geoms.size(); j++) {
                if (j == index) continue;
                FRect q = reservedPanels[j];
                if (q != null && overlaps(r, q, 0.5f)) return true;
            }
            return false;
        }

        private Placement tryCorePlacement(AdaptiveLayout.AnchorRegion ar, BlockGeom geom, FRect src,
                                           OverlayLayout.Align align, Layout.Alignment layoutAlign,
                                           boolean rtl, String text, float naturalW) {
            FRect region = ar.rect;
            if (region.width() < 8f || region.height() < 8f) return null;
            float w = Math.min(region.width(), Math.max(src.width(), Math.min(naturalW, region.width())));
            float left;
            if (align == OverlayLayout.Align.LEFT) {
                // 起点锚定：左缘固定贴原文左缘向右扩展，宽度受限时只收窄/换行/截断，绝不向左漂移盖图标
                w = Math.min(w, Math.max(src.width(), region.right - src.left));
                left = src.left;
            } else if (align == OverlayLayout.Align.RIGHT) {
                w = Math.min(w, Math.max(src.width(), src.right - region.left));
                left = src.right - w;
            } else {
                w = Math.min(w, Math.max(src.width(),
                        2f * Math.min(src.cx() - region.left, region.right - src.cx())));
                left = src.cx() - w * 0.5f;
                left = clamp(left, region.left, Math.max(region.left, region.right - w));
            }
            float contentW = Math.max(8f, w - 2f * padX);
            float contentH = Math.max(1f, region.height() - 2f * padY);
            HorizontalFit fit = fitWithFallbackFloor(text, contentW, contentH, geom, layoutAlign, rtl);
            float panelH = Math.min(region.height(),
                    Math.max(src.height(), fit.layout.getHeight() + 2f * padY));
            if (panelH < src.height()) panelH = Math.min(region.height(), src.height());
            float top;
            if (ar.anchor == AdaptiveLayout.ANCHOR_TOP) {
                top = region.top;
            } else if (ar.anchor == AdaptiveLayout.ANCHOR_UP) {
                top = region.bottom - panelH;
            } else {
                float minTop = Math.max(region.top, src.bottom - panelH);
                float maxTop = Math.min(src.top, region.bottom - panelH);
                top = clamp(src.top, minTop, Math.max(minTop, maxTop));
            }
            if (fit.layout.getHeight() > Math.max(1f, panelH - 2f * padY) + 0.5f) {
                fit.truncated = true;
            }
            Placement p = new Placement();
            p.left = left;
            p.top = top;
            p.width = w;
            p.height = panelH;
            p.fit = fit;
            p.anchor = ar.anchor;
            return p;
        }

        /** P5：在邻近空白区域中尝试完整放下译文，按字体大小与距离/方向评分择优。 */
        private Placement findNearbyPlacement(int index, BlockGeom geom, FRect src,
                                              OverlayLayout.Align align, Layout.Alignment layoutAlign,
                                              boolean rtl, String text, float naturalW) {
            List<FRect> obs = obstaclesFor(index, true);
            float maxW = Math.max(8f, viewW - 2f * margin);
            float localW = Math.min(maxW, naturalW);
            float wideW = Math.min(maxW, Math.max(localW, viewW * 0.62f));
            float[] widths = Math.abs(wideW - localW) < 8f
                    ? new float[]{localW} : new float[]{localW, wideW};
            float maxDist = Math.max(viewH * 0.30f, 160f * density)
                    * FloatingSemantics.nearbyMaxDistanceScale(geom.kind);
            List<AdaptiveLayout.NearbyRegion> regions = AdaptiveLayout.nearbyRegions(
                    src, obs, widths, viewW, viewH, margin, gap, maxDist);
            Placement best = null;
            int evaluated = 0;
            float floor = fitFloorSpFor(geom);
            final float minPanelH = floor * scaledDensity * 1.12f + 2f * padY;
            for (AdaptiveLayout.NearbyRegion nr : regions) {
                if (evaluated >= 8) break;
                FRect region = nr.rect;
                if (region.width() < 8f || region.height() < minPanelH) continue;
                float minW = Math.min(region.width(), Math.max(44f * density, Math.min(src.width(), region.width())));
                float w = clamp(naturalW, Math.min(minW, region.width()), region.width());
                float contentW = Math.max(8f, w - 2f * padX);
                float contentH = Math.max(1f, region.height() - 2f * padY);
                float maxSp = maxSpFor(geom);
                float ceiling = Math.max(floor, capMaxSpByRuns(text, contentW, maxSp));
                evaluated++;
                HorizontalFit fit = prepareHorizontalFit(text, contentW, contentH, ceiling,
                        floor, layoutAlign, palette.text, rtl);
                if (fit.truncated) continue;
                float panelH = fit.layout.getHeight() + 2f * padY;
                if (panelH > region.height() + 0.5f) continue;
                float left = clamp(src.cx() - w * 0.5f, region.left, Math.max(region.left, region.right - w));
                float top = clamp(src.cy() - panelH * 0.5f, region.top, Math.max(region.top, region.bottom - panelH));
                Placement p = new Placement();
                p.left = left;
                p.top = top;
                p.width = w;
                p.height = panelH;
                p.fit = fit;
                p.anchor = -1;
                p.side = nr.side;
                p.distance = nr.distance;
                float distPenalty = 0.75f * Math.min(1f, nr.distance / Math.max(1f, maxDist));
                float sidePenalty = sidePenalty(nr.side);
                p.score = fit.fontSp - distPenalty - sidePenalty;
                if (best == null || p.score > best.score + 0.01f) best = p;
            }
            return best;
        }

        private float sidePenalty(int side) {
            if (side == AdaptiveLayout.SIDE_BELOW) return 0f;
            if (side == AdaptiveLayout.SIDE_ABOVE) return 0.04f;
            if (side == AdaptiveLayout.SIDE_RIGHT) return 0.06f;
            return 0.08f;
        }

        /** 极端保底：保证核心区总能产生一个覆盖原框的截断面板，不因单行过高而返回 null。 */
        private Placement forceCoreFallback(FRect core, BlockGeom geom, FRect src,
                                            OverlayLayout.Align align, Layout.Alignment layoutAlign,
                                            boolean rtl, String text, float naturalW) {
            List<AdaptiveLayout.AnchorRegion> anchors = AdaptiveLayout.anchorRegions(core, src);
            FRect region = anchors.isEmpty() ? core : anchors.get(0).rect;
            float w = Math.min(region.width(), Math.max(src.width(), Math.min(naturalW, region.width())));
            float left;
            if (align == OverlayLayout.Align.LEFT) {
                w = Math.min(w, Math.max(src.width(), region.right - src.left));
                left = src.left;
            } else if (align == OverlayLayout.Align.RIGHT) {
                w = Math.min(w, Math.max(src.width(), src.right - region.left));
                left = src.right - w;
            } else {
                w = Math.min(w, Math.max(src.width(),
                        2f * Math.min(src.cx() - region.left, region.right - src.cx())));
                left = src.cx() - w * 0.5f;
            }
            left = clamp(left, region.left, Math.max(region.left, region.right - w));
            float contentW = Math.max(8f, w - 2f * padX);
            float contentH = Math.max(1f, region.height() - 2f * padY);
            float floor = fitFloorSpFor(geom);
            float ceiling = Math.max(floor, maxSpFor(geom));
            HorizontalFit fit = prepareHorizontalFit(text, contentW, contentH, ceiling, floor,
                    layoutAlign, palette.text, rtl);
            if (fit.layout.getHeight() > contentH + 0.5f
                    && FloatingTypography.EMERGENCY_MIN_SP < floor) {
                HorizontalFit em = prepareHorizontalFit(text, contentW, contentH,
                        Math.max(FloatingTypography.EMERGENCY_MIN_SP, ceiling), FloatingTypography.EMERGENCY_MIN_SP,
                        layoutAlign, palette.text, rtl);
                if (em.layout.getHeight() < fit.layout.getHeight()) fit = em;
            }
            fit.truncated = true;
            float panelH = region.height();
            Placement p = new Placement();
            p.left = left;
            p.top = region.top;
            p.width = w;
            p.height = panelH;
            p.fit = fit;
            p.anchor = AdaptiveLayout.ANCHOR_TOP;
            return p;
        }

        private HorizontalFit fitWithFallbackFloor(String text, float contentW, float contentH,
                                                   BlockGeom geom, Layout.Alignment layoutAlign, boolean rtl) {
            float floor = fitFloorSpFor(geom);
            float maxSp = Math.max(floor, maxSpFor(geom));
            // 不在这里把 ceiling 强行抬到 floor（旧代码 Math.max(floor, capMaxSpByRuns(...)) 会在单词放不下时
            // 强制按 floor 排字，StaticLayout 只好在单词内部硬拆成 La/w、Busines/s）。
            HorizontalFit fit = prepareHorizontalFit(text, contentW, contentH, maxSp,
                    floor, layoutAlign, palette.text, rtl);
            if (fit.truncated && fit.layout.getHeight() > contentH + 0.5f
                    && FloatingTypography.EMERGENCY_MIN_SP < floor) {
                // 仅当覆盖框连一行可读字号都容纳不下时，才用保底字号截断预览
                float emCeil = Math.max(FloatingTypography.EMERGENCY_MIN_SP, fit.fontSp);
                HorizontalFit em = prepareHorizontalFit(text, contentW, contentH, emCeil,
                        FloatingTypography.EMERGENCY_MIN_SP, layoutAlign, palette.text, rtl);
                if (em.layout.getHeight() < fit.layout.getHeight()
                        || (em.layout.getLineCount() >= fit.layout.getLineCount() && em.layout.getHeight() <= contentH + 0.5f)) {
                    // 保底字号低于同级收缩下限：始终按截断预览处理，不能计入「完整展示」，
                    // 否则会绕过同级字号门禁（实测骁龙上出现 8.77sp 与同级 ~19.6sp 并存）。
                    em.truncated = true;
                    fit = em;
                }
            }
            return fit;
        }

        private boolean betterCore(Placement a, Placement b) {
            if (b == null) return true;
            // 字号明显更大（>0.4sp）优先；否则按 TOP < FULL < UP 的原始位置影响最小顺序
            if (a.fit.fontSp > b.fit.fontSp + 0.4f) return true;
            if (b.fit.fontSp > a.fit.fontSp + 0.4f) return false;
            // 字号接近时优先更少行（单行整词优于两行），再优先更窄面板（少占空间），最后按 TOP/FULL/UP 顺序
            int la = a.fit.layout.getLineCount();
            int lb = b.fit.layout.getLineCount();
            if (la != lb) return la < lb;
            if (Math.abs(a.width - b.width) > 1.5f) return a.width < b.width;
            return anchorRank(a.anchor) < anchorRank(b.anchor);
        }

        private boolean betterTruncated(Placement a, Placement b) {
            if (b == null) return true;
            int la = a.fit.layout.getLineCount();
            int lb = b.fit.layout.getLineCount();
            if (la != lb) return la > lb; // 能显示更多行更好
            return anchorRank(a.anchor) < anchorRank(b.anchor);
        }

        private int anchorRank(int anchor) {
            if (anchor == AdaptiveLayout.ANCHOR_TOP) return 0;
            if (anchor == AdaptiveLayout.ANCHOR_FULL) return 1;
            return 2;
        }

        private Panel renderPlacement(int index, BlockGeom geom, Placement p, String fullText, int tag) {
            int li = clamp((int) Math.floor(p.left), 0, Math.max(0, viewW - 8));
            int ti = clamp((int) Math.floor(p.top), 0, Math.max(0, viewH - 8));
            int ri = clamp((int) Math.ceil(p.left + p.width), li + 8, viewW);
            int bi = clamp((int) Math.ceil(p.top + p.height), ti + 8, viewH);
            int pw = ri - li;
            int ph = bi - ti;
            if (pw <= 0 || ph <= 0) return null;

            Bitmap target;
            try {
                target = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
            } catch (Throwable t) {
                return null;
            }
            Canvas canvas = new Canvas(target);
            // 小圆角纯色底板（无描边）：贴合纸面风格，原文被完全覆盖；圆角边缘按底帧做 alpha 预补偿
            fillPaint.setColor(palette.bg);
            float radius = Math.min(PANEL_RADIUS_DP * density, Math.min(pw, ph) * 0.35f);
            canvas.drawRoundRect(new RectF(0f, 0f, pw, ph), radius, radius, fillPaint);

            float offX = p.left - li;
            float offY = p.top - ti;
            RectF contentRect = new RectF(offX + padX, offY + padY,
                    offX + p.width - padX, offY + p.height - padY);
            if (contentRect.width() < 4f || contentRect.height() < 4f) {
                target.recycle();
                return null;
            }
            drawBlockText(canvas, contentRect, p.fit);
            // 完全不透明覆盖：不再做 0.8 穿透窗口的底帧预补偿；窗口 alpha=1.0，面板内部像素全不透明
            reservedPanels[index] = new FRect(li, ti, ri, bi);
            boolean truncated = p.fit.truncated;
            float targetSp = targetSpFor(geom);
            float minSp = kindMinSpFor(geom);
            float cx = (li + ri) * 0.5f;
            float cy = (ti + bi) * 0.5f;
            float shift = (float) Math.hypot(cx - geom.src.cx(), cy - geom.src.cy());
            boolean nearby = p.side >= 0;
            float edgeShift = startEdgeShift(index, geom, fullText, li, ti, ri, bi);
            boolean containerOverflow = li < containerL[index] - 1.5f || ri > containerR[index] + 1.5f
                    || li < margin - 1.5f || ri > viewW - margin + 1.5f
                    || ti < margin - 1.5f || bi > viewH - margin + 1.5f;
            boolean sourceOverlap = overlapsOtherSource(index, li, ti, ri, bi);
            int midWordBreaks = countMidWordBreaks(p.fit.layout);
            boolean inPlace = !nearby && coversSource(p, geom.src)
                    && edgeShift <= 2f * density && !containerOverflow && !sourceOverlap;
            metricsBuilder.addDetailed(levels[index].ordinal(), p.fit.fontSp, targetSp, minSp,
                    truncated, nearby, inPlace, shift, edgeShift, containerOverflow, sourceOverlap,
                    midWordBreaks > 0, true);
            return new Panel(target, li, ti, false, truncated, truncated ? fullText : null,
                    geom.src, p.side, tag, p.fit.fontSp, targetSp, shift, minSp, palette.text, palette.bg);
        }

        /** 起始边偏移：左对齐比左缘、右对齐比右缘、居中比中心。 */
        private float startEdgeShift(int index, BlockGeom geom, String fullText,
                                     int li, int ti, int ri, int bi) {
            boolean rtl = targetRtl || FloatingScript.isRtlText(fullText);
            OverlayLayout.Align align = AdaptiveLayout.alignForRtl(effectiveAlign(index, geom), geom.src,
                    geom.lineRects.size(), rtl, viewW, density);
            if (align == OverlayLayout.Align.LEFT) return Math.abs(li - geom.src.left);
            if (align == OverlayLayout.Align.RIGHT) return Math.abs(ri - geom.src.right);
            return Math.abs((li + ri) * 0.5f - geom.src.cx());
        }

        private boolean overlapsOtherSource(int index, int li, int ti, int ri, int bi) {
            for (int j = 0; j < geoms.size(); j++) {
                if (j == index) continue;
                FRect s = geoms.get(j).src;
                if (s == null) continue;
                float ow = Math.min(ri, s.right) - Math.max(li, s.left);
                float oh = Math.min(bi, s.bottom) - Math.max(ti, s.top);
                if (ow > 1.5f && oh > 1.5f) return true;
            }
            return false;
        }

        private int countMidWordBreaks(StaticLayout layout) {
            if (layout == null) return 0;
            int lines = layout.getLineCount();
            if (lines <= 1) return 0;
            int[] starts = new int[lines];
            int[] ends = new int[lines];
            for (int i = 0; i < lines; i++) {
                starts[i] = layout.getLineStart(i);
                ends[i] = layout.getLineEnd(i);
            }
            return OverlayText.countMidWordBreaks(layout.getText(), starts, ends);
        }

        private boolean coversSource(Placement p, FRect src) {
            if (p == null || src == null) return false;
            float tol = 0.75f * density;
            return p.left <= src.left + tol && p.top <= src.top + tol
                    && p.left + p.width >= src.right - tol
                    && p.top + p.height >= src.bottom - tol;
        }

        /** 文档式排版：文字顶端对齐、按原文对齐方式排布，无描边。 */
        private void drawBlockText(Canvas canvas, RectF content, HorizontalFit fit) {
            canvas.save();
            canvas.clipRect(content.left, content.top, content.right, content.bottom);
            canvas.translate(content.left, content.top);
            fit.layout.draw(canvas);
            canvas.restore();
        }

        private int skeletonBarColor(ColorAdapt.Palette p) {
            return ColorAdapt.mixSafe(p.bg, p.text, 0.30f);
        }

        /** 骨架条数量与原文行数一致，按原文对齐方式排布，模拟待替换的段落版式。 */
        private void drawSkeleton(Canvas canvas, RectF area, int barColor, OverlayLayout.Align align, int lineCount) {
            float aw = area.width();
            float ah = area.height();
            if (aw < 6f || ah < 6f) return;
            fillPaint.setColor(barColor);
            int n = clamp(lineCount <= 0 ? 1 : lineCount, 1, 6);
            float rowH = ah / n;
            float barH = Math.min(Math.max(2f * density, rowH * 0.42f), rowH * 0.62f);
            for (int i = 0; i < n; i++) {
                float fraction = (i == n - 1 && n > 1) ? 0.58f : 0.9f;
                float bw = aw * fraction;
                float l;
                if (align == OverlayLayout.Align.LEFT) l = area.left;
                else if (align == OverlayLayout.Align.RIGHT) l = area.right - bw;
                else l = area.left + (aw - bw) * 0.5f;
                float t = area.top + rowH * i + (rowH - barH) * 0.5f;
                float r = barH * 0.22f;
                canvas.drawRoundRect(new RectF(l, t, l + bw, t + barH), r, r, fillPaint);
            }
        }

        /**
         * 物理对齐 → StaticLayout 相对对齐：
         * ALIGN_NORMAL 在 LTR 下是左、在 RTL 下是右（起点）；ALIGN_OPPOSITE 相反。
         */
        private Layout.Alignment layoutAlign(OverlayLayout.Align a, boolean rtl) {
            if (a == OverlayLayout.Align.CENTER) return Layout.Alignment.ALIGN_CENTER;
            boolean start = (a == OverlayLayout.Align.RIGHT) == rtl;
            return start ? Layout.Alignment.ALIGN_NORMAL : Layout.Alignment.ALIGN_OPPOSITE;
        }

        private TextPaint buildTextPaint(float sizePx, int color) {
            TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            p.setTextSize(sizePx);
            p.setColor(color);
            // 文档式排版使用常规字重，贴近正文观感
            p.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            p.setSubpixelText(true);
            return p;
        }

        private TextDirectionHeuristic directionFor(boolean rtl) {
            return rtl ? TextDirectionHeuristics.FIRSTSTRONG_RTL : TextDirectionHeuristics.FIRSTSTRONG_LTR;
        }

        private StaticLayout buildStaticLayout(String text, int width, TextPaint paint,
                                               Layout.Alignment align, boolean rtl) {
            return StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
                    .setAlignment(align)
                    .setTextDirection(directionFor(rtl))
                    .setIncludePad(false)
                    .setLineSpacing(0f, 1.12f)
                    .setBreakStrategy(LineBreaker.BREAK_STRATEGY_HIGH_QUALITY)
                    .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                    .build();
        }

        private StaticLayout buildBoundedLayout(String text, int width, TextPaint paint,
                                                Layout.Alignment align, boolean rtl, int maxLines) {
            StaticLayout.Builder b = StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
                    .setAlignment(align)
                    .setTextDirection(directionFor(rtl))
                    .setIncludePad(false)
                    .setLineSpacing(0f, 1.12f)
                    .setBreakStrategy(LineBreaker.BREAK_STRATEGY_HIGH_QUALITY)
                    .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
            if (maxLines > 0) {
                b.setMaxLines(maxLines);
                b.setEllipsize(android.text.TextUtils.TruncateAt.END);
            }
            return b.build();
        }

        /**
         * 横向排版适配：在 [preferredMinSp, maxSp] 内按 0.25sp 二分求「能完整放进区域的最大字号」；
         * 不再为了减少行数主动乘 0.8/0.65 缩小字号。preferredMinSp 以下视为放不下，按区域高度限制行数
         * 并用省略号收尾，fit.truncated=true，绝不静默裁切或无限缩小。均衡折行仅在完整显示且不增加行数时采用。
         */
        private HorizontalFit prepareHorizontalFit(String text, float areaW, float areaH, float maxSp,
                                                   float preferredMinSp, Layout.Alignment align,
                                                   int color, boolean rtl) {
            final int layoutW = Math.max(8, (int) areaW);
            final float rawMax = Math.max(FloatingTypography.EMERGENCY_MIN_SP, maxSp);
            final float preferredFloor = clamp(preferredMinSp, FloatingTypography.EMERGENCY_MIN_SP, rawMax);
            // P1-5：字号上限先受「最长不可拆词」约束——保证最宽单词能放在一行内，
            // StaticLayout 就只会在词间换行，不会拆成 La/w、Busines/s、Terminolog/y。
            // 若单词在可读下限仍然放不下：先允许受限缩到放得下该词的字号（不内拆单词），并诚实标记为截断预览
            //（上层会优先尝试扩宽面板避免走到这一步），绝不为了凑字号下限而硬拆单词。
            float wordCeil = capMaxSpByRuns(text, areaW, rawMax);
            final float safeMax;
            final float minSp;
            if (wordCeil + 0.01f < rawMax) {
                if (wordCeil + 0.01f < preferredFloor) {
                    safeMax = Math.max(FloatingTypography.EMERGENCY_MIN_SP, wordCeil);
                    minSp = safeMax;
                } else {
                    safeMax = wordCeil;
                    minSp = Math.min(preferredFloor, safeMax);
                }
            } else {
                safeMax = rawMax;
                minSp = preferredFloor;
            }
            // 每次构建都使用独立 TextPaint，避免后续缩放影响已构建 StaticLayout 的绘制尺寸
            LayoutAt l = (sp) -> buildStaticLayout(text, layoutW,
                    buildTextPaint(sp * scaledDensity, color), align, rtl);
            float bestSp;
            StaticLayout bestLayout;
            boolean truncated;
            StaticLayout atMax = l.at(safeMax);
            if (atMax.getHeight() <= areaH + 0.5f) {
                bestSp = safeMax;
                bestLayout = atMax;
                truncated = false;
            } else {
                StaticLayout atMin = l.at(minSp);
                if (atMin.getHeight() <= areaH + 0.5f) {
                    float lo = minSp;
                    float hi = safeMax;
                    int guard = 0;
                    while (hi - lo > 0.25f && guard < 12) {
                        float mid = (lo + hi) * 0.5f;
                        if (l.at(mid).getHeight() <= areaH + 0.5f) {
                            lo = mid;
                        } else {
                            hi = mid;
                        }
                        guard++;
                    }
                    bestSp = lo;
                    bestLayout = l.at(bestSp);
                    truncated = false;
                } else {
                    // 最小可读字号仍放不下完整译文：按区域高度限制行数并省略号收尾
                    bestSp = minSp;
                    float truncSize = bestSp * scaledDensity;
                    StaticLayout full = l.at(bestSp);
                    int lineCount = Math.max(1, full.getLineCount());
                    int maxLines = lineCount;
                    StaticLayout bounded = full;
                    while (maxLines > 1 && bounded.getHeight() > areaH + 0.5f) {
                        maxLines--;
                        bounded = buildBoundedLayout(text, layoutW,
                                buildTextPaint(truncSize, color), align, rtl, maxLines);
                    }
                    bestLayout = bounded;
                    truncated = true;
                }
            }
            HorizontalFit fit = new HorizontalFit();
            fit.fontSp = bestSp;
            fit.truncated = truncated;
            if (!truncated) {
                StaticLayout baseLayout = bestLayout;
                final float measureSize = bestSp * scaledDensity;
                final TextPaint measureAtBest = buildTextPaint(measureSize, color);
                String wrapped = OverlayText.wrapBalanced(text, layoutW, new OverlayText.Measure() {
                    @Override
                    public float measure(String s) {
                        return measureAtBest.measureText(s);
                    }
                });
                if (!wrapped.equals(text)) {
                    StaticLayout balanced = buildStaticLayout(wrapped, layoutW,
                            buildTextPaint(measureSize, color), align, rtl);
                    if (balanced.getHeight() <= areaH + 0.5f
                            && balanced.getLineCount() <= baseLayout.getLineCount()) {
                        bestLayout = balanced;
                    }
                }
            }
            fit.layout = bestLayout;
            // wordCeil 受限缩字仍完整显示全文，不改写 truncated（只有真正省略号截断才标记），
            // 避免 UI 误报「未完整显示」，metrics 的 completeRate/readableRate 也仅统计真实截断。
            return fit;
        }
    }

    private interface LayoutAt {
        StaticLayout at(float sp);
    }

    public static Session createSession(Context ctx, Bitmap frame, List<OcrBlockGrouper.TextBlock> blocks,
                                        boolean darkBg, String targetLang) {
        return new Session(ctx, frame, blocks, darkBg, targetLang);
    }

    // ---------------- 工具 ----------------
    // 注：旧版 0.8 穿透窗口 + flattenAndCompensate 底帧亮度预补偿已移除：
    // 窗口改为完全不透明（WINDOW_ALPHA=1.0），面板直接绘制统一底色，底层原文不会再透出形成重影。

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}