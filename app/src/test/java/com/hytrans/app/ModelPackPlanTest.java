package com.hytrans.app;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class ModelPackPlanTest {
    private static final String SHA_A = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String SHA_B = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";

    private static ModelPackPlan.FileSpec spec(String path, String target) {
        return new ModelPackPlan.FileSpec(path, "translation", target, 100, SHA_A, true, true, 0);
    }

    @Test
    public void buildsPlanWithActiveAndSkippedEntries() throws Exception {
        List<ModelPackPlan.FileSpec> specs = new ArrayList<>();
        specs.add(new ModelPackPlan.FileSpec("models/a.gguf", "translation", "models", 1000, SHA_A, true, true, 0));
        specs.add(new ModelPackPlan.FileSpec("parakeet_qnn/libencoder.so", "qnn", "parakeet_qnn_internal", 500, SHA_B,
                true, false, 650_000_000L));
        ModelPackPlan.Plan plan = ModelPackPlan.build(specs);
        assertEquals(2, plan.entries.size());
        assertEquals(1, plan.active.size());
        assertEquals(1, plan.skipped);
        assertEquals(1000, plan.installBytes);
        assertEquals(0, plan.extraBytes);
        assertEquals(1000 + 32_000_000L, plan.requiredBytes(ModelPackPlan.DEFAULT_HEADROOM_BYTES));
        assertNotNull(plan.entry("models/a.gguf"));
        assertNull(plan.entry("missing"));
        assertFalse(plan.entry("models/a.gguf").skipped);
        assertTrue(plan.entry("parakeet_qnn/libencoder.so").skipped);
        assertEquals("a.gguf", plan.entry("models/a.gguf").destName);
        assertEquals(SHA_A, plan.entry("models/a.gguf").sha256);

        // extraRequiredBytes 只对当前设备生效的文件计入
        List<ModelPackPlan.FileSpec> withExtra = Collections.singletonList(
                new ModelPackPlan.FileSpec("parakeet_qnn/libencoder.so", "qnn", "parakeet_qnn_internal", 500, SHA_B,
                        true, true, 650_000_000L));
        ModelPackPlan.Plan plan2 = ModelPackPlan.build(withExtra);
        assertEquals(650_000_000L, plan2.extraBytes);
        assertEquals(650_000_500L + 32_000_000L, plan2.requiredBytes(32_000_000L));
    }

    @Test
    public void rejectsUnsafePaths() {
        for (String bad : Arrays.asList("../evil", "/abs", "a//b", "a/./b", "a/../b", "..", "")) {
            assertThrows(bad, IOException.class, () -> ModelPackPlan.build(
                    Collections.singletonList(spec(bad, "models"))));
            assertFalse(bad, ModelPackPlan.isSafePackPath(bad));
        }
        // 反斜杠在 FileSpec 中统一为 '/'，但 '..' 段仍会被拒绝
        assertThrows(IOException.class, () -> ModelPackPlan.build(
                Collections.singletonList(spec("a\\..\\b", "models"))));
        assertTrue(ModelPackPlan.isSafePackPath("ocr/PP-OCRv6_det_small.onnx"));
    }

    @Test
    public void rejectsDuplicateUnknownAndInvalidMetadata() {
        List<ModelPackPlan.FileSpec> dup = Arrays.asList(spec("models/a.gguf", "models"), spec("models/a.gguf", "models"));
        assertTrue(assertThrows(IOException.class, () -> ModelPackPlan.build(dup)).getMessage().contains("路径重复"));

        assertTrue(assertThrows(IOException.class, () -> ModelPackPlan.build(
                Collections.singletonList(spec("models/a.gguf", "elsewhere")))).getMessage().contains("未知目标目录"));

        List<ModelPackPlan.FileSpec> badSize = Collections.singletonList(
                new ModelPackPlan.FileSpec("models/a.gguf", "translation", "models", 0, SHA_A, true, true, 0));
        assertTrue(assertThrows(IOException.class, () -> ModelPackPlan.build(badSize)).getMessage().contains("校验信息无效"));

        List<ModelPackPlan.FileSpec> badSha = Collections.singletonList(
                new ModelPackPlan.FileSpec("models/a.gguf", "translation", "models", 10, "zzzz", true, true, 0));
        assertTrue(assertThrows(IOException.class, () -> ModelPackPlan.build(badSha)).getMessage().contains("校验信息无效"));

        assertFalse(ModelPackPlan.isValidSha256("a".repeat(63)));
        assertFalse(ModelPackPlan.isValidSha256("g".repeat(64)));
        assertTrue(ModelPackPlan.isValidSha256(SHA_A));
        assertFalse(ModelPackPlan.isValidDestName("../x"));
        assertFalse(ModelPackPlan.isValidDestName("a/b"));
        assertTrue(ModelPackPlan.isValidDestName("model.gguf"));
    }

    @Test
    public void rejectsPackWithoutDeviceApplicableFiles() {
        List<ModelPackPlan.FileSpec> allSkipped = Collections.singletonList(
                new ModelPackPlan.FileSpec("models/a.gguf", "translation", "models", 100, SHA_A, true, false, 0));
        IOException ex = assertThrows(IOException.class, () -> ModelPackPlan.build(allSkipped));
        assertTrue(ex.getMessage().contains("没有适用于当前设备"));
        assertThrows(IOException.class, () -> ModelPackPlan.build(null));
        assertThrows(IOException.class, () -> ModelPackPlan.build(Collections.emptyList()));
    }

    @Test
    public void deviceProfileMatchesConstraints() {
        ModelPackPlan.DeviceProfile qcom = new ModelPackPlan.DeviceProfile("qcom", "SM8650", "kalama");
        assertTrue(qcom.matches(true, Arrays.asList("SM8650", "SM8635", "SM7675")));
        assertFalse(qcom.matches(true, Arrays.asList("SM8750")));

        ModelPackPlan.DeviceProfile mediatek = new ModelPackPlan.DeviceProfile("mt6991", "MT6991", "mt6991");
        assertFalse(mediatek.matches(true, Collections.emptyList()));
        assertTrue(mediatek.matches(false, Collections.emptyList()));
        assertFalse(mediatek.matches(false, Collections.singletonList("SM8650")));
        // SOC_MODEL 缺失时回退 BOARD，且 SM8/SM7 也可判定高通
        ModelPackPlan.DeviceProfile legacy = new ModelPackPlan.DeviceProfile("unknown", "", "SM8650");
        assertTrue(legacy.matches(true, Collections.singletonList("SM8650")));
        assertTrue(qcom.matches(false, null));
    }
}
