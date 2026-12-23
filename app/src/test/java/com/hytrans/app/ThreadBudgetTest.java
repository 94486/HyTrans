package com.hytrans.app;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ThreadBudgetTest {
    @Test
    public void translationThreadsByVisibleCores() {
        assertEquals(4, ThreadBudget.translationThreads(8, 4));
        assertEquals(3, ThreadBudget.translationThreads(6, 4));
        assertEquals(2, ThreadBudget.translationThreads(4, 4));
        assertEquals(1, ThreadBudget.translationThreads(3, 4));
        assertEquals(4, ThreadBudget.translationThreads(8, 6));
    }

    @Test
    public void asrThreadsDuringCpuTranslationOverlap() {
        // 8 核：翻译 4 + ASR 3 + 预留 1
        assertEquals(3, ThreadBudget.asrThreads(8, 4, 4, true));
        assertEquals(3, ThreadBudget.asrThreads(8, 4, 6, true));
        // 6 核降级版：翻译 3 + ASR 2 + 预留 1（旧品牌硬编码会算出 9 线程超核）
        assertEquals(2, ThreadBudget.asrThreads(6, 3, 4, true));
        assertEquals(2, ThreadBudget.asrThreads(6, 3, 6, true));
        // 4 核：翻译 2 + ASR 2
        assertEquals(2, ThreadBudget.asrThreads(4, 2, 4, true));
    }

    @Test
    public void asrThreadsSerialOrNpuTranslation() {
        assertEquals(4, ThreadBudget.asrThreads(8, 4, 4, false));
        assertEquals(6, ThreadBudget.asrThreads(8, 4, 6, false));
        assertEquals(4, ThreadBudget.asrThreads(6, 3, 4, false));
        assertEquals(1, ThreadBudget.asrThreads(2, 1, 2, false));
    }
}