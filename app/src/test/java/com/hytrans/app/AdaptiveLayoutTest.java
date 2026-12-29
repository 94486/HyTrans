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

/** 悬浮翻译本轮新增纯逻辑单测：RTL 判定、优先级排序、核心区避障、邻域气泡、RTL 对齐。 */
public class AdaptiveLayoutTest {

    // ---------------- FloatingScript ----------------

    @Test
    public void script_rtlLanguageDetection() {
        for (String code : new String[]{"ar", "ar-SA", "ar_EG", "fa", "fa-IR", "he", "iw_IL",
                "ur-PK", "ps", "sd", "ug", "yi", "dv", "ckb", "ku", "syr", "nqo", "AR"}) {
            assertTrue(code, FloatingScript.isRtlLanguage(code));
        }
        for (String code : new String[]{"en", "zh", "zh-CN", "fr", "de", "ja", "ko", "ru", "es",
                "pt-BR", "hi", "th", "vi", "tr", "id", "", null}) {
            assertFalse(String.valueOf(code), FloatingScript.isRtlLanguage(code));
        }
    }

    @Test
    public void script_rtlTextUsesFirstStrongCharacter() {
        assertTrue(FloatingScript.isRtlText("مرحبا بالعالم"));
        assertTrue(FloatingScript.isRtlText("שלום עולם"));
        assertFalse(FloatingScript.isRtlText("Hello مرحبا"));
        assertFalse(FloatingScript.isRtlText("你好 مرحبا"));
        assertTrue(FloatingScript.isRtlText("مرحبا Hello"));
        // 前导数字/标点为中性，不改变首个强方向字符的判定
        assertTrue(FloatingScript.isRtlText("123 مرحبا"));
        assertFalse(FloatingScript.isRtlText("123 Hello"));
        assertFalse(FloatingScript.isRtlText("12345"));
        assertFalse(FloatingScript.isRtlText(""));
        assertFalse(FloatingScript.isRtlText(null));
    }

    @Test
    public void script_rtlClosingPunctuationStaysWithPreviousWord() {
        // 阿拉伯/波斯/乌尔都语常用标点不能落到行首：按行首禁则粘到前一个词
        for (char ch : new char[]{'،', '؛', '؟', '۔', '٪', '，', '。', '）'}) {
            assertTrue(String.valueOf(ch), OverlayText.isClosingPunct(ch));
        }
        for (char ch : new char[]{'(', '（', '「', '《'}) {
            assertTrue(String.valueOf(ch), OverlayText.isOpeningPunct(ch));
        }
    }

    @Test
    public void typography_minimumsPreferReadableAndKeepEmergencyFloor() {
        assertEquals(9.0f, FloatingTypography.PREFERRED_MIN_SP, 0.001f);
        assertEquals(9.5f, FloatingTypography.BODY_MIN_SP, 0.001f);
        assertEquals(8.5f, FloatingTypography.LABEL_MIN_SP, 0.001f);
        assertEquals(7.5f, FloatingTypography.EMERGENCY_MIN_SP, 0.001f);
        assertTrue(FloatingTypography.BODY_MIN_SP >= FloatingTypography.PREFERRED_MIN_SP);
        assertTrue(FloatingTypography.PREFERRED_MIN_SP > FloatingTypography.EMERGENCY_MIN_SP);
    }

    @Test
    public void typography_levelsShareSizeAndKeepHierarchy() {
        // 语义分类映射到三级视觉层级：正文/列表/表格单元格/按钮同级，标签/图注同级
        assertEquals(FloatingTypography.Level.TITLE,
                FloatingTypography.levelOf(FloatingSemantics.Kind.TITLE));
        for (FloatingSemantics.Kind k : new FloatingSemantics.Kind[]{
                FloatingSemantics.Kind.BODY, FloatingSemantics.Kind.LIST_ITEM,
                FloatingSemantics.Kind.TABLE_CELL, FloatingSemantics.Kind.BUTTON}) {
            assertEquals(k.name(), FloatingTypography.Level.BODY, FloatingTypography.levelOf(k));
        }
        for (FloatingSemantics.Kind k : new FloatingSemantics.Kind[]{
                FloatingSemantics.Kind.LABEL, FloatingSemantics.Kind.CAPTION}) {
            assertEquals(k.name(), FloatingTypography.Level.SECONDARY, FloatingTypography.levelOf(k));
        }
        // 同级统一字号由基准确定，与具体块 OCR 字高无关；三级保持稳定层级差
        for (float base : new float[]{9.5f, 12f, 16f, 18f, 22f}) {
            float title = FloatingTypography.initialLevelSp(FloatingTypography.Level.TITLE, base);
            float body = FloatingTypography.initialLevelSp(FloatingTypography.Level.BODY, base);
            float sec = FloatingTypography.initialLevelSp(FloatingTypography.Level.SECONDARY, base);
            assertEquals("body@" + base, Math.max(9.5f, Math.min(24f, base)), body, 0.001f);
            assertTrue("title>body@" + base, title > body + 1.0f);
            assertTrue("body>secondary@" + base, body > sec + 0.5f);
            assertTrue("title<=max@" + base, title <= FloatingTypography.MAX_SP + 0.001f);
            assertTrue("secondary>=min@" + base, sec >= FloatingTypography.LABEL_MIN_SP - 0.001f);
            assertTrue("三级字号接近@" + base, title / sec < 1.30f);
        }
        assertEquals(8.5f, FloatingTypography.initialLevelSp(FloatingTypography.Level.SECONDARY, 9.5f), 0.001f);
        assertEquals(9.5f, FloatingTypography.initialLevelSp(FloatingTypography.Level.BODY, 8f), 0.001f);
        assertEquals(24f, FloatingTypography.initialLevelSp(FloatingTypography.Level.TITLE, 22f), 0.001f);
    }

    @Test
    public void typography_peerConsensusAndFitFloorKeepSameLevelClose() {
        // 多数块仅轻微受限（均在目标 93% 以上）→ 保持统一目标，不触发整级降字号
        assertEquals(18f, FloatingTypography.consensusSp(18f, 18f,
                new float[]{18f, 18f, 17.8f, 17.6f, 17.5f}, 9.5f), 0.001f);
        // 25 分位降到 15.5 → 整级目标统一降到 15.5，而不是一块 18 一块 15.5
        assertEquals(15.5f, FloatingTypography.consensusSp(18f, 18f,
                new float[]{18f, 18f, 18f, 15.5f, 14f}, 9.5f), 0.001f);
        // 多数块都只能放 15 → 整级统一到 15
        assertEquals(15f, FloatingTypography.consensusSp(18f, 18f,
                new float[]{18f, 15f, 15f, 15f, 15f}, 9.5f), 0.001f);
        // 个别异常小块不能把整级拖到 9.5：下限为初始字号 * 0.78
        assertEquals(18f * FloatingTypography.MIN_CONSENSUS_RATIO,
                FloatingTypography.consensusSp(18f, 18f,
                        new float[]{10f, 10f, 10f, 18f}, 9.5f), 0.001f);
        // 无有效可行字号/已低于下限 → 维持当前
        assertEquals(16f, FloatingTypography.consensusSp(16f, 18f, new float[0], 9.5f), 0.001f);
        assertEquals(14.04f, FloatingTypography.consensusSp(14.04f, 18f,
                new float[]{10f, 10f, 10f}, 9.5f), 0.001f);
        // 同级排版收缩下限 = max(类型下限, 同级共识 * 0.95)，同级字号差 ≤5%，不会静默缩成一半大小
        assertEquals(17.1f, FloatingTypography.peerFitFloorSp(18f, 9.5f), 0.001f);
        assertEquals(8.5f, FloatingTypography.peerFitFloorSp(8.5f, 8.5f), 0.001f);
        assertEquals(14.25f, FloatingTypography.peerFitFloorSp(15f, 9.5f), 0.001f);
    }

    // ---------------- 优先级 ----------------

    private static OverlayLayout.Block block(float l, float t, float r, float b, float glyph, float[]... lines) {
        List<FRect> lr = new ArrayList<>();
        if (lines == null || lines.length == 0) {
            lr.add(new FRect(l, t, r, b));
        } else {
            for (float[] x : lines) lr.add(new FRect(x[0], x[1], x[2], x[3]));
        }
        return new OverlayLayout.Block(new FRect(l, t, r, b), lr, glyph);
    }

    @Test
    public void priority_titleButtonFirstThenBodyThenSmallLabels() {
        float base = 24f;
        float viewW = 1000f;
        List<OverlayLayout.Block> blocks = new ArrayList<>();
        // 0：普通正文（单行中等字号，左对齐）
        blocks.add(block(100, 300, 300, 330, 25f));
        // 1：居中标题（屏幕水平居中且不超页宽 72%）
        blocks.add(block(400, 100, 600, 140, 30f));
        // 2：单行小字号辅助标签
        blocks.add(block(100, 900, 200, 915, 16f));
        // 3：大字号按钮/强调文字（左对齐，字号 ≥ base×1.15）
        blocks.add(block(50, 700, 250, 760, 32f));

        assertEquals(2, AdaptiveLayout.priority(blocks.get(1), base, viewW));
        assertEquals(2, AdaptiveLayout.priority(blocks.get(3), base, viewW));
        assertEquals(1, AdaptiveLayout.priority(blocks.get(0), base, viewW));
        assertEquals(0, AdaptiveLayout.priority(blocks.get(2), base, viewW));

        int[] order = AdaptiveLayout.priorityOrder(blocks, base, viewW);
        assertArrayEqualsInt(new int[]{1, 3, 0, 2}, order);
    }

    @Test
    public void priorityOrder_samePriorityUsesReadingOrderAndHandlesEmpty() {
        List<OverlayLayout.Block> blocks = new ArrayList<>();
        blocks.add(block(300, 500, 500, 530, 25f));
        blocks.add(block(100, 100, 300, 130, 25f));
        blocks.add(block(100, 100, 200, 120, 25f)); // 同 top，靠左更靠前，同位置按索引
        int[] order = AdaptiveLayout.priorityOrder(blocks, 25f, 1000f);
        assertArrayEqualsInt(new int[]{1, 2, 0}, order);
        assertEquals(0, AdaptiveLayout.priorityOrder(Collections.emptyList(), 25f, 1000f).length);
        assertEquals(0, AdaptiveLayout.priorityOrder(null, 25f, 1000f).length);
    }

    // ---------------- 原位核心区 / 锚点 ----------------

    @Test
    public void coreRegion_withoutObstaclesUsesWholePageMargins() {
        FRect src = new FRect(200, 500, 600, 540);
        FRect core = AdaptiveLayout.coreRegion(src, Collections.emptyList(), 1000f, 2000f, 4f, 2f);
        assertEquals(4f, core.left, 0.01f);
        assertEquals(4f, core.top, 0.01f);
        assertEquals(996f, core.right, 0.01f);
        assertEquals(1996f, core.bottom, 0.01f);
    }

    @Test
    public void coreRegion_expandsUntilGapAroundSurroundingBlocks() {
        FRect src = new FRect(200, 500, 600, 540);
        List<FRect> obs = Arrays.asList(
                new FRect(150, 400, 650, 480),   // 上方紧邻块
                new FRect(150, 560, 650, 600),   // 下方紧邻块
                new FRect(50, 500, 150, 540),    // 左侧同高障碍
                new FRect(650, 500, 750, 540)    // 右侧同高障碍
        );
        FRect core = AdaptiveLayout.coreRegion(src, obs, 1000f, 2000f, 4f, 2f);
        assertEquals(152f, core.left, 0.01f);
        assertEquals(482f, core.top, 0.01f);
        assertEquals(648f, core.right, 0.01f);
        assertEquals(558f, core.bottom, 0.01f);
        // 核心区必须始终包含原块
        assertTrue(core.left <= src.left && core.top <= src.top
                && core.right >= src.right && core.bottom >= src.bottom);
    }

    @Test
    public void coreRegion_keepsOwnSrcWidthWhenSideObstaclesAreTight() {
        FRect src = new FRect(200, 500, 600, 540);
        // 两侧障碍紧贴原块，仍不能让核心区缩到小于原块
        List<FRect> obs = Arrays.asList(
                new FRect(180, 500, 199, 540),
                new FRect(601, 500, 620, 540)
        );
        FRect core = AdaptiveLayout.coreRegion(src, obs, 1000f, 2000f, 4f, 2f);
        assertTrue(core.width() >= src.width());
        assertTrue(core.left <= src.left && core.right >= src.right);
    }

    @Test
    public void coreRegion_boundedByColumnIgnoresOtherColumnObstacle() {
        // 左栏同高下方块不应挡住右栏块向下扩展（实测导致右栏小标题被压到 56px 高而缩字截断）
        FRect src = new FRect(1332, 833, 1555, 888);
        List<FRect> obs = Arrays.asList(
                new FRect(296, 896, 464, 964),    // 左栏块，横向不相交
                new FRect(1434, 984, 1746, 1036) // 同栏下方块
        );
        FRect core = AdaptiveLayout.coreRegion(src, obs, 3200f, 2000f, 6f, 4f, 1320f, 3100f);
        assertEquals(980f, core.bottom, 0.01f);
        assertTrue(core.top <= src.top);
        // 无分栏约束时会被左栏块卡在 892，验证新旧行为差异
        FRect unbounded = AdaptiveLayout.coreRegion(src, obs, 3200f, 2000f, 6f, 4f);
        assertEquals(892f, unbounded.bottom, 0.01f);
    }

    @Test
    public void anchorRegions_ordersTopThenFullThenUp() {
        FRect src = new FRect(200, 500, 600, 540);
        FRect core = new FRect(152, 482, 648, 558);
        List<AdaptiveLayout.AnchorRegion> anchors = AdaptiveLayout.anchorRegions(core, src);
        assertEquals(3, anchors.size());
        assertEquals(AdaptiveLayout.ANCHOR_TOP, anchors.get(0).anchor);
        assertEquals(src.top, anchors.get(0).rect.top, 0.01f);
        assertEquals(core.bottom, anchors.get(0).rect.bottom, 0.01f);
        assertEquals(AdaptiveLayout.ANCHOR_FULL, anchors.get(1).anchor);
        assertEquals(core.top, anchors.get(1).rect.top, 0.01f);
        assertEquals(core.bottom, anchors.get(1).rect.bottom, 0.01f);
        assertEquals(AdaptiveLayout.ANCHOR_UP, anchors.get(2).anchor);
        assertEquals(core.top, anchors.get(2).rect.top, 0.01f);
        assertEquals(src.bottom, anchors.get(2).rect.bottom, 0.01f);

        // 没有任何扩展空间时只保留 TOP
        List<AdaptiveLayout.AnchorRegion> tight = AdaptiveLayout.anchorRegions(src, src);
        assertEquals(1, tight.size());
        assertEquals(AdaptiveLayout.ANCHOR_TOP, tight.get(0).anchor);
        // core 只向下扩展（顶部贴原块顶）时得到 TOP（从原顶向下）与 UP（仅原高度，避免贴着底部越界）
        List<AdaptiveLayout.AnchorRegion> downOnly = AdaptiveLayout.anchorRegions(
                new FRect(152, 500, 648, 558), src);
        assertEquals(2, downOnly.size());
        assertEquals(AdaptiveLayout.ANCHOR_TOP, downOnly.get(0).anchor);
        assertEquals(AdaptiveLayout.ANCHOR_UP, downOnly.get(1).anchor);
        assertEquals(src.bottom, downOnly.get(1).rect.bottom, 0.01f);
    }

    // ---------------- 邻近气泡区域 ----------------

    @Test
    public void nearbyRegions_findsBelowAboveRightAndLeftGaps() {
        FRect src = new FRect(400, 900, 600, 940);
        List<FRect> obs = Collections.singletonList(src);
        List<AdaptiveLayout.NearbyRegion> regions = AdaptiveLayout.nearbyRegions(
                src, obs, new float[]{200f}, 1000f, 2000f, 4f, 2f, 500f);
        boolean below = false, above = false, right = false, left = false;
        for (AdaptiveLayout.NearbyRegion r : regions) {
            switch (r.side) {
                case AdaptiveLayout.SIDE_BELOW:
                    below = true;
                    assertEquals(942f, r.rect.top, 0.5f);
                    assertTrue(r.rect.bottom >= 1996f - 0.5f);
                    break;
                case AdaptiveLayout.SIDE_ABOVE:
                    above = true;
                    assertEquals(898f, r.rect.bottom, 0.5f);
                    assertTrue(r.rect.top <= 4f + 0.5f);
                    break;
                case AdaptiveLayout.SIDE_RIGHT:
                    right = true;
                    assertEquals(602f, r.rect.left, 0.5f);
                    break;
                case AdaptiveLayout.SIDE_LEFT:
                    left = true;
                    assertEquals(398f, r.rect.right, 0.5f);
                    break;
                default:
                    break;
            }
        }
        assertTrue("below", below);
        assertTrue("above", above);
        assertTrue("right", right);
        assertTrue("left", left);
        // 结果按距离升序（同距离按方位）；紧贴原块上下最近距离为 0
        assertTrue(regions.get(0).distance <= regions.get(regions.size() - 1).distance);
    }

    @Test
    public void nearbyRegions_avoidsOtherObstaclesAndRespectsMaxDistance() {
        FRect src = new FRect(400, 900, 600, 940);
        FRect blockerBelow = new FRect(350, 960, 650, 1300);
        FRect blockerAbove = new FRect(350, 500, 650, 860);
        List<FRect> obs = Arrays.asList(src, blockerBelow, blockerAbove);
        List<AdaptiveLayout.NearbyRegion> regions = AdaptiveLayout.nearbyRegions(
                src, obs, new float[]{200f}, 1000f, 2000f, 4f, 2f, 500f);
        for (AdaptiveLayout.NearbyRegion r : regions) {
            // 邻近候选绝不能覆盖原块或障碍
            assertFalse(r.rect.left < src.right && r.rect.right > src.left
                    && r.rect.top < src.bottom && r.rect.bottom > src.top);
            if (r.side == AdaptiveLayout.SIDE_BELOW) {
                // 要么在原块与下方障碍之间的小空隙，要么完全越过下方障碍
                assertTrue("must clear blocker", r.rect.top >= blockerBelow.bottom + 2f - 0.5f
                        || r.rect.bottom <= blockerBelow.top - 2f + 0.5f);
            }
            if (r.side == AdaptiveLayout.SIDE_ABOVE) {
                assertTrue("must clear blocker", r.rect.bottom <= blockerAbove.top - 2f + 0.5f
                        || r.rect.top >= blockerAbove.bottom + 2f - 0.5f);
            }
            assertTrue(r.rect.left >= 4f - 0.5f && r.rect.right <= 996f + 0.5f);
            assertTrue(r.rect.top >= 4f - 0.5f && r.rect.bottom <= 1996f + 0.5f);
        }
        // 下方越过障碍后的空白距离 = 1302 - 940 = 362；超过 100 的 maxDistance 时该候选被丢弃
        List<AdaptiveLayout.NearbyRegion> limited = AdaptiveLayout.nearbyRegions(
                src, obs, new float[]{200f}, 1000f, 2000f, 4f, 2f, 100f);
        for (AdaptiveLayout.NearbyRegion r : limited) {
            assertTrue(r.distance <= 100f + 0.01f);
            assertFalse("far below gap must be dropped",
                    r.side == AdaptiveLayout.SIDE_BELOW && r.rect.top >= 1302f - 0.5f);
        }
    }

    @Test
    public void nearbyRegions_emptyWhenNoSpaceOrInvalidInput() {
        FRect src = new FRect(4, 4, 996, 1996);
        List<AdaptiveLayout.NearbyRegion> regions = AdaptiveLayout.nearbyRegions(
                src, Collections.singletonList(src), new float[]{200f}, 1000f, 2000f, 4f, 2f, 500f);
        assertTrue(regions.isEmpty());
        assertTrue(AdaptiveLayout.nearbyRegions(null, null, new float[]{10f}, 1000, 2000, 4, 2, 500).isEmpty());
        assertTrue(AdaptiveLayout.nearbyRegions(src, Collections.emptyList(), new float[0], 1000, 2000, 4, 2, 500).isEmpty());
    }

    // ---------------- 分栏容器边界 ----------------

    @Test
    public void columnBounds_dualPaneClampsEachPaneAndSinglePaneStaysFullWidth() {
        // 双栏：左栏 [40..900]，右栏 [1300..2950]，中间空通道 [900..1300]
        List<FRect> dual = Arrays.asList(
                new FRect(40, 100, 400, 140), new FRect(300, 300, 900, 340),
                new FRect(1300, 100, 2950, 150), new FRect(1500, 400, 2400, 450));
        float[][] cb = AdaptiveLayout.columnBounds(dual, 3200f, 16f, 160f);
        for (int i = 0; i < 2; i++) {
            assertTrue(cb[i][0] <= dual.get(i).left);
            assertTrue(cb[i][1] >= dual.get(i).right);
            assertTrue("left pane right=" + cb[i][1] + " must not cross gutter", cb[i][1] <= 1300f);
        }
        for (int i = 2; i < 4; i++) {
            assertTrue("right pane left=" + cb[i][0] + " must stay right of gutter", cb[i][0] >= 900f);
            assertTrue(cb[i][1] >= dual.get(i).right);
        }
        // 单栏（右侧没有内容）不会把右侧留白识别成内部通道
        List<FRect> single = Arrays.asList(
                new FRect(40, 100, 400, 140), new FRect(40, 300, 700, 340));
        float[][] sb = AdaptiveLayout.columnBounds(single, 3200f, 16f, 160f);
        for (int i = 0; i < 2; i++) {
            assertEquals(16f, sb[i][0], 0.01f);
            assertEquals(3184f, sb[i][1], 0.01f);
        }
        // 边界始终包住原块
        assertTrue(cb[0][0] <= dual.get(0).left && cb[0][1] >= dual.get(0).right);
    }

    // ---------------- RTL 对齐 ----------------

    @Test
    public void alignForRtl_singleLineDefaultsToRightExceptFlushLeft() {
        FRect normal = new FRect(300, 500, 600, 540);
        FRect flushLeft = new FRect(10, 500, 280, 540);
        FRect centered = new FRect(400, 100, 600, 140);

        assertEquals(OverlayLayout.Align.RIGHT, AdaptiveLayout.alignForRtl(
                OverlayLayout.Align.LEFT, normal, 1, true, 1000f, 2f));
        assertEquals(OverlayLayout.Align.LEFT, AdaptiveLayout.alignForRtl(
                OverlayLayout.Align.LEFT, flushLeft, 1, true, 1000f, 2f));
        // 多行保持原几何对齐
        assertEquals(OverlayLayout.Align.LEFT, AdaptiveLayout.alignForRtl(
                OverlayLayout.Align.LEFT, normal, 2, true, 1000f, 2f));
        // 居中永远居中
        assertEquals(OverlayLayout.Align.CENTER, AdaptiveLayout.alignForRtl(
                OverlayLayout.Align.CENTER, centered, 1, true, 1000f, 2f));
        // 非 RTL 目标不改动
        assertEquals(OverlayLayout.Align.LEFT, AdaptiveLayout.alignForRtl(
                OverlayLayout.Align.LEFT, normal, 1, false, 1000f, 2f));
        // RTL 下原本右对齐保持不变
        assertEquals(OverlayLayout.Align.RIGHT, AdaptiveLayout.alignForRtl(
                OverlayLayout.Align.RIGHT, normal, 1, true, 1000f, 2f));
    }

    @Test
    public void alignForRtl_handlesNullSourceSafely() {
        assertEquals(OverlayLayout.Align.LEFT, AdaptiveLayout.alignForRtl(
                OverlayLayout.Align.LEFT, null, 1, true, 1000f, 2f));
    }

    private static void assertArrayEqualsInt(int[] expected, int[] actual) {
        assertNotNull(actual);
        assertEquals("length", expected.length, actual.length);
        for (int i = 0; i < expected.length; i++) {
            assertEquals("index " + i, expected[i], actual[i]);
        }
    }
}