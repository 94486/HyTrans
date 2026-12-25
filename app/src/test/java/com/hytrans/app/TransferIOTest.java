package com.hytrans.app;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class TransferIOTest {
    @Test
    public void copiesAllBytesAndReportsProgress() throws Exception {
        byte[] data = new byte[10_000];
        for (int i = 0; i < data.length; i++) data[i] = (byte) (i * 31);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Long> seen = new ArrayList<>();
        AtomicLong clock = new AtomicLong(1000);
        long copied = TransferIO.copy(new ByteArrayInputStream(data), out, data.length, 1024, 100,
                () -> clock.addAndGet(1000), (c, total) -> {
                    assertEquals(data.length, total);
                    seen.add(c);
                });
        assertEquals(data.length, copied);
        assertEquals(data.length, out.size());
        byte[] got = out.toByteArray();
        for (int i = 0; i < data.length; i++) assertEquals(data[i], got[i]);
        assertTrue(!seen.isEmpty());
        long prev = 0;
        for (long c : seen) {
            assertTrue(c >= prev);
            prev = c;
        }
    }

    @Test
    public void rejectsNullStreams() {
        assertThrows(java.io.IOException.class,
                () -> TransferIO.copy(null, new ByteArrayOutputStream(), 0, null));
        assertThrows(java.io.IOException.class,
                () -> TransferIO.copy(new ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8)), null, 1, null));
    }
}
