package com.hytrans.app;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 悬浮翻译排版质量回归集（JVM，无 Android 依赖）。
 *
 * <p>覆盖语义分类、优先级、气泡归属几何、质量指标门禁与滚动/内容变化检测。
 * 验收阈值：可读字号展示率 ≥90%、截断率 ≤25%、气泡率 ≤50%、最小字号不低于保底 7.5sp。
 */
public class FloatingLayoutRegressionTest {

    private static OverlayLayout.Block block(float l, float t, float r, float b, float glyph,
                                             String text, float[]... lines) {
        List<FRect> lr = new ArrayList<>();
        if (lines == null || lines.length == 0) lr.add(new FRect(l, t, r, b));
        else for (float[] ln : lines) lr.add(new FRect(ln[0], ln[1], ln[2], ln[3]));
        return new OverlayLayout.Block(new FRect(l, t, r, b), lr, glyph, text);
    }

    // ---------------- 语义分类回归 ----------------

    @Test
    public void golden_document_screen_titleBodyCaption() {
        float base = 24f, W = 1000f;
        List<OverlayLayout.Block> blocks = Arrays.asList(
                block(300, 80, 700, 130, 38f, "产品使用说明"),
                block(80, 220, 920, 340, 24f, "这是一段正文说明，包含多个句子和标点符号。请仔细阅读。",
                        new float[]{80, 220, 920, 245}, new float[]{80, 260, 900, 285}, new float[]{80, 300, 760, 325}),
                block(330, 380, 670, 402, 18f, "图 1 设置界面")
        );
        FloatingSemantics.Kind[] kinds = FloatingSemantics.classifyAll(blocks, base, W, 1800f);
        assertEquals(FloatingSemantics.Kind.TITLE, kinds[0]);
        assertEquals(FloatingSemantics.Kind.BODY, kinds[1]);
        assertEquals(FloatingSemantics.Kind.CAPTION, kinds[2]);
        assertTrue(FloatingSemantics.priorityOf(kinds[0]) > FloatingSemantics.priorityOf(kinds[1]));
        assertTrue(FloatingSemantics.priorityOf(kinds[1]) > FloatingSemantics.priorityOf(kinds[2]));
    }

    @Test
    public void golden_form_screen_buttonsAndLabels() {
        float base = 24f, W = 1000f;
        List<OverlayLayout.Block> blocks = Arrays.asList(
                block(380, 500, 620, 560, 24f, "保存修改"),
                block(120, 380, 230, 406, 21f, "邮箱地址："),
                block(120, 300, 880, 420, 24f, "请输入您的邮箱地址，以便接收通知。",
                        new float[]{120, 300, 880, 325}, new float[]{120, 340, 860, 365}, new float[]{120, 380, 600, 405})
        );
        FloatingSemantics.Kind[] kinds = FloatingSemantics.classifyAll(blocks, base, W, 1800f);
        assertEquals(FloatingSemantics.Kind.BUTTON, kinds[0]);
        assertEquals(FloatingSemantics.Kind.LABEL, kinds[1]);
        assertEquals(FloatingSemantics.Kind.BODY, kinds[2]);
        assertTrue(FloatingSemantics.isCompact(FloatingSemantics.Kind.BUTTON));
        assertEquals(FloatingSemantics.Kind.BUTTON, FloatingSemantics.classifyOne(blocks.get(0), base, W));
    }

    @Test
    public void golden_table_screen_cellsKeepColumnBounds() {
        float base = 24f, W = 1000f;
        List<OverlayLayout.Block> blocks = Arrays.asList(
                block(80, 300, 300, 330, 24f, "订单编号"),
                block(360, 300, 560, 330, 24f, "金额"),
                block(640, 300, 900, 330, 24f, "状态说明")
        );
        FloatingSemantics.Kind[] kinds = FloatingSemantics.classifyAll(blocks, base, W, 1800f);
        for (FloatingSemantics.Kind k : kinds) assertEquals(FloatingSemantics.Kind.TABLE_CELL, k);
        assertTrue(FloatingSemantics.isCompact(FloatingSemantics.Kind.TABLE_CELL));
        assertTrue(FloatingSemantics.nearbyMaxDistanceScale(FloatingSemantics.Kind.TABLE_CELL)
                < FloatingSemantics.nearbyMaxDistanceScale(FloatingSemantics.Kind.BODY));
    }

    @Test
    public void golden_list_screen_keepsListItems() {
        float base = 24f, W = 1000f;
        List<OverlayLayout.Block> blocks = Arrays.asList(
                block(100, 300, 860, 366, 24f, "• 纯离线运行，不联网也可以翻译",
                        new float[]{100, 300, 520, 324}, new float[]{130, 340, 860, 364}),
                block(100, 400, 860, 440, 24f, "2. 支持悬浮窗原位翻译")
        );
        FloatingSemantics.Kind[] kinds = FloatingSemantics.classifyAll(blocks, base, W, 1800f);
        assertEquals(FloatingSemantics.Kind.LIST_ITEM, kinds[0]);
        assertEquals(FloatingSemantics.Kind.LIST_ITEM, kinds[1]);
        assertEquals(1, FloatingSemantics.priorityOf(kinds[0]));
    }

    @Test
    public void typographyFloorsPerKindAreReadable() {
        assertEquals(9.5f, FloatingSemantics.minSpOf(FloatingSemantics.Kind.BODY), 0.001f);
        assertEquals(9.5f, FloatingSemantics.minSpOf(FloatingSemantics.Kind.TABLE_CELL), 0.001f);
        assertEquals(9.0f, FloatingSemantics.minSpOf(FloatingSemantics.Kind.TITLE), 0.001f);
        assertEquals(9.0f, FloatingSemantics.minSpOf(FloatingSemantics.Kind.BUTTON), 0.001f);
        assertEquals(8.5f, FloatingSemantics.minSpOf(FloatingSemantics.Kind.LABEL), 0.001f);
        assertEquals(8.5f, FloatingSemantics.minSpOf(FloatingSemantics.Kind.CAPTION), 0.001f);
        for (FloatingSemantics.Kind k : FloatingSemantics.Kind.values()) {
            assertTrue(FloatingSemantics.minSpOf(k) >= FloatingTypography.EMERGENCY_MIN_SP);
        }
    }

    // ---------------- 气泡归属回归 ----------------

    @Test
    public void bubbleOwnership_linksEverySideToSourceAndBubbleEdges() {
        FRect src = new FRect(100, 100, 200, 130);
        FRect below = new FRect(60, 160, 260, 220);
        BubbleOwnership.Link lb = BubbleOwnership.link(src, below, AdaptiveLayout.SIDE_BELOW, 2f);
        assertNotNull(lb);
        assertEquals(130f, lb.srcY, 0.01f);
        assertEquals(160f, lb.bubbleY, 0.01f);
        assertTrue(lb.srcX >= src.left && lb.srcX <= src.right);
        assertTrue(lb.badgeCy >= below.top && lb.badgeCy <= below.bottom);

        FRect above = new FRect(60, 20, 260, 70);
        BubbleOwnership.Link la = BubbleOwnership.link(src, above, AdaptiveLayout.SIDE_ABOVE, 2f);
        assertEquals(100f, la.srcY, 0.01f);
        assertEquals(70f, la.bubbleY, 0.01f);

        FRect right = new FRect(260, 80, 400, 150);
        BubbleOwnership.Link lr = BubbleOwnership.link(src, right, AdaptiveLayout.SIDE_RIGHT, 2f);
        assertEquals(200f, lr.srcX, 0.01f);
        assertEquals(260f, lr.bubbleX, 0.01f);
        assertTrue(lr.srcY >= src.top && lr.srcY <= src.bottom);

        FRect left = new FRect(10, 80, 60, 150);
        BubbleOwnership.Link ll = BubbleOwnership.link(src, left, AdaptiveLayout.SIDE_LEFT, 2f);
        assertEquals(100f, ll.srcX, 0.01f);
        assertEquals(60f, ll.bubbleX, 0.01f);
        assertTrue(lb.radius > 0f);
    }

    // ---------------- 质量指标与门禁回归 ----------------

    @Test
    public void metrics_ratesFollowFormulaAndJsonStable() {
        FloatingLayoutMetrics.Builder b = new FloatingLayoutMetrics.Builder();
        b.add(12f, 14f, 9.5f, false, false, 4f);   // 可读、完整、原位
        b.add(10f, 11f, 9.5f, false, true, 120f);  // 可读、气泡
        b.add(9.5f, 16f, 9.5f, true, false, 2f);   // 截断（不计入可读完整）
        b.add(8.0f, 15f, 9.5f, false, false, 1f);  // 低于正文下限 -> 不可读
        FloatingLayoutMetrics.Snapshot s = b.build();
        assertEquals(4, s.total);
        assertEquals(3, s.complete);
        assertEquals(1, s.truncated);
        assertEquals(1, s.nearby);
        assertEquals(2, s.readable);
        assertEquals(0.75f, s.completeRate(), 0.001f);
        assertEquals(0.25f, s.truncationRate(), 0.001f);
        assertEquals(0.5f, s.readableRate(), 0.001f);
        assertEquals(8.0f, s.minFontSp, 0.001f);
        assertTrue(s.toJson().contains("\"total\":4"));
        assertTrue(s.toJson().contains("\"readableRate\":0.500"));
    }

    @Test
    public void regressionGate_goldenSetPassesAndBadLayoutFails() {
        // 文档/表单/表格三个场景的模拟产出（满足原位覆盖、可读率≥90%、截断≤25%、气泡≤50%）
        for (int[] counts : new int[][]{{10, 0, 0}, {10, 1, 0}, {12, 1, 0}}) {
            FloatingLayoutMetrics.Builder b = new FloatingLayoutMetrics.Builder();
            int total = counts[0], truncated = counts[1], nearby = counts[2];
            for (int i = 0; i < total; i++) {
                boolean tr = i < truncated;
                boolean nb = i >= truncated && i < truncated + nearby;
                b.add(10.5f, 14f, 9.5f, tr, nb, nb ? 110f : 6f);
            }
            assertTrue("total=" + total, FloatingLayoutMetrics.passesRegressionGate(b.build()));
        }
        // 反例：大量低于可读下限 / 小字号截断 -> 门禁必须拦截
        FloatingLayoutMetrics.Builder bad = new FloatingLayoutMetrics.Builder();
        for (int i = 0; i < 10; i++) bad.add(6.5f, 14f, 9.5f, i < 4, false, 0f);
        assertFalse(FloatingLayoutMetrics.passesRegressionGate(bad.build()));
        // 反例：译文被整体位移到附近气泡（原位覆盖率不足）-> 门禁必须拦截
        FloatingLayoutMetrics.Builder displaced = new FloatingLayoutMetrics.Builder();
        for (int i = 0; i < 10; i++) displaced.add(18f, 18f, 9.5f, false, true, 120f);
        FloatingLayoutMetrics.Snapshot ds = displaced.build();
        assertEquals(0f, ds.inPlaceRate(), 0.001f);
        assertTrue(ds.toJson().contains("\"inPlaceRate\":0.000"));
        assertFalse(FloatingLayoutMetrics.passesRegressionGate(ds));
    }

    @Test
    public void metrics_peerSpreadPenalizesMixedSizesWithinSameLevel() {
        // 同级字号相近：正文级 17.2/18、标题级 22/23 → 最大相对差 4.4% ≤5%，门禁通过
        FloatingLayoutMetrics.Builder good = new FloatingLayoutMetrics.Builder();
        good.add(FloatingTypography.Level.BODY.ordinal(), 17.2f, 18f, 9.5f, false, false, 0f);
        good.add(FloatingTypography.Level.BODY.ordinal(), 18f, 18f, 9.5f, false, false, 0f);
        good.add(FloatingTypography.Level.TITLE.ordinal(), 22f, 22f, 9f, false, false, 0f);
        good.add(FloatingTypography.Level.TITLE.ordinal(), 23f, 22f, 9f, false, false, 0f);
        FloatingLayoutMetrics.Snapshot gs = good.build();
        assertEquals(0.8f / 18f, gs.peerSpread, 0.001f);
        assertTrue(gs.peerSpread <= 0.12f);
        assertTrue(gs.toJson().contains("\"peerSpread\":"));
        assertTrue(FloatingLayoutMetrics.passesRegressionGate(gs));

        // 反例：同级正文 18 vs 11.5（差 36%），即使可读率/截断/气泡都达标也必须被门禁拦截
        FloatingLayoutMetrics.Builder bad = new FloatingLayoutMetrics.Builder();
        bad.add(FloatingTypography.Level.BODY.ordinal(), 18f, 18f, 9.5f, false, false, 0f);
        bad.add(FloatingTypography.Level.BODY.ordinal(), 17.5f, 18f, 9.5f, false, false, 0f);
        bad.add(FloatingTypography.Level.BODY.ordinal(), 11.5f, 18f, 9.5f, false, false, 0f);
        FloatingLayoutMetrics.Snapshot bs = bad.build();
        assertEquals(1.0f, bs.readableRate(), 0.001f);
        assertEquals(0f, bs.truncationRate(), 0.001f);
        assertEquals(0f, bs.nearbyRate(), 0.001f);
        assertTrue(bs.peerSpread > 0.30f);
        assertFalse(FloatingLayoutMetrics.passesRegressionGate(bs));
    }

    @Test
    public void metrics_strictGateRejectsEdgeShiftOverflowOverlapWordBreakTransparencySlow() {
        FloatingLayoutMetrics.Snapshot good = strictGoodSnapshot();
        assertEquals(0f, good.maxEdgeShiftPx, 0.001f);
        assertEquals(0, good.containerOverflow);
        assertEquals(0, good.sourceOverlap);
        assertEquals(0, good.midWordBreak);
        assertEquals(1f, good.opaqueRate(), 0.001f);
        assertEquals(1f, good.windowAlpha, 0.001f);
        assertEquals(100L, good.layoutMs);
        assertTrue(good.toJson().contains("\"maxEdgeShiftPx\":0.0"));
        assertTrue(good.toJson().contains("\"windowAlpha\":1.000"));
        assertTrue(good.toJson().contains("\"translateMs\":2000"));
        assertTrue(FloatingLayoutMetrics.passesRegressionGate(good));

        // 起点左右漂移 30px（旧 inPlace 只看盖住原框仍判 true）→ 严格门禁必须拦截
        FloatingLayoutMetrics.Builder shifted = new FloatingLayoutMetrics.Builder();
        for (int i = 0; i < 10; i++) {
            shifted.addDetailed(FloatingTypography.Level.BODY.ordinal(), 18f, 18f, 9.5f,
                    false, false, true, 10f, i == 0 ? 30f : 0f, false, false, false, true);
        }
        FloatingLayoutMetrics.Snapshot ss = shifted.build();
        assertEquals(1f, ss.inPlaceRate(), 0.001f); // 错误地把漂移块也计入 inPlace（旧口径）
        assertFalse(FloatingLayoutMetrics.passesRegressionGate(ss));

        // 容器越界 / 压到其他原文 / 词中断行 / 不透明不足 / 窗口 alpha=0.8 / 耗时超限 均单独拦截
        FloatingLayoutMetrics.Builder overflow = new FloatingLayoutMetrics.Builder();
        for (int i = 0; i < 10; i++) {
            overflow.addDetailed(FloatingTypography.Level.BODY.ordinal(), 18f, 18f, 9.5f,
                    false, false, true, 0f, 0f, i == 0, false, false, true);
        }
        assertFalse(FloatingLayoutMetrics.passesRegressionGate(overflow.build()));

        FloatingLayoutMetrics.Builder overlap = new FloatingLayoutMetrics.Builder();
        for (int i = 0; i < 10; i++) {
            overlap.addDetailed(FloatingTypography.Level.BODY.ordinal(), 18f, 18f, 9.5f,
                    false, false, true, 0f, 0f, false, i == 0, false, true);
        }
        assertFalse(FloatingLayoutMetrics.passesRegressionGate(overlap.build()));

        FloatingLayoutMetrics.Builder word = new FloatingLayoutMetrics.Builder();
        for (int i = 0; i < 10; i++) {
            word.addDetailed(FloatingTypography.Level.BODY.ordinal(), 18f, 18f, 9.5f,
                    false, false, true, 0f, 0f, false, false, i == 0, true);
        }
        FloatingLayoutMetrics.Snapshot ws = word.build();
        assertEquals(1, ws.midWordBreak);
        assertFalse(FloatingLayoutMetrics.passesRegressionGate(ws));

        FloatingLayoutMetrics.Builder translucent = new FloatingLayoutMetrics.Builder();
        for (int i = 0; i < 10; i++) {
            translucent.addDetailed(FloatingTypography.Level.BODY.ordinal(), 18f, 18f, 9.5f,
                    false, false, true, 0f, 0f, false, false, false, i != 0);
        }
        translucent.setWindowAlpha(0.8f);
        assertFalse(FloatingLayoutMetrics.passesRegressionGate(translucent.build()));

        FloatingLayoutMetrics.Builder slow = new FloatingLayoutMetrics.Builder();
        for (int i = 0; i < 10; i++) {
            slow.addDetailed(FloatingTypography.Level.BODY.ordinal(), 18f, 18f, 9.5f,
                    false, false, true, 0f, 0f, false, false, false, true);
        }
        slow.setTimings(600, 15000, 400);
        assertFalse(FloatingLayoutMetrics.passesRegressionGate(slow.build()));

        // 同级字号差 >5% 也不再放行
        FloatingLayoutMetrics.Builder peers = new FloatingLayoutMetrics.Builder();
        peers.add(FloatingTypography.Level.BODY.ordinal(), 17.0f, 18f, 9.5f, false, false, true, 0f);
        peers.add(FloatingTypography.Level.BODY.ordinal(), 18f, 18f, 9.5f, false, false, true, 0f);
        assertFalse(FloatingLayoutMetrics.passesRegressionGate(peers.build()));
    }

    private static FloatingLayoutMetrics.Snapshot strictGoodSnapshot() {
        FloatingLayoutMetrics.Builder b = new FloatingLayoutMetrics.Builder();
        for (int i = 0; i < 10; i++) {
            b.addDetailed(FloatingTypography.Level.BODY.ordinal(), 17.6f + (i % 2) * 0.4f, 18f, 9.5f,
                    i == 9, false, true, i == 9 ? 0f : 8f,
                    0f, false, false, false, true);
        }
        b.setWindowAlpha(1f);
        b.setTimings(300, 2000, 100);
        return b.build();
    }

    @Test
    public void overlayLayout_anchorRectStartsAtSourceEdgeAndNeverDriftsLeft() {
        FRect src = new FRect(1500f, 600f, 1800f, 650f);
        FRect left = OverlayLayout.anchorRect(src, OverlayLayout.Align.LEFT, 900f, 1200f, 3100f);
        assertEquals(1500f, left.left, 0.01f);
        assertEquals(2400f, left.right, 0.01f);
        // 右侧空间不足：收窄宽度，左缘仍固定原起点，绝不向左漂移盖住图标/分栏
        FRect clipped = OverlayLayout.anchorRect(src, OverlayLayout.Align.LEFT, 900f, 1200f, 2100f);
        assertEquals(1500f, clipped.left, 0.01f);
        assertEquals(2100f, clipped.right, 0.01f);
        FRect right = OverlayLayout.anchorRect(src, OverlayLayout.Align.RIGHT, 900f, 300f, 3100f);
        assertEquals(1800f, right.right, 0.01f);
        assertEquals(900f, right.left, 0.01f);
        FRect center = OverlayLayout.anchorRect(src, OverlayLayout.Align.CENTER, 500f, 1000f, 2300f);
        assertEquals(1650f, (center.left + center.right) * 0.5f, 0.01f);
        // 屏幕中线附近但不精确居中的右栏列表行，不再被 inferAlign 误判为居中
        assertEquals(OverlayLayout.Align.LEFT, OverlayLayout.inferAlign(
                Collections.singletonList(src), 3200f));
        assertEquals(OverlayLayout.Align.CENTER, OverlayLayout.inferAlign(
                Collections.singletonList(new FRect(1550f, 100f, 1650f, 140f)), 3200f));
    }

    @Test
    public void overlayText_detectsMidWordBreaksOnlyForSplitWords() {
        // StaticLayout 在单词宽度超过行宽时自动换行：行界两侧都是按词字符且无空白 → 计 1 次
        assertEquals(1, OverlayText.countMidWordBreaks("Law", new int[]{0, 2}, new int[]{2, 3}));
        assertEquals(2, OverlayText.countMidWordBreaks("Business", new int[]{0, 4, 7}, new int[]{4, 7, 8}));
        // wrapBalanced 插入的显式换行 / 正常按词换行（含空格）不算硬拆
        assertEquals(0, OverlayText.countMidWordBreaks("translate\nthis", new int[]{0, 10}, new int[]{9, 14}));
        assertEquals(0, OverlayText.countMidWordBreaks("hello world", new int[]{0, 6}, new int[]{5, 11}));
        // 中文逐字换行不算拉丁词内硬拆
        assertEquals(0, OverlayText.countMidWordBreaks("悬浮翻译", new int[]{0, 2}, new int[]{2, 4}));
    }

    // ---------------- 滚动/内容变化检测回归 ----------------

    private static int[] frameWithBands(int w, int h, int shift) {
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) {
            int v = ((y + shift) / 4) % 2 == 0 ? 40 : 210;
            int c = 0xFF000000 | (v << 16) | (v << 8) | v;
            for (int x = 0; x < w; x++) px[y * w + x] = c;
        }
        return px;
    }

    @Test
    public void frameChangeDetector_scrollDetectedAndOwnPanelsMasked() {
        int w = 36, h = 64;
        int[] base = frameWithBands(w, h, 0);
        // 视野被自家面板遮住一小块，遮罩内变白不应触发变化
        List<FRect> masks = Collections.singletonList(new FRect(0, 0, 12, 16));
        FrameChangeDetector.Grid g0 = FrameChangeDetector.sample(base, w, h, w, h, masks);
        assertTrue(g0.validCount > w * h * 0.8f);

        int[] ownOverlayOnly = base.clone();
        for (int y = 0; y < 16; y++) for (int x = 0; x < 12; x++) ownOverlayOnly[y * w + x] = 0xFFFFFFFF;
        float dOwn = FrameChangeDetector.diff(g0, FrameChangeDetector.sample(ownOverlayOnly, w, h, w, h, masks));
        assertEquals(0f, dOwn, 0.0001f);
        assertFalse(FrameChangeDetector.isContentChanged(dOwn));

        // 底层页面滚动（条纹平移 4 行）必须超过阈值
        int[] scrolled = frameWithBands(w, h, 4);
        FrameChangeDetector.Grid g1 = FrameChangeDetector.sample(scrolled, w, h, w, h, masks);
        float dScroll = FrameChangeDetector.diff(g0, g1);
        assertTrue("diff=" + dScroll, dScroll > FrameChangeDetector.CHANGE_THRESHOLD);
        assertTrue(FrameChangeDetector.isContentChanged(dScroll));
        // 同帧无变化
        assertFalse(FrameChangeDetector.isContentChanged(
                FrameChangeDetector.diff(g0, FrameChangeDetector.sample(base, w, h, w, h, masks))));
    }

    @Test
    public void frameChangeDetector_fullMaskReturnsNoJudgement() {
        int w = 10, h = 10;
        List<FRect> masks = new ArrayList<>();
        masks.add(new FRect(0, 0, 10, 10));
        FrameChangeDetector.Grid g = FrameChangeDetector.sample(frameWithBands(w, h, 0), w, h, w, h, masks);
        assertEquals(0, g.validCount);
        assertEquals(-1f, FrameChangeDetector.diff(g, g), 0.001f);
        assertFalse(FrameChangeDetector.isContentChanged(-1f));
    }
}