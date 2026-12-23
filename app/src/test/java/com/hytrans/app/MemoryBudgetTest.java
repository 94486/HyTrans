package com.hytrans.app;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MemoryBudgetTest {
    @Test
    public void estimatesModelMemory() {
        assertEquals(512, MemoryBudget.estimateAsrMb(false, false));
        assertEquals(800, MemoryBudget.estimateAsrMb(true, false));
        assertEquals(1200, MemoryBudget.estimateAsrMb(true, true));
    }

    @Test
    public void prewarmRequiresReserve() {
        // 800MB Parakeet + 512MB 余量 = 1312MB
        assertTrue(MemoryBudget.canPrewarm(1400, 800));
        assertFalse(MemoryBudget.canPrewarm(1300, 800));
        assertFalse(MemoryBudget.canPrewarm(900, 800));
        // 读取失败（<0）不阻断
        assertTrue(MemoryBudget.canPrewarm(-1, 800));
    }

    @Test
    public void evictOnlyWhenHeadroomInsufficient() {
        assertTrue(MemoryBudget.needEvictBeforeLoad(1000, 800));  // 1000 < 1056
        assertFalse(MemoryBudget.needEvictBeforeLoad(1100, 800)); // 1100 >= 1056
        assertFalse(MemoryBudget.needEvictBeforeLoad(-1, 800));
    }
}