package com.hytrans.app;

import org.junit.Test;

import java.io.File;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class AppLoggerTest {
    @Test
    public void appendsRotatesAndTails() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("applogger-test").toFile();
        File log = new File(dir, "app.log");
        AppLogger.append(log, "line1\n", 32);
        AppLogger.append(log, "line2\n", 32);
        assertTrue(log.exists());
        assertTrue(AppLogger.tail(log, 100).contains("line2"));
        // Exceed maxBytes -> old file rotated and new file starts fresh
        AppLogger.append(log, "this-line-is-longer-than-thirty-two-bytes\n", 32);
        File old = new File(log.getAbsolutePath() + ".old");
        assertTrue(old.exists());
        assertTrue(AppLogger.tail(old, 100).contains("line1"));
        assertTrue(AppLogger.tail(log, 100).contains("longer"));
        assertEquals("", AppLogger.tail(new File(dir, "missing.log"), 100));
        log.delete();
        old.delete();
        dir.delete();
    }

    @Test
    public void formatsCrashWithThreadAndMessage() {
        String txt = AppLogger.formatCrash(Thread.currentThread(), new IllegalStateException("boom"));
        assertTrue(txt.contains("thread="));
        assertTrue(txt.contains("IllegalStateException: boom"));
        assertTrue(txt.contains("at "));
    }
}
