package com.hytrans.app;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** 悬浮翻译纯逻辑单测：预补偿数学、自适应配色、OCR 分块、原位排版、均衡折行。 */
public class FloatingTranslateLogicTest {

    // ---------------- PrecompMath ----------------

    @Test
    public void precomp_roundTripsSafeColorsForAnyUnderlying() {
        for (int t = PrecompMath.SAFE_MIN; t <= PrecompMath.SAFE_MAX; t += 3) {
            for (int f = 0; f <= 255; f += 5) {
                int c = PrecompMath.encode(t, f);
                assertTrue("encoded in range", c >= 0 && c <= 255);
                int shown = PrecompMath.composite(c, f);
                assertTrue("target=" + t + " f=" + f + " shown=" + shown, Math.abs(shown - t) <= 1);
            }
        }
    }

    @Test
    public void precomp_extremesClamp() {
        assertEquals(0, PrecompMath.encode(0, 255));
        assertTrue(PrecompMath.encode(255, 0) <= 255);
        assertEquals(PrecompMath.SAFE_MIN, PrecompMath.clampTargetChannel(10));
        assertEquals(PrecompMath.SAFE_MAX, PrecompMath.clampTargetChannel(250));
        assertEquals(120, PrecompMath.clampTargetChannel(120));
    }

    // ---------------- ColorAdapt ----------------

    @Test
    public void colorAdapt_lightBackgroundGetsLightSafePalette() {
        ColorAdapt.Palette p = ColorAdapt.palette(0xFFFFFFFF, null);
        assertTrue(p.lightBg);
        assertTrue(ColorAdapt.relativeLuminance(p.bg) > ColorAdapt.relativeLuminance(p.text));
        assertTrue(ColorAdapt.contrastRatio(p.bg, p.text) >= 4.5);
        assertSafe(p);
    }

    @Test
    public void colorAdapt_darkBackgroundGetsDarkSafePalette() {
        ColorAdapt.Palette p = ColorAdapt.palette(0xFF101014, null);
        assertFalse(p.lightBg);
        assertTrue(ColorAdapt.relativeLuminance(p.text) > ColorAdapt.relativeLuminance(p.bg));
        assertTrue(ColorAdapt.contrastRatio(p.bg, p.text) >= 4.5);
        assertSafe(p);
    }

    @Test
    public void colorAdapt_inkSampleOverridesAndStaysReadable() {
        ColorAdapt.Palette base = ColorAdapt.palette(0xFFFFFFFF, null);
        Integer ink = ColorAdapt.inkTextOr(base.bg, 0xFF102030, true);
        assertTrue(ink != null);
        assertTrue(ColorAdapt.contrastRatio(base.bg, ink) >= 4.5);
        assertChannelSafe(ink);
        // 墨色比底色还亮（极性不符）时忽略
        assertEquals(null, ColorAdapt.inkTextOr(base.bg, 0xFFF0F0F0, true));
    }

    @Test
    public void colorAdapt_midGrayStillProducesSafeReadablePalette() {
        ColorAdapt.Palette p = ColorAdapt.palette(0xFF808080, null);
        assertTrue(ColorAdapt.contrastRatio(p.bg, p.text) >= 4.5);
        assertSafe(p);
    }

    @Test
    public void colorAdapt_unifiedThemesAreFixedSafeAndReadable() {
        ColorAdapt.Palette light = ColorAdapt.unified(false);
        ColorAdapt.Palette dark = ColorAdapt.unified(true);
        assertTrue(light.lightBg);
        assertFalse(dark.lightBg);
        assertEquals(ColorAdapt.UNIFIED_LIGHT.bg, light.bg);
        assertEquals(ColorAdapt.UNIFIED_DARK.bg, dark.bg);
        // 统一底色不随原文采样变化：同主题多次取用得到同一底板/字色
        assertEquals(light.bg, ColorAdapt.unified(false).bg);
        assertEquals(dark.text, ColorAdapt.unified(true).text);
        assertTrue(ColorAdapt.relativeLuminance(light.bg) > ColorAdapt.relativeLuminance(light.text));
        assertTrue(ColorAdapt.relativeLuminance(dark.text) > ColorAdapt.relativeLuminance(dark.bg));
        assertTrue(ColorAdapt.contrastRatio(light.bg, light.text) >= 4.5);
        assertTrue(ColorAdapt.contrastRatio(dark.bg, dark.text) >= 4.5);
        assertSafe(light);
        assertSafe(dark);
        assertTrue(light.bg != dark.bg);
    }

    // ---------------- FloatingTypography ----------------

    @Test
    public void typography_weightedMedianRespectsWeights() {
        // 两块：小字 1 行（40px）、大字 3 行（80px），按行数加权中位数应取 80
        assertEquals(80f, FloatingTypography.weightedMedian(
                new float[]{40f, 80f}, new int[]{1, 3}), 0.001f);
        // 权重相同则取中间两值之一（低值侧）
        assertEquals(40f, FloatingTypography.weightedMedian(
                new float[]{40f, 80f}, new int[]{1, 1}), 0.001f);
        assertEquals(0f, FloatingTypography.weightedMedian(new float[0], new int[0]), 0.001f);
        assertEquals(0f, FloatingTypography.weightedMedian(new float[]{30f}, new int[]{0}), 0.001f);
    }

    @Test
    public void typography_baseAndHarmonizedKeepLayoutScaleCoherent() {
        float density = 2f, scaled = 2f;
        // 基准：12dp 字高（24px）×0.96 = 23.04px，落在 [19px, 44px] 内
        float base = FloatingTypography.sessionBasePx(new float[]{24f}, new int[]{1}, density, scaled);
        assertEquals(23.04f, base, 0.01f);
        float baseSp = base / scaled;
        // 三级统一字号：同级不再按单块 OCR 字高抖动，正文取基准，标题/辅助只保留轻量层级差且彼此接近
        float bodySp = FloatingTypography.initialLevelSp(FloatingTypography.Level.BODY, baseSp);
        float titleSp = FloatingTypography.initialLevelSp(FloatingTypography.Level.TITLE, baseSp);
        float secSp = FloatingTypography.initialLevelSp(FloatingTypography.Level.SECONDARY, baseSp);
        assertEquals(23.04f, bodySp * scaled, 0.01f);
        float expTitle = Math.max(bodySp * FloatingTypography.TITLE_SCALE, bodySp + 1.5f);
        float expSec = Math.min(bodySp * FloatingTypography.SECONDARY_SCALE, bodySp - 1f);
        assertEquals(expTitle * scaled, titleSp * scaled, 0.01f);
        assertEquals(expSec * scaled, secSp * scaled, 0.01f);
        assertTrue(titleSp > bodySp);
        assertTrue(bodySp > secSp);
        assertTrue("三级字号应彼此接近", titleSp / secSp < 1.30f);
        // 极小/极大 base 仍按 9.5dp ~ 22sp 限制基准
        float tiny = FloatingTypography.sessionBasePx(new float[]{4f}, new int[]{1}, density, scaled);
        assertEquals(19f, tiny, 0.01f);
        float huge = FloatingTypography.sessionBasePx(new float[]{200f}, new int[]{1}, density, scaled);
        assertEquals(44f, huge, 0.01f);
    }

    private static void assertSafe(ColorAdapt.Palette p) {
        for (int c : new int[]{p.bg, p.text, p.outline, p.border}) assertChannelSafe(c);
    }

    private static void assertChannelSafe(int color) {
        int[] ch = {ColorAdapt.red(color), ColorAdapt.green(color), ColorAdapt.blue(color)};
        for (int v : ch) {
            assertTrue("channel " + v + " out of safe range for " + Integer.toHexString(color),
                    v >= PrecompMath.SAFE_MIN && v <= PrecompMath.SAFE_MAX);
        }
    }

    // ---------------- OcrBlockGrouper ----------------

    private static OcrBlockGrouper.OcrLine line(String text, float x, float y, float w, float h) {
        return new OcrBlockGrouper.OcrLine(text, 0.95f, x, y, w, h);
    }

    @Test
    public void grouper_mergesCjkParagraphWithoutSpaces() {
        List<OcrBlockGrouper.OcrLine> lines = Arrays.asList(
                line("人工智能正在改变", 100, 100, 400, 30),
                line("我们的工作方式。", 100, 142, 360, 30));
        List<OcrBlockGrouper.TextBlock> blocks = OcrBlockGrouper.group(lines);
        assertEquals(1, blocks.size());
        assertEquals("人工智能正在改变我们的工作方式。", blocks.get(0).text);
        assertEquals(2, blocks.get(0).lineRects.size());
        assertEquals(100f, blocks.get(0).rect.left, 0.01f);
        assertEquals(172f, blocks.get(0).rect.bottom, 0.01f);
    }

    @Test
    public void grouper_mergesLatinLinesWithSpaceAndHyphen() {
        List<OcrBlockGrouper.OcrLine> lines = Arrays.asList(
                line("Machine translation is", 100, 100, 400, 30),
                line("trans-", 100, 142, 120, 30),
                line("forming the way we work.", 100, 184, 380, 30));
        List<OcrBlockGrouper.TextBlock> blocks = OcrBlockGrouper.group(lines);
        assertEquals(1, blocks.size());
        assertEquals("Machine translation is transforming the way we work.", blocks.get(0).text);
    }

    @Test
    public void grouper_keepsSeparateParagraphsAndColumnsApart() {
        List<OcrBlockGrouper.OcrLine> lines = Arrays.asList(
                line("第一段第一行", 100, 100, 300, 30),
                line("第一段第二行", 100, 140, 300, 30),
                // 段间距较大（> 0.85 行高）
                line("第二段只有一行", 100, 230, 300, 30),
                // 同一水平带的右侧另一栏
                line("右栏文字", 600, 100, 250, 30));
        List<OcrBlockGrouper.TextBlock> blocks = OcrBlockGrouper.group(lines);
        assertEquals(3, blocks.size());
        boolean sawTwoLineBlock = false;
        boolean sawRightColumn = false;
        for (OcrBlockGrouper.TextBlock b : blocks) {
            if (b.lineRects.size() == 2) {
                sawTwoLineBlock = true;
                assertEquals("第一段第一行第一段第二行", b.text);
            }
            if (b.text.equals("右栏文字")) sawRightColumn = true;
        }
        assertTrue(sawTwoLineBlock);
        assertTrue(sawRightColumn);
    }

    @Test
    public void grouper_mergesSameLineTinyFragments() {
        // WLAN SSID「HomeWiFi 101 2.4G/5G」被 OCR 拆成间距很小的三片：应先拼成一条再翻译
        List<OcrBlockGrouper.OcrLine> lines = Arrays.asList(
                new OcrBlockGrouper.OcrLine("HomeWiFi", 0.9f, 100, 100, 70, 30),
                new OcrBlockGrouper.OcrLine("101", 0.9f, 178, 100, 40, 30),
                new OcrBlockGrouper.OcrLine("2.4G/5G", 0.9f, 226, 100, 80, 30),
                // 右侧另一列间距远大于阈值，不能误并
                new OcrBlockGrouper.OcrLine("右栏文字", 0.9f, 520, 100, 120, 30));
        List<OcrBlockGrouper.TextBlock> blocks = OcrBlockGrouper.group(lines);
        assertEquals(2, blocks.size());
        boolean sawMerged = false;
        boolean sawRight = false;
        for (OcrBlockGrouper.TextBlock b : blocks) {
            if (b.text.equals("HomeWiFi 101 2.4G/5G")) sawMerged = true;
            if (b.text.equals("右栏文字")) sawRight = true;
        }
        assertTrue(sawMerged);
        assertTrue(sawRight);
    }

    @Test
    public void grouper_mergesSsidAndBandBadge() {
        // 系统设置 WLAN 列表：SSID 与右侧频段徽标间距约 0.42 倍行高，应拼成一条
        List<OcrBlockGrouper.OcrLine> lines = Arrays.asList(
                new OcrBlockGrouper.OcrLine("MyRouter_5G", 0.95f, 1451, 628, 355, 65),
                new OcrBlockGrouper.OcrLine("5G", 0.95f, 1833, 632, 79, 56));
        List<OcrBlockGrouper.TextBlock> blocks = OcrBlockGrouper.group(lines);
        assertEquals(1, blocks.size());
        assertEquals("MyRouter_5G 5G", blocks.get(0).text);
    }

    @Test
    public void grouper_mergesTightBandBadgeWithSmallBox() {
        // OCR 对徽标内数字框更紧（高度只有 SSID 的约 0.55 倍），仍应按基线居中对齐合并
        List<OcrBlockGrouper.OcrLine> lines = Arrays.asList(
                new OcrBlockGrouper.OcrLine("Office-AP-5G", 0.95f, 1451, 1570, 328, 65),
                new OcrBlockGrouper.OcrLine("5G", 0.95f, 1806, 1584, 79, 38));
        List<OcrBlockGrouper.TextBlock> blocks = OcrBlockGrouper.group(lines);
        assertEquals(1, blocks.size());
        assertEquals("Office-AP-5G 5G", blocks.get(0).text);
    }

    @Test
    public void grouper_mergesWideBandBadge() {
        // 徽标 OCR 框可能更小、与 SSID 间距接近 0.9 倍行高；识别为频段徽标后仍应与 SSID 合并
        List<OcrBlockGrouper.OcrLine> lines = Arrays.asList(
                new OcrBlockGrouper.OcrLine("Office-AP-5G", 0.95f, 1451, 1570, 328, 65),
                new OcrBlockGrouper.OcrLine("2.4G/5G", 0.90f, 1836, 1590, 110, 28));
        List<OcrBlockGrouper.TextBlock> blocks = OcrBlockGrouper.group(lines);
        assertEquals(1, blocks.size());
        assertEquals("Office-AP-5G 2.4G/5G", blocks.get(0).text);
    }

    @Test
    public void grouper_filtersIconNoise() {
        assertTrue(OcrBlockGrouper.isLikelyIconNoise("川", 0.55f, 55f, 45f, 2000f));
        assertTrue(OcrBlockGrouper.isLikelyIconNoise("8", 0.60f, 48f, 50f, 2000f));
        // 刷新/底部图标被识成单个拉丁字母（高置信度也要过滤）
        assertTrue(OcrBlockGrouper.isLikelyIconNoise("C", 0.99f, 68f, 66f, 2000f));
        assertTrue(OcrBlockGrouper.isLikelyIconNoise("P", 0.80f, 64f, 62f, 2000f));
        // 真实正文单字/大号单字/高置信度数字不应被过滤
        assertFalse(OcrBlockGrouper.isLikelyIconNoise("山", 0.95f, 55f, 45f, 2000f));
        assertFalse(OcrBlockGrouper.isLikelyIconNoise("是", 0.95f, 65f, 65f, 2000f));
        assertFalse(OcrBlockGrouper.isLikelyIconNoise("8", 0.95f, 48f, 50f, 2000f));
        assertFalse(OcrBlockGrouper.isLikelyIconNoise("5G", 0.50f, 79f, 56f, 2000f));
    }

    @Test
    public void grouper_dropsLowConfidenceSingleHanIconBesideStrongText() {
        // Wi-Fi 图标被 OCR 认成低置信度「川」，与右侧高置信度 SSID 同一行时应丢弃，避免合成 "川 CMCC…"
        List<OcrBlockGrouper.OcrLine> lines = Arrays.asList(
                new OcrBlockGrouper.OcrLine("川", 0.898f, 1360, 1180, 76, 54),
                new OcrBlockGrouper.OcrLine("Office-AP-2.4G", 0.999f, 1430, 1180, 396, 46),
                new OcrBlockGrouper.OcrLine("2.4G", 0.999f, 1846, 1180, 110, 50));
        List<OcrBlockGrouper.TextBlock> blocks = OcrBlockGrouper.group(lines);
        assertEquals(1, blocks.size());
        assertEquals("Office-AP-2.4G 2.4G", blocks.get(0).text);
        // 高置信度单字或孤立单字不应被误删
        List<OcrBlockGrouper.OcrLine> keep = Arrays.asList(
                new OcrBlockGrouper.OcrLine("译", 0.98f, 1360, 1180, 76, 54),
                new OcrBlockGrouper.OcrLine("Office-AP-2.4G", 0.999f, 1430, 1180, 396, 46));
        List<OcrBlockGrouper.TextBlock> kept = OcrBlockGrouper.group(keep);
        assertEquals(1, kept.size());
        assertTrue(kept.get(0).text.startsWith("译"));
    }

    @Test
    public void needsTranslation_skipsLatinOnlyForEnglishTarget() {
        // 目标英文时，纯拉丁/数字/符号（SSID、品牌、已是英文控件）不送模型，保留原始像素
        assertFalse(FloatingTranslator.needsTranslation("Office-AP-2.4G 2.4G", "en"));
        assertFalse(FloatingTranslator.needsTranslation("Office-AP_5G", "en-US"));
        assertFalse(FloatingTranslator.needsTranslation("403 2.4G/5G", "en"));
        assertFalse(FloatingTranslator.needsTranslation("", "en"));
        // 含中文/日文等非拉丁文字必须翻译
        assertTrue(FloatingTranslator.needsTranslation("设置", "en"));
        assertTrue(FloatingTranslator.needsTranslation("川 Office-AP", "en"));
        assertTrue(FloatingTranslator.needsTranslation("Wi-Fi 设置", "en"));
        // 其他目标语言不做该跳过
        assertTrue(FloatingTranslator.needsTranslation("Office-AP_5G", "zh-CN"));
        assertTrue(FloatingTranslator.needsTranslation("Wi-Fi", "ja"));
    }

    @Test
    public void grouper_filtersLowConfidenceAndEmptyNoise() {
        List<OcrBlockGrouper.OcrLine> lines = new ArrayList<>();
        lines.add(new OcrBlockGrouper.OcrLine("   ", 0.99f, 10, 10, 100, 20));
        lines.add(new OcrBlockGrouper.OcrLine("模糊噪声", 0.1f, 10, 50, 100, 20));
        lines.add(new OcrBlockGrouper.OcrLine("有效文字", 0.9f, 10, 90, 100, 20));
        List<OcrBlockGrouper.TextBlock> blocks = OcrBlockGrouper.group(lines);
        assertEquals(1, blocks.size());
        assertEquals("有效文字", blocks.get(0).text);
    }

    @Test
    public void grouper_capsBlockLines() {
        List<OcrBlockGrouper.OcrLine> lines = new ArrayList<>();
        for (int i = 0; i < 20; i++) lines.add(line("第" + i + "行内容", 100, 100 + i * 40, 400, 30));
        List<OcrBlockGrouper.TextBlock> blocks = OcrBlockGrouper.group(lines);
        assertTrue(blocks.size() >= 2);
        for (OcrBlockGrouper.TextBlock b : blocks) assertTrue(b.lineRects.size() <= OcrBlockGrouper.MAX_LINES);
    }

    // ---------------- OverlayLayout ----------------

    private static List<OverlayLayout.Block> sampleBlocks() {
        List<OverlayLayout.Block> list = new ArrayList<>();
        FRect a = new FRect(100, 100, 500, 160);
        FRect b = new FRect(100, 300, 500, 360);
        FRect c = new FRect(560, 300, 900, 360);
        list.add(new OverlayLayout.Block(a, Arrays.asList(a)));
        list.add(new OverlayLayout.Block(b, Arrays.asList(b)));
        list.add(new OverlayLayout.Block(c, Arrays.asList(c)));
        return list;
    }

    @Test
    public void layout_slotsContainSourceAndStayInsideView() {
        float w = 1000, h = 2000, margin = 4, padX = 10, padY = 8, gap = 6;
        List<OverlayLayout.Block> blocks = sampleBlocks();
        List<OverlayLayout.Slot> slots = OverlayLayout.resolve(blocks, w, h, margin, padX, padY, gap,
                i -> blocks.get(i).src.width() + 2 * padX);
        assertEquals(3, slots.size());
        for (int i = 0; i < slots.size(); i++) {
            FRect src = blocks.get(i).src;
            OverlayLayout.Slot s = slots.get(i);
            assertTrue("slot " + i + " must contain src", s.bounds.left <= src.left + 0.01f
                    && s.bounds.top <= src.top + 0.01f && s.bounds.right >= src.right - 0.01f
                    && s.bounds.bottom >= src.bottom - 0.01f);
            assertTrue(s.bounds.left >= margin - 0.01f && s.bounds.top >= margin - 0.01f
                    && s.bounds.right <= w - margin + 0.01f && s.bounds.bottom <= h - margin + 0.01f);
            assertTrue("prefW at least src width", s.prefW >= src.width() - 0.01f);
            assertTrue("prefW fits bounds", s.prefW <= s.bounds.width() + 0.01f);
        }
        // 上下相邻的两块：上块的可放置区域不得侵入下块，保留 gap
        assertTrue(slots.get(0).bounds.bottom <= blocks.get(1).src.top - gap + 0.01f);
        // 下块向上扩展不得盖住上块
        assertTrue(slots.get(1).bounds.top >= blocks.get(0).src.bottom + gap - 0.01f);
    }

    @Test
    public void layout_inferAlignFollowsLineEdges() {
        // 单行默认左对齐（文档正文/列表），仅当在屏幕水平居中且较窄时视为居中标题
        assertEquals(OverlayLayout.Align.LEFT, OverlayLayout.inferAlign(Arrays.asList(new FRect(100, 0, 300, 30))));
        assertEquals(OverlayLayout.Align.CENTER,
                OverlayLayout.inferAlign(Arrays.asList(new FRect(450, 0, 550, 30)), 1000f));
        assertEquals(OverlayLayout.Align.LEFT,
                OverlayLayout.inferAlign(Arrays.asList(new FRect(40, 0, 600, 30)), 1000f));
        assertEquals(OverlayLayout.Align.LEFT, OverlayLayout.inferAlign(Arrays.asList(
                new FRect(100, 0, 400, 30), new FRect(100, 40, 260, 70), new FRect(100, 80, 330, 110))));
        assertEquals(OverlayLayout.Align.RIGHT, OverlayLayout.inferAlign(Arrays.asList(
                new FRect(200, 0, 400, 30), new FRect(340, 40, 400, 70), new FRect(300, 80, 400, 110))));
        assertEquals(OverlayLayout.Align.CENTER, OverlayLayout.inferAlign(Arrays.asList(
                new FRect(100, 0, 300, 30), new FRect(120, 40, 280, 70))));
    }

    // ---------------- OcrBlockGrouper：文档段落规则 ----------------

    @Test
    public void grouper_mergesGenerousLineSpacing() {
        // 宽松正文行距：间隔 26px = 0.87 倍行高（≤0.90 上限）
        List<OcrBlockGrouper.OcrLine> lines = Arrays.asList(
                line("宽行距排版的第一行", 100, 100, 400, 30),
                line("宽行距排版的第二行", 100, 156, 400, 30));
        List<OcrBlockGrouper.TextBlock> blocks = OcrBlockGrouper.group(lines);
        assertEquals(1, blocks.size());
        assertEquals(2, blocks.get(0).lineRects.size());
    }

    @Test
    public void grouper_splitsParagraphAfterShortSentenceLine() {
        // 末行短且以句末标点结束 → 段落结束（即使行距正常也不与下一段合并）
        List<OcrBlockGrouper.OcrLine> lines = Arrays.asList(
                line("这是第一段的第一行内容", 100, 100, 420, 30),
                line("写到一半换行。", 100, 140, 180, 30),
                line("这是第二段第一行内容", 100, 180, 420, 30));
        List<OcrBlockGrouper.TextBlock> blocks = OcrBlockGrouper.group(lines);
        assertEquals(2, blocks.size());
        assertEquals("这是第一段的第一行内容写到一半换行。", blocks.get(0).text);
        assertEquals(2, blocks.get(0).lineRects.size());
        assertEquals("这是第二段第一行内容", blocks.get(1).text);
    }

    @Test
    public void grouper_splitsIndentedParagraph() {
        // 首行缩进（相对块左缘 60px ≥ 0.9 行高）视为新段落
        List<OcrBlockGrouper.OcrLine> lines = Arrays.asList(
                line("第一段第一行文字", 100, 100, 400, 30),
                line("第一段第二行文字", 100, 140, 380, 30),
                line("第二段首行缩进", 160, 180, 340, 30));
        List<OcrBlockGrouper.TextBlock> blocks = OcrBlockGrouper.group(lines);
        assertEquals(2, blocks.size());
        assertEquals(2, blocks.get(0).lineRects.size());
        assertEquals("第二段首行缩进", blocks.get(1).text);
    }

    // ---------------- OverlayText ----------------

    private static final OverlayText.Measure CHAR10 = s -> s.length() * 10f;

    @Test
    public void wrap_keepsClosingPunctuationOffLineStart() {
        String wrapped = OverlayText.wrapBalanced("你好，世界。今天天气很好。", 60f, CHAR10);
        String[] lines = wrapped.split("\n");
        assertTrue(lines.length >= 2);
        for (String l : lines) {
            assertFalse("line starts with closing punct: " + l, OverlayText.isClosingPunct(l.charAt(0)));
            assertTrue("line width <= max", CHAR10.measure(l) <= 60.01f);
        }
        assertEquals("你好，世界。今天天气很好。", wrapped.replace("\n", ""));
    }

    @Test
    public void wrap_balancesFinalLine() {
        // 9 个 CJK 字，每行最多 4 字：贪心 4/4/1，均衡后应为 3/3/3，不留孤字
        String wrapped = OverlayText.wrapBalanced("一二三四五六七八九", 40f, CHAR10);
        String[] lines = wrapped.split("\n");
        assertEquals(3, lines.length);
        for (String l : lines) assertEquals(3, l.length());
    }

    @Test
    public void wrap_doesNotStartLineWithOpeningOrTrailingPunct() {
        String wrapped = OverlayText.wrapBalanced("（括号内容）测试", 50f, CHAR10);
        for (String l : wrapped.split("\n")) {
            assertFalse(l.startsWith("）"));
            assertFalse(l.endsWith("（"));
        }
        assertEquals("（括号内容）测试", wrapped.replace("\n", ""));
    }

    @Test
    public void unbreakableRuns_splitsLatinWords() {
        List<String> runs = OverlayText.unbreakableRuns("translate this sentence");
        assertEquals(Arrays.asList("translate ", "this ", "sentence").size(), runs.size());
        assertEquals("translate", runs.get(0).trim());
    }

    @Test
    public void prompt_batchBuildAndParseStrict() {
        String prompt = ServerPrompt.buildBatch(
                Arrays.asList("无线局域网", "蓝牙", "个人热点"), "en", "general", null);
        assertTrue(prompt.contains("[1] 无线局域网"));
        assertTrue(prompt.contains("[3] 个人热点"));
        assertTrue(prompt.contains(ServerLanguages.nameOf("en")));
        List<String> ok = ServerPrompt.parseBatchResult(3,
                "```\n[1] WLAN\n[2] Bluetooth\n[3] Personal hotspot\n```");
        assertEquals(Arrays.asList("WLAN", "Bluetooth", "Personal hotspot"), ok);
        // 也接受 1. 格式与续行合并
        List<String> alt = ServerPrompt.parseBatchResult(2, "1. Settings\n2. Personal\n   hotspot");
        assertEquals(Arrays.asList("Settings", "Personal hotspot"), alt);
        // 缺条/编号越界/重复都无法严格对应 → 必须返回 null 走逐块回退，绝不把错位结果硬套到原文
        assertNull(ServerPrompt.parseBatchResult(3, "[1] A\n[2] B"));
        assertNull(ServerPrompt.parseBatchResult(2, "[1] A\n[4] D"));
        assertNull(ServerPrompt.parseBatchResult(2, "[1] A\n[1] B"));
        // 编号前的说明/寒暄行会被忽略
        assertEquals(Arrays.asList("Hello"), ServerPrompt.parseBatchResult(1, "Here is the translation:\n[1] Hello"));
    }

    @Test
    public void floatingTranslator_detectsTranslatableText() {
        assertTrue(FloatingTranslator.isTranslatable("无线局域网"));
        assertTrue(FloatingTranslator.isTranslatable("Wi-Fi"));
        assertFalse(FloatingTranslator.isTranslatable("12345"));
        assertFalse(FloatingTranslator.isTranslatable("2026-12-29 12:30"));
        assertFalse(FloatingTranslator.isTranslatable("— · %"));
        assertFalse(FloatingTranslator.isTranslatable(""));
        assertFalse(FloatingTranslator.isTranslatable(null));
    }
}